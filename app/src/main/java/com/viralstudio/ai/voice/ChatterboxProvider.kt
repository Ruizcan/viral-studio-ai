package com.viralstudio.ai.voice

import android.content.Context
import android.net.Uri
import android.os.StatFs
import com.viralstudio.ai.ai.ModelStore
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.voice.chatterbox.CbPackage
import com.viralstudio.ai.voice.chatterbox.ChatterboxEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Chatterbox Multilingual es-MX/LATAM (Resemble AI, MIT), local en el teléfono con ONNX Runtime.
 *
 * Los pesos NO van en la APK: se importa un paquete `.zip` (≈ 810 MB) generado con
 * `tools/chatterbox-export` a partir de los pesos oficiales `t3_es_mx_latam` y `s3gen_v3`
 * (conversión ONNX + int8). La importación verifica el SHA-256 de cada archivo.
 */
class ChatterboxProvider(private val context: Context) : VoiceProvider {
    val dir: File = File(context.filesDir, "voices/chatterbox")
    private val prefs = context.getSharedPreferences("voice_chatterbox", Context.MODE_PRIVATE)

    /** Pasos del decodificador: 10 = calidad del original; 6 = más rápido. */
    var flowSteps: Int
        get() = prefs.getInt("steps", 10)
        set(v) { prefs.edit().putInt("steps", v.coerceIn(4, 10)).apply() }

    override val id = "chatterbox"
    override val title = "Chatterbox LATAM (local, sin Internet)"
    override val capabilities = Capabilities(
        offline = true, sendsTextOnline = false, styleInstructions = false, rate = false, pitch = false,
        expressiveness = true, wordTimings = false,
    )
    override val requirements = listOf(
        "El paquete de voz «chatterbox-latam-v1.zip» (≈ 810 MB), importado desde el teléfono. No va dentro de la APK.",
        "≈ 2 GB de memoria libre mientras narra. Qwen ya se libera antes de narrar y el render 3D empieza después.",
    )
    override val limitations = listOf(
        "Conversión propia (ONNX + int8) del modelo oficial LATAM: su velocidad y calidad en TU teléfono sólo se conocen tras la prueba de 15 s.",
        "No admite instrucciones de estilo, ritmo ni énfasis; sólo expresividad («exaggeration») y guía (CFG) por escena. Medido en PC: su efecto es pequeño (del orden de cambiar la semilla); la interpretación se nota sobre todo en las pausas reales y en el propio texto.",
        "Sin tiempos por palabra: subtítulos repartidos dentro de la duración real de cada frase.",
        "Voces incluidas: las dos de referencia de la demo oficial. El audio NO lleva la marca de agua Perth del original.",
    )

    fun packageProblems(): List<String> = CbPackage.problems(dir)
    fun manifestPresent(): Boolean = File(dir, CbPackage.MANIFEST).isFile
    fun installedBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    override fun availability(): Availability {
        processFatal?.let { return Availability(false, "Chatterbox falló al inicializarse en este proceso ($it).", "Reinicia la app (botón «Reiniciar la app» en la pestaña Voz).") }
        val p = packageProblems()
        if (p.isEmpty()) {
            val m = CbPackage.read(dir)!!
            return Availability(true, "Instalado: ${m.id} · ${m.voices.size} voces · ${installedBytes() / 1_000_000} MB · decodificador de $flowSteps pasos")
        }
        return if (!File(dir, CbPackage.MANIFEST).exists()) Availability(false, "No instalado.", "Importa el paquete chatterbox-latam-v1.zip (ver docs/VOZ.md).")
        else Availability(false, "Paquete incompleto o dañado: ${p.take(3).joinToString("; ")}", "Vuelve a importarlo.")
    }

    override suspend fun voices(): List<VoiceOption> =
        CbPackage.read(dir)?.voices?.map { VoiceOption(it.id, it.label, it.description, "es-MX", offline = true) } ?: emptyList()

    override suspend fun open(): VoiceSession = withContext(Dispatchers.Default) {
        val av = availability()
        if (!av.ready) throw VoiceException("Chatterbox LATAM: ${av.status} ${av.action ?: ""}".trim())
        if (com.viralstudio.ai.ai.LocalLlm.OPEN.get() > 0)
            throw VoiceException("Qwen sigue cargado en memoria: espera a que termine el guion antes de cargar Chatterbox (no se cargan los dos a la vez).")
        val threads = threads()
        val engine = try { ChatterboxEngine.load(dir, threads) }
        catch (e: OutOfMemoryError) { record(e); throw VoiceException("No hay memoria suficiente para cargar Chatterbox. Cierra otras apps y vuelve a intentarlo.", cause = e) }
        catch (e: Throwable) { record(e); throw VoiceException("No se pudo cargar Chatterbox: ${ErrorReport.short(e)}", cause = e) }
        val steps = flowSteps
        val firstVoice = engine.manifest.voices.first().id
        object : VoiceSession {
            override val model = "${engine.manifest.id} (ONNX int8, $threads hilos, $steps pasos)"
            override val loadSeconds = engine.loadSeconds
            override suspend fun speak(request: SpeechRequest, workDir: File): SpokenScene {
                val voice = request.voice?.takeIf { v -> engine.manifest.voices.any { it.id == v } } ?: firstVoice
                val d = request.direction
                val ctx = currentCoroutineContext()
                val text = request.text.replace("*", "").trim()
                // Una narración en español va a ≈ 12–16 caracteres/s: si el modelo se alarga mucho más
                // (pausas o balbuceo), se reintenta una vez con otra semilla y, si no, se avisa.
                val limit = (text.length / 9f + 2.5f).coerceIn(4f, 40f)
                var r: ChatterboxEngine.Result? = null
                for (attempt in 0..1) {
                    r = withContext(Dispatchers.Default) {
                        try {
                            engine.synthesize(text, voice, ChatterboxEngine.Params(
                                exaggeration = d.exaggeration.coerceIn(0.25f, 1.2f),
                                cfgWeight = d.cfgWeight.coerceIn(0f, 1f),
                                flowSteps = steps,
                                seed = text.hashCode().toLong() + attempt * 7919L,
                                maxSeconds = limit,
                            ), cancelled = { !ctx.isActive })
                        } catch (e: ChatterboxEngine.Cancelled) {
                            throw VoiceException("Cancelado", VoiceException.Kind.CANCELLED, e)
                        } catch (e: OutOfMemoryError) {
                            throw VoiceException("Chatterbox se quedó sin memoria en esta frase.", cause = e)
                        } catch (e: VoiceException) { throw e } catch (e: Throwable) {
                            record(e)
                            throw VoiceException("Chatterbox falló: ${ErrorReport.short(e)}", cause = e)
                        }
                    }
                    if (!r.hitLimit) break
                }
                r!!
                if (r.hitLimit) throw VoiceException("Chatterbox alargó la frase más de lo normal (%.0f s para %d caracteres) dos veces; no se usa ese audio. Prueba otra vez, otra voz o acorta la frase.".format(limit, text.length))
                return SpokenScene(Pcm(r.sampleRate, r.samples), null)
            }
            override fun close() = engine.close()
        }
    }

    fun threads(): Int = ModelStore(context).threads().takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

    /** Clave de caché: cambia si cambia el paquete o la calidad. */
    fun cacheModel(): String = "${CbPackage.read(dir)?.id ?: "?"}/$flowSteps"

    /**
     * Importa el paquete `.zip` desde [uri]: extrae a una carpeta temporal, verifica tamaño y
     * SHA-256 de CADA archivo contra el manifiesto y sólo entonces reemplaza el instalado.
     */
    suspend fun import(uri: Uri, progress: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val parent = dir.parentFile!!.apply { mkdirs() }
        val free = StatFs(parent.path).availableBytes
        if (free < 1_000_000_000L) throw VoiceException("Espacio libre insuficiente: hay ${free / 1_000_000} MB y el paquete necesita ≈ 1000 MB.")
        val tmp = File(parent, "chatterbox.importando").apply { deleteRecursively(); mkdirs() }
        val hashes = HashMap<String, Pair<String, Long>>()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw VoiceException("No se pudo abrir el archivo elegido.")
            ZipInputStream(input.buffered(1 shl 16)).use { zip -> extract(zip, tmp, hashes, progress, 0) }
            val m = CbPackage.read(tmp) ?: throw VoiceException("El archivo no es un paquete Chatterbox (falta manifest.json).")
            if (m.format != CbPackage.FORMAT) throw VoiceException("Formato de paquete ${m.format} no compatible con esta versión de la app.")
            progress("Verificando ${m.files.size} archivos…")
            for ((name, f) in m.files) {
                val h = hashes[name] ?: throw VoiceException("Falta $name en el paquete.")
                if (h.second != f.bytes || !h.first.equals(f.sha256, ignoreCase = true)) throw VoiceException("$name está dañado (SHA-256 distinto). Descárgalo de nuevo.")
            }
            val problems = CbPackage.problems(tmp)
            if (problems.isNotEmpty()) throw VoiceException("Paquete incompleto: ${problems.joinToString("; ")}")
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) throw VoiceException("No se pudo instalar el paquete.")
            "Chatterbox instalado: ${m.id}, ${m.voices.size} voces, ${installedBytes() / 1_000_000} MB, SHA-256 verificado."
        } catch (e: Throwable) {
            tmp.deleteRecursively()
            throw e
        }
    }

    private var extracted = 0L

    /**
     * Extrae [zip] en [tmp] calculando el SHA-256 de cada archivo. Si dentro hay otro .zip (la descarga
     * de un artefacto de GitHub Actions envuelve el paquete), lo recorre sin guardarlo.
     */
    private suspend fun extract(zip: ZipInputStream, tmp: File, hashes: MutableMap<String, Pair<String, Long>>, progress: (String) -> Unit, depth: Int) {
        if (depth == 0) extracted = 0L
        val buf = ByteArray(1 shl 16)
        while (true) {
            val e = zip.nextEntry ?: break
            if (e.isDirectory) continue
            val name = e.name.replace('\\', '/').trimStart('/')
            if (name.split('/').any { it == ".." } || name.isBlank()) throw VoiceException("El .zip contiene rutas no válidas: no se importa.")
            if (name.endsWith(".zip", ignoreCase = true)) {
                if (depth > 0) throw VoiceException("El .zip tiene demasiados niveles de archivos comprimidos.")
                extract(ZipInputStream(object : java.io.FilterInputStream(zip) { override fun close() {} }), tmp, hashes, progress, depth + 1)
                continue
            }
            if (depth == 0 && name.substringAfterLast('/').let { it.endsWith(".sha256") || it.endsWith(".wav") }) continue
            val out = File(tmp, name).apply { parentFile!!.mkdirs() }
            val md = MessageDigest.getInstance("SHA-256")
            var n = 0L
            out.outputStream().buffered(1 shl 16).use { o ->
                while (true) {
                    if (!currentCoroutineContext().isActive) throw VoiceException("Importación cancelada", VoiceException.Kind.CANCELLED)
                    val r = zip.read(buf); if (r < 0) break
                    o.write(buf, 0, r); md.update(buf, 0, r); n += r; extracted += r
                    if (extracted % (50L shl 20) < r) progress("Importando… ${extracted / 1_000_000} MB")
                }
            }
            hashes[name] = md.digest().joinToString("") { "%02x".format(it) } to n
        }
    }

    fun uninstall() { dir.deleteRecursively() }

    companion object {
        /** Fallo de inicialización estática o de biblioteca nativa en ESTE proceso (no se reintenta: hay que reiniciar). */
        @Volatile var processFatal: String? = null
        /** PRIMER error completo de este proceso (no lo pisan los errores posteriores). */
        @Volatile var firstFailure: String? = null
        @Volatile var lastFailure: String? = null

        fun record(e: Throwable) {
            val full = ErrorReport.full(e)
            if (firstFailure == null) firstFailure = full
            lastFailure = full
            if (ErrorReport.isProcessFatal(e) && processFatal == null) processFatal = ErrorReport.short(e)
        }
    }
}
