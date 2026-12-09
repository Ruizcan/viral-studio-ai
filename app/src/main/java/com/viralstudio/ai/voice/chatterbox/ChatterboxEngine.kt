package com.viralstudio.ai.voice.chatterbox

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.PI
import kotlin.math.cos

/**
 * Chatterbox Multilingual es-MX/LATAM con ONNX Runtime (sin Android: se prueba igual en el PC con
 * `tools/voice-probe`). Tubería del original:
 *  1. T3 (Llama de 30 capas, int8): texto → tokens de voz a 25 Hz, con CFG (lote 2) y caché KV.
 *  2. s3gen: codificador → 10 (o menos) pasos de Euler del estimador con CFG → mel a 50 Hz.
 *  3. HiFT: mel → onda a 24 kHz.
 */
class ChatterboxEngine private constructor(
    val dir: File,
    val manifest: CbManifest,
    private val tokenizer: CbTokenizer,
    private val tables: CbTables,
    private val env: OrtEnvironment,
    private val lm: OrtSession,
    private val encoder: OrtSession,
    private val estimator: OrtSession,
    private val vocoder: OrtSession,
    val loadSeconds: Double,
    val threads: Int,
) : AutoCloseable {

    data class Params(
        val exaggeration: Float = 0.5f,
        val cfgWeight: Float = 0.5f,
        val temperature: Float = 0.8f,
        val minP: Float = 0.05f,
        val topP: Float = 0.95f,
        val repetitionPenalty: Float = 1.2f,
        /** Pasos de Euler del decodificador (10 = original; menos = más rápido). */
        val flowSteps: Int = 10,
        val seed: Long = 0L,
        val maxSeconds: Float = 40f,
    )

    class Result(
        val samples: FloatArray,
        val sampleRate: Int,
        val speechTokens: Int,
        val textTokens: Int,
        val lmSeconds: Double,
        val decoderSeconds: Double,
        val hitLimit: Boolean,
    )

    class Cancelled : RuntimeException("Cancelado")

    private val voices = HashMap<String, CbVoice>()

    fun voice(id: String): CbVoice = voices.getOrPut(id) {
        val f = File(dir, "voices/$id.cbv")
        require(f.isFile) { "La voz $id no está en el paquete" }
        CbVoice.read(f)
    }

    fun synthesize(text: String, voiceId: String, p: Params, cancelled: () -> Boolean = { false }, progress: (String) -> Unit = {}): Result {
        val v = voice(voiceId)
        val ids = tokenizer.encode(text, manifest.language)
        val t0 = System.nanoTime()
        val tokens = generateTokens(ids, v, p, cancelled, progress)
        val t1 = System.nanoTime()
        val hit = tokens.size >= maxTokens(p)
        if (tokens.isEmpty()) throw IllegalStateException("El modelo no generó voz para «${text.take(40)}»")
        progress("Decodificando ${tokens.size} tokens de voz…")
        val wav = decode(tokens, v, p, cancelled, progress)
        val t2 = System.nanoTime()
        return Result(wav, manifest.sampleRate, tokens.size, ids.size, (t1 - t0) / 1e9, (t2 - t1) / 1e9, hit)
    }

    private fun maxTokens(p: Params) = (p.maxSeconds * manifest.tokenRate).toInt().coerceIn(25, 1000)

    private fun generateTokens(ids: IntArray, v: CbVoice, p: Params, cancelled: () -> Boolean, progress: (String) -> Unit): IntArray {
        val d = tables.dim
        val condRows = v.condRows + 1
        val seq = condRows + ids.size + 2
        val emb = FloatArray(2 * seq * d)
        for (b in 0..1) {
            val base = b * seq * d
            System.arraycopy(v.cond, 0, emb, base, v.cond.size)
            tables.add("emotion", 0, emb, base + v.condRows * d, p.exaggeration)
            for (i in ids.indices) {
                val o = base + (condRows + i) * d
                if (b == 0) tables.add("text_emb", ids[i], emb, o) // b=1: texto a cero (rama sin condición)
                tables.add("text_pos", i, emb, o)
            }
            for (k in 0..1) {
                val o = base + (condRows + ids.size + k) * d
                tables.add("speech_emb", START_SPEECH, emb, o); tables.add("speech_pos", 0, emb, o)
            }
        }
        val sampler = CbSampler(p.cfgWeight, p.temperature, p.minP, p.topP, p.repetitionPenalty, p.seed)
        val seen = HashSet<Int>().apply { add(START_SPEECH) }
        val out = ArrayList<Int>()
        val vocab = tables.rows("speech_emb")
        var input: OnnxTensor? = OnnxTensor.createTensor(env, FloatBuffer.wrap(emb), longArrayOf(2, seq.toLong(), d.toLong()))
        val empty = FloatBuffer.allocate(0)
        var past: Map<String, OnnxTensor> = pastNames.associateWith { OnnxTensor.createTensor(env, empty, longArrayOf(2, HEADS, 0, HEAD_DIM)) }
        var prev: OrtSession.Result? = null
        val max = maxTokens(p)
        try {
            for (step in 0 until max) {
                if (cancelled()) throw Cancelled()
                if (step == 0) progress("modelo de lenguaje: prellenado de $seq posiciones")
                val res = lm.run(past + ("inputs_embeds" to input!!))
                if (step == 0) progress("modelo de lenguaje: prellenado listo, generando tokens")
                input.close(); input = null
                if (prev == null) past.values.forEach { it.close() } else prev.close()
                prev = res
                val logitsT = res.get("logits").get() as OnnxTensor
                val logits = FloatArray(2 * vocab).also { logitsT.floatBuffer.get(it) }
                val next = sampler.next(logits, vocab, seen)
                if (next == STOP_SPEECH) break
                if (next < START_SPEECH) out += next
                seen += next
                val e = FloatArray(2 * d)
                tables.add("speech_emb", next, e, 0); tables.add("speech_pos", step + 1, e, 0)
                System.arraycopy(e, 0, e, d, d)
                input = OnnxTensor.createTensor(env, FloatBuffer.wrap(e), longArrayOf(2, 1, d.toLong()))
                past = pastNames.associateWith { n -> res.get(n.replace("past.", "present.")).get() as OnnxTensor }
                if (step % 25 == 24) progress("Voz: ${(step + 1) / manifest.tokenRate} s generados…")
            }
        } finally {
            input?.close()
            prev?.close()
        }
        return out.toIntArray()
    }

    private fun decode(tokens: IntArray, v: CbVoice, p: Params, cancelled: () -> Boolean, progress: (String) -> Unit): FloatArray {
        progress("codificador s3gen (${v.promptTokens.size} + ${tokens.size} tokens)")
        val all = LongArray(v.promptTokens.size + tokens.size)
        System.arraycopy(v.promptTokens, 0, all, 0, v.promptTokens.size)
        for (i in tokens.indices) all[v.promptTokens.size + i] = tokens[i].toLong()
        val bins = v.melBins
        val (mu, spks, cond, m) = OnnxTensor.createTensor(env, LongBuffer.wrap(all), longArrayOf(1, all.size.toLong())).use { tk ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(v.embedding), longArrayOf(1, v.embedding.size.toLong())).use { em ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(v.promptFeat), longArrayOf(1, v.featFrames.toLong(), bins.toLong())).use { ft ->
                    encoder.run(mapOf("speech_tokens" to tk, "speaker_embeddings" to em, "speaker_features" to ft)).use { r ->
                        val muT = r.get("mu").get() as OnnxTensor
                        val mLen = muT.info.shape[2].toInt()
                        Quad(floats(muT), floats(r.get("spks").get() as OnnxTensor), floats(r.get("cond").get() as OnnxTensor), mLen)
                    }
                }
            }
        }
        val n = bins * m
        val rng = java.util.Random(p.seed * 31 + 7)
        val x = FloatArray(n) { rng.nextGaussian().toFloat() }
        val mu2 = FloatArray(2 * n).also { System.arraycopy(mu, 0, it, 0, n) }
        val spk2 = FloatArray(2 * spks.size).also { System.arraycopy(spks, 0, it, 0, spks.size) }
        val cond2 = FloatArray(2 * n).also { System.arraycopy(cond, 0, it, 0, n) }
        val mask = FloatArray(2 * m) { 1f }
        val steps = p.flowSteps.coerceIn(2, 10)
        val ts = FloatArray(steps + 1) { (1 - cos(it.toDouble() / steps * 0.5 * PI)).toFloat() }
        val shape3 = longArrayOf(2, bins.toLong(), m.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(mu2), shape3).use { muT ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(spk2), longArrayOf(2, spks.size.toLong())).use { spT ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(cond2), shape3).use { cT ->
        OnnxTensor.createTensor(env, FloatBuffer.wrap(mask), longArrayOf(2, 1, m.toLong())).use { mkT ->
            val x2 = FloatArray(2 * n)
            for (k in 0 until steps) {
                if (cancelled()) throw Cancelled()
                progress("decodificador: paso ${k + 1} de $steps ($m tramas)")
                System.arraycopy(x, 0, x2, 0, n); System.arraycopy(x, 0, x2, n, n)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(x2), shape3).use { xT ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(ts[k], ts[k])), longArrayOf(2)).use { tT ->
                        estimator.run(mapOf("x" to xT, "mask" to mkT, "mu" to muT, "t" to tT, "spks" to spT, "cond" to cT)).use { r ->
                            val dphi = floats(r.get("dphi").get() as OnnxTensor)
                            val dt = ts[k + 1] - ts[k]
                            for (i in 0 until n) x[i] += dt * ((1 + CFG_RATE) * dphi[i] - CFG_RATE * dphi[n + i])
                        }
                    }
                }
            }
        } } } }
        // Mel de la frase (sin la parte de referencia).
        val skip = v.featFrames.coerceAtMost(m)
        val m2 = m - skip
        val feat = FloatArray(bins * m2)
        for (c in 0 until bins) System.arraycopy(x, c * m + skip, feat, c * m2, m2)
        progress("vocoder HiFT ($m2 tramas)")
        val wav = OnnxTensor.createTensor(env, FloatBuffer.wrap(feat), longArrayOf(1, bins.toLong(), m2.toLong())).use { fT ->
            vocoder.run(mapOf("speech_feat" to fT)).use { r -> floats(r.get("waveform").get() as OnnxTensor) }
        }
        // Como el original: se descarta el audio del último token y se suaviza el arranque.
        val hop = manifest.sampleRate / manifest.tokenRate
        val len = minOf(wav.size, maxOf(1, tokens.size - 1) * hop)
        val outWav = wav.copyOf(len)
        val fade = manifest.sampleRate / 50
        for (i in 0 until minOf(2 * fade, len)) outWav[i] *= if (i < fade) 0f else ((cos(PI + PI * (i - fade) / (fade - 1)) + 1) / 2).toFloat()
        return outWav
    }

    private fun floats(t: OnnxTensor): FloatArray { val b = t.floatBuffer; return FloatArray(b.remaining()).also { b.get(it) } }

    private data class Quad(val a: FloatArray, val b: FloatArray, val c: FloatArray, val d: Int)

    override fun close() {
        runCatching { lm.close() }; runCatching { encoder.close() }; runCatching { estimator.close() }; runCatching { vocoder.close() }
        runCatching { tables.close() }
    }

    companion object {
        const val START_SPEECH = 6561
        const val STOP_SPEECH = 6562
        const val LAYERS = 30
        const val HEADS = 16L
        const val HEAD_DIM = 64L
        const val CFG_RATE = 0.7f
        private val pastNames = (0 until LAYERS).flatMap { listOf("past.$it.key", "past.$it.value") }

        /** Entradas y salidas que este motor usa de cada grafo del paquete (formato 1). */
        val EXPECTED_IO: Map<String, Pair<List<String>, List<String>>> = mapOf(
            "t3_lm_int8.onnx" to (listOf("inputs_embeds") + pastNames to listOf("logits") + pastNames.map { it.replace("past.", "present.") }),
            "s3gen_encoder_int8.onnx" to (listOf("speech_tokens", "speaker_embeddings", "speaker_features") to listOf("mu", "spks", "cond")),
            "s3gen_estimator_int8.onnx" to (listOf("x", "mask", "mu", "t", "spks", "cond") to listOf("dphi")),
            "hift.onnx" to (listOf("speech_feat") to listOf("waveform")),
        )

        /** Comprueba que el grafo exportado tiene las entradas/salidas que usa el motor. */
        fun checkIo(file: String, s: OrtSession) {
            val (ins, outs) = EXPECTED_IO.getValue(file)
            val missIn = ins - s.inputNames; val missOut = outs - s.outputNames
            check(missIn.isEmpty() && missOut.isEmpty()) { "$file no es compatible con este motor: faltan entradas $missIn / salidas $missOut" }
        }

        /** Carga el paquete de [dir]. Lanza IllegalStateException con el motivo si no se puede. */
        fun load(dir: File, threads: Int, trace: (String) -> Unit = {}): ChatterboxEngine {
            val problems = CbPackage.problems(dir)
            check(problems.isEmpty()) { problems.joinToString("; ") }
            val t0 = System.nanoTime()
            val manifest = CbPackage.read(dir)!!
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads.coerceIn(1, 8))
                setInterOpNumThreads(1)
            }
            val opened = ArrayList<AutoCloseable>()
            try {
                fun s(name: String): OrtSession { trace("cargando $name"); return env.createSession(File(dir, name).path, opts).also { opened += it } }
                val lm = s("t3_lm_int8.onnx").also { checkIo("t3_lm_int8.onnx", it) }
                val enc = s("s3gen_encoder_int8.onnx").also { checkIo("s3gen_encoder_int8.onnx", it) }
                val est = s("s3gen_estimator_int8.onnx").also { checkIo("s3gen_estimator_int8.onnx", it) }
                val voc = s("hift.onnx").also { checkIo("hift.onnx", it) }
                val tables = CbTables(File(dir, "tables.f16"), manifest)
                val tok = CbTokenizer(File(dir, "tokenizer.json").readText())
                return ChatterboxEngine(dir, manifest, tok, tables, env, lm, enc, est, voc, (System.nanoTime() - t0) / 1e9, threads)
            } catch (e: Throwable) {
                opened.forEach { runCatching { it.close() } }
                throw e
            }
        }
    }
}
