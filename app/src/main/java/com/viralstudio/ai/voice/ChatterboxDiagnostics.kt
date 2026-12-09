package com.viralstudio.ai.voice

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import com.viralstudio.ai.BuildConfig
import com.viralstudio.ai.ai.DeviceState
import com.viralstudio.ai.ai.LocalLlm
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.voice.chatterbox.CbPackage
import com.viralstudio.ai.voice.chatterbox.CbTables
import com.viralstudio.ai.voice.chatterbox.CbTokenizer
import com.viralstudio.ai.voice.chatterbox.CbVoice
import com.viralstudio.ai.voice.chatterbox.ChatterboxEngine
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Prueba de Chatterbox por etapas, ejecutable desde el teléfono (sin PC ni ADB):
 * A bibliotecas nativas · B runtime · C manifiesto y SHA-256 · D tokenizador · E modelos ·
 * F voces · G inferencia · H WAV · (I reproducción la hace la pantalla).
 * Cada etapa registra resultado, tiempo y memoria; el informe se escribe en disco ANTES de cada
 * etapa, así que si el proceso muere (fallo nativo) se ve en qué etapa estaba al volver a abrir.
 */
class ChatterboxDiagnostics(private val context: Context, private val provider: ChatterboxProvider) {
    val reportFile = File(context.filesDir, "voice-samples/diagnostico-chatterbox.txt")
    private val am = context.getSystemService(ActivityManager::class.java)
    private val lines = ArrayList<String>()
    private var firstError: String? = null
    private var failed = false

    class Result(val ok: Boolean, val report: String, val wav: File?)

    fun mem(): String {
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return "PSS ${Debug.getPss() / 1024} MB · nativa ${Debug.getNativeHeapAllocatedSize() shr 20} MB · RAM libre ${mi.availMem shr 20}/${mi.totalMem shr 20} MB" +
            if (mi.lowMemory) " (memoria baja)" else ""
    }

    private fun save(extra: String? = null) {
        reportFile.parentFile?.mkdirs()
        reportFile.writeText((lines + listOfNotNull(extra)).joinToString("\n") + "\n")
    }

    private fun <T> stage(id: String, name: String, needsPrevious: Boolean = true, block: () -> T): T? {
        if (failed && needsPrevious) { lines += "[$id] $name: OMITIDA (falló una etapa anterior)"; save(); return null }
        save("[$id] $name: EN CURSO… (si la app se cierra aquí, el fallo es nativo en esta etapa)")
        val before = mem()
        val t0 = SystemClock.elapsedRealtime()
        return try {
            val r = block()
            lines += "[$id] $name: OK en %.2f s · antes: %s · después: %s".format((SystemClock.elapsedRealtime() - t0) / 1000.0, before, mem()) +
                ((r as? String)?.let { "\n      $it" } ?: "")
            save(); r
        } catch (e: Throwable) {
            failed = true
            ChatterboxProvider.record(e)
            val full = ErrorReport.full(e)
            if (firstError == null) firstError = "Etapa $id ($name):\n$full"
            lines += "[$id] $name: ERROR en %.2f s · antes: %s · durante/después: %s\n      %s".format(
                (SystemClock.elapsedRealtime() - t0) / 1000.0, before, mem(), ErrorReport.short(e))
            save(); null
        }
    }

    fun run(text: String, voiceId: String?, onStage: (String) -> Unit): Result {
        val dir = provider.dir
        lines += "=== Prueba de Chatterbox por etapas · Viral Studio AI ==="
        lines += "Fecha: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        lines += "App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · compilación ${BuildConfig.BUILD_TYPE} · commit ${BuildConfig.GIT_SHA} · ofuscada: ${if (BuildConfig.MINIFIED) "sí (traducir con su mapping.txt)" else "no"}"
        lines += "Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ABI ${Build.SUPPORTED_ABIS.joinToString()} · ${Runtime.getRuntime().availableProcessors()} núcleos"
        lines += "Estado: " + runCatching { DeviceState.snapshot(context) }.getOrDefault("—")
        lines += "Qwen cargado ahora: ${LocalLlm.OPEN.get()} · hilos para Chatterbox: ${provider.threads()} · pasos: ${provider.flowSteps}"
        ChatterboxProvider.processFatal?.let { lines += "AVISO: este proceso ya tuvo un fallo de inicialización ($it). Reinicia la app para una prueba limpia." }
        lines += "Memoria inicial: ${mem()}"
        lines += ""
        save()

        onStage("A · bibliotecas nativas")
        stage("A", "Cargar bibliotecas nativas (libonnxruntime.so, libonnxruntime4j_jni.so)") {
            System.loadLibrary("onnxruntime"); System.loadLibrary("onnxruntime4j_jni")
            val lib = File(context.applicationInfo.nativeLibraryDir)
            "carpeta ${lib.path} · " + (lib.listFiles()?.filter { it.name.contains("onnx") }?.joinToString { "${it.name} ${it.length() shr 10} KB" } ?: "bibliotecas dentro de la APK (sin extraer)")
        }
        onStage("B · runtime")
        stage("B", "Inicializar ONNX Runtime") {
            val env = ai.onnxruntime.OrtEnvironment.getEnvironment()
            "versión ${env.version} · proveedores ${ai.onnxruntime.OrtEnvironment.getAvailableProviders()}"
        }
        onStage("C · manifiesto y SHA-256")
        val manifest = stage("C", "Leer manifiesto y verificar el paquete (tamaño y SHA-256 de cada archivo)", needsPrevious = false) {
            val m = CbPackage.read(dir) ?: error("No hay manifest.json en ${dir.path}")
            val p = CbPackage.problems(dir); check(p.isEmpty()) { p.joinToString("; ") }
            val bad = ArrayList<String>()
            val buf = ByteArray(1 shl 20)
            for ((name, f) in m.files) {
                val md = MessageDigest.getInstance("SHA-256")
                File(dir, name).inputStream().use { i -> while (true) { val r = i.read(buf); if (r < 0) break; md.update(buf, 0, r) } }
                if (!md.digest().joinToString("") { "%02x".format(it) }.equals(f.sha256, true)) bad += name
            }
            check(bad.isEmpty()) { "SHA-256 distinto (paquete dañado): $bad" }
            m
        }
        if (manifest != null) lines[lines.size - 1] += "\n      ${manifest.id} · formato ${manifest.format} · ${manifest.files.size} archivos íntegros · ${manifest.voices.size} voces · ${manifest.quantization}"
        onStage("D · tokenizador")
        stage("D", "Cargar el tokenizador y comparar con los ids del original", needsPrevious = false) {
            val tok = CbTokenizer(File(dir, "tokenizer.json").readText())
            tok.selfTest()?.let { error(it) }
            "«${CbTokenizer.SELF_TEST_TEXT}» → ${CbTokenizer.SELF_TEST_IDS.size} ids idénticos al original"
        }
        onStage("E · modelos")
        stage("E", "Cargar los 4 modelos ONNX y comprobar entradas/salidas") {
            val env = ai.onnxruntime.OrtEnvironment.getEnvironment()
            val opts = ai.onnxruntime.OrtSession.SessionOptions().apply { setIntraOpNumThreads(provider.threads()); setInterOpNumThreads(1) }
            ChatterboxEngine.EXPECTED_IO.keys.joinToString("\n      ") { f ->
                val t0 = SystemClock.elapsedRealtime()
                env.createSession(File(dir, f).path, opts).use { s ->
                    ChatterboxEngine.checkIo(f, s)
                    "$f: ${s.numInputs} entradas / ${s.numOutputs} salidas · ${(SystemClock.elapsedRealtime() - t0)} ms"
                }
            }
        }
        onStage("F · voces")
        stage("F", "Leer las voces y comprobar los tensores", needsPrevious = false) {
            val m = manifest ?: CbPackage.read(dir) ?: error("sin manifiesto")
            val dim = CbTables(File(dir, "tables.f16"), m).use { it.dim }
            m.voices.joinToString("\n      ") { v ->
                val voice = CbVoice.read(File(dir, "voices/${v.id}.cbv"))
                val p = voice.problems(dim); check(p.isEmpty()) { "${v.id}: ${p.joinToString("; ")}" }
                "${v.id}: ${voice.condRows}×${voice.dim} · ${voice.promptTokens.size} tokens y ${voice.featFrames} tramas mel de referencia · x-vector ${voice.embedding.size}"
            }
        }
        var wav: File? = null
        var pcm: Pcm? = null
        onStage("G · inferencia")
        stage("G", "Cargar el motor completo y sintetizar (sin Internet)") {
            val m = manifest!!
            val voice = voiceId?.takeIf { v -> m.voices.any { it.id == v } } ?: m.voices.first().id
            ChatterboxEngine.load(dir, provider.threads()).use { e ->
                val r = e.synthesize(text, voice, ChatterboxEngine.Params(flowSteps = provider.flowSteps, seed = 1, maxSeconds = (text.length / 9f + 2.5f).coerceIn(4f, 40f))) { onStage("G · $it") }
                check(!r.hitLimit) { "La frase superó la duración esperada (posible repetición)" }
                pcm = Pcm(r.sampleRate, r.samples)
                val secs = r.samples.size.toDouble() / r.sampleRate
                val peak = r.samples.maxOf { kotlin.math.abs(it) }
                check(secs > 0.5 && peak > 0.01) { "El audio generado está vacío o en silencio (%.2f s, pico %.3f)".format(secs, peak) }
                "voz $voice · carga %.1f s · texto %d tokens · voz %d tokens en %.1f s (%.1f tok/s; 25 = tiempo real) · decodificador %.1f s · audio %.1f s · pico %.2f · total %.1f s para %.1f s de audio"
                    .format(e.loadSeconds, r.textTokens, r.speechTokens, r.lmSeconds, r.speechTokens / r.lmSeconds, r.decoderSeconds, secs, peak, e.loadSeconds + r.lmSeconds + r.decoderSeconds, secs)
            }
        }
        onStage("H · WAV")
        stage("H", "Guardar el archivo WAV") {
            val f = File(context.filesDir, "voice-samples/chatterbox-prueba-${System.currentTimeMillis()}.wav")
            Pcm.writeWav(pcm!!, f)
            check(f.length() > 44) { "WAV vacío" }
            wav = f
            "${f.name} · ${f.length() shr 10} KB · ${pcm!!.rate} Hz mono"
        }
        lines += "Estado final: " + runCatching { DeviceState.snapshot(context) }.getOrDefault("—")
        ChatterboxProvider.firstFailure?.let { if (firstError == null) firstError = "Anterior en este proceso:\n$it" }
        firstError?.let { lines += ""; lines += "--- PRIMER ERROR (traza completa) ---"; lines += it }
        save()
        return Result(!failed, lines.joinToString("\n"), wav)
    }

    /** Marca el resultado de la reproducción (etapa I, la hace la pantalla). */
    fun appendPlayback(result: String) {
        val text = if (reportFile.isFile) reportFile.readText() else ""
        reportFile.writeText(text.trimEnd() + "\n[I] Reproducir el audio: $result\n")
    }
}
