package com.viralstudio.ai.voice.chatterbox

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel

/** Manifiesto del paquete de voz (`manifest.json`, formato 1; ver `tools/chatterbox-export`). */
@Serializable
data class CbManifest(
    val format: Int,
    val id: String,
    val model: String,
    val language: String = "es",
    val sampleRate: Int = 24000,
    val tokenRate: Int = 25,
    val quantization: String = "",
    val tables: Map<String, List<Int>> = emptyMap(),
    val voices: List<CbVoiceInfo> = emptyList(),
    val files: Map<String, CbFile> = emptyMap(),
)

@Serializable
data class CbVoiceInfo(val id: String, val label: String, val description: String = "")

@Serializable
data class CbFile(val sha256: String, val bytes: Long)

object CbPackage {
    const val MANIFEST = "manifest.json"
    const val FORMAT = 1
    val REQUIRED = listOf("t3_lm_int8.onnx", "s3gen_encoder_int8.onnx", "s3gen_estimator_int8.onnx", "hift.onnx", "tables.f16", "tokenizer.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): CbManifest = json.decodeFromString(CbManifest.serializer(), text)

    fun read(dir: File): CbManifest? = File(dir, MANIFEST).takeIf { it.isFile }?.let { runCatching { parse(it.readText()) }.getOrNull() }

    /** Problemas que impiden usar el paquete instalado en [dir] (vacío = listo). Comprobación rápida por tamaño. */
    fun problems(dir: File): List<String> {
        val m = read(dir) ?: return listOf("No hay paquete instalado")
        val out = ArrayList<String>()
        if (m.format != FORMAT) out += "Formato de paquete ${m.format} no compatible (se espera $FORMAT)"
        for (f in REQUIRED) if (f !in m.files) out += "El manifiesto no incluye $f"
        for ((name, info) in m.files) {
            val f = File(dir, name)
            if (!f.isFile) out += "Falta $name" else if (f.length() != info.bytes) out += "$name tiene un tamaño distinto (${f.length()} ≠ ${info.bytes})"
        }
        if (m.voices.isEmpty()) out += "El paquete no trae voces"
        return out
    }
}

/** Tablas de embeddings en float16 (texto, posición de texto, voz, posición de voz, emoción), mapeadas en memoria. */
class CbTables(file: File, private val manifest: CbManifest) : AutoCloseable {
    private val raf = RandomAccessFile(file, "r")
    private val buf: ShortBuffer
    private val offsets = HashMap<String, Long>()
    val dim: Int

    init {
        var off = 0L
        for (k in ORDER) {
            val shape = manifest.tables[k] ?: error("Falta la tabla $k en el manifiesto")
            offsets[k] = off; off += shape.fold(1L) { a, b -> a * b }
        }
        dim = manifest.tables.getValue("text_emb")[1]
        require(raf.length() == off * 2) { "tables.f16 no coincide con el manifiesto" }
        buf = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    }

    fun rows(table: String): Int = manifest.tables.getValue(table)[0]

    /** dst[off until off+dim] += scale × tabla[row]. */
    fun add(table: String, row: Int, dst: FloatArray, off: Int, scale: Float = 1f) {
        val shape = manifest.tables.getValue(table)
        val cols = if (shape.size > 1) shape[1] else shape[0]
        val r = if (shape.size > 1) row.coerceIn(0, shape[0] - 1) else 0
        val base = (offsets.getValue(table) + r.toLong() * cols).toInt()
        for (i in 0 until cols) dst[off + i] += scale * halfToFloat(buf.get(base + i))
    }

    override fun close() = raf.close()

    companion object {
        val ORDER = listOf("text_emb", "text_pos", "speech_emb", "speech_pos", "emotion")

        fun halfToFloat(h: Short): Float {
            val b = h.toInt() and 0xffff
            val sign = (b ushr 15) and 1; val exp = (b ushr 10) and 0x1f; val mant = b and 0x3ff
            val bits = when (exp) {
                0 -> if (mant == 0) sign shl 31 else {
                    var e = -14; var m = mant
                    while (m and 0x400 == 0) { m = m shl 1; e-- }
                    (sign shl 31) or ((e + 127) shl 23) or ((m and 0x3ff) shl 13)
                }
                31 -> (sign shl 31) or (0xff shl 23) or (mant shl 13)
                else -> (sign shl 31) or ((exp - 15 + 127) shl 23) or (mant shl 13)
            }
            return Float.fromBits(bits)
        }
    }
}

/**
 * Voz precalculada (`voices/<id>.cbv`): condicionamiento del modelo de texto (hablante + resumen
 * del audio de referencia) y del decodificador (tokens y mel de referencia, x-vector).
 */
class CbVoice(
    val cond: FloatArray, val condRows: Int, val dim: Int,
    val promptTokens: LongArray,
    val promptFeat: FloatArray, val featFrames: Int, val melBins: Int,
    val embedding: FloatArray,
) {
    /** Problemas de forma de los tensores de la voz frente al modelo (vacío = correcta). */
    fun problems(modelDim: Int): List<String> {
        val out = ArrayList<String>()
        if (dim != modelDim) out += "dimensión $dim ≠ $modelDim del modelo"
        if (cond.size != condRows * dim || condRows != 33) out += "condicionamiento de $condRows filas (se esperan 33)"
        if (promptTokens.isEmpty() || promptTokens.any { it !in 0L..6560L }) out += "tokens de referencia fuera de rango"
        if (melBins != 80 || promptFeat.size != featFrames * melBins) out += "mel de referencia ${featFrames}×$melBins (se esperan ×80)"
        if (kotlin.math.abs(featFrames - 2 * promptTokens.size) > 2) out += "mel ($featFrames) no corresponde a 2× tokens (${promptTokens.size})"
        if (embedding.size != 192) out += "x-vector de ${embedding.size} valores (se esperan 192)"
        if ((cond.asSequence() + promptFeat.asSequence() + embedding.asSequence()).any { !it.isFinite() }) out += "valores no finitos"
        return out
    }

    companion object {
        fun read(file: File): CbVoice {
            val bytes = file.readBytes()
            require(bytes.size > 8 && String(bytes, 0, 4) == "CBV1") { "${file.name} no es una voz Chatterbox válida" }
            val b = ByteBuffer.wrap(bytes, 4, bytes.size - 4).order(ByteOrder.LITTLE_ENDIAN)
            val rows = b.int; val dim = b.int
            val cond = FloatArray(rows * dim) { b.float }
            val nt = b.int; val toks = LongArray(nt) { b.int.toLong() }
            val frames = b.int; val bins = b.int
            val feat = FloatArray(frames * bins) { b.float }
            val ne = b.int; val emb = FloatArray(ne) { b.float }
            return CbVoice(cond, rows, dim, toks, feat, frames, bins, emb)
        }
    }
}

