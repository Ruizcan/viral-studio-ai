package com.viralstudio.ai.factory

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.viralstudio.ai.BuildConfig
import com.viralstudio.ai.ai.DeviceState
import com.viralstudio.ai.ai.LocalLlm
import com.viralstudio.ai.ai.ModelStore
import com.viralstudio.ai.audio.AudioStats
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.engine.compose.CompositionLoader
import com.viralstudio.ai.engine.compose.CompositionMixer
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.export.FrameRenderer
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.export.ProjectSource
import com.viralstudio.ai.export.VideoExporter
import com.viralstudio.ai.export.VideoQc
import com.viralstudio.ai.generator.RemoteModelException
import com.viralstudio.ai.generator.ScriptGenerator
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.VoiceSpec
import com.viralstudio.ai.narrative.comp.CompCatalog
import com.viralstudio.ai.narrative.comp.ProductionPlan
import com.viralstudio.ai.render.ProjectAssets
import com.viralstudio.ai.render2d.NarrativeSource
import com.viralstudio.ai.voice.ErrorReport
import com.viralstudio.ai.voice.NarrationDirector
import com.viralstudio.ai.voice.SpeechRequest
import com.viralstudio.ai.voice.VoiceException
import com.viralstudio.ai.voice.VoicePrefs
import com.viralstudio.ai.voice.VoiceProvider
import com.viralstudio.ai.voice.VoiceRegistry
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Resultado de una prueba física, tal como se midió en el teléfono. */
@Serializable
data class BenchResult(
    val id: String,
    val title: String,
    /** OK | AVISO | FALLO | OMITIDA */
    val status: String,
    val at: Long,
    val ms: Long,
    val peakPssMb: Long,
    val minFreeMb: Long,
    val thermalBefore: String,
    val thermalAfter: String,
    val batteryBeforeC: Float? = null,
    val batteryAfterC: Float? = null,
    val summary: String,
    val details: List<String> = emptyList(),
    val error: String? = null,
    /** Archivo producido para escucharlo o verlo (WAV de la voz, mezcla…), si lo hay. */
    val artifact: String? = null,
)

/**
 * Asistente de pruebas físicas: cada componente del flujo se prueba por separado, con sus
 * entradas reales y el mismo código que usa la producción (no hay rutas de prueba aparte).
 * Mide tiempo, memoria máxima del proceso (PSS), RAM libre mínima, estado térmico y
 * temperatura de la batería antes y después. Nunca descarga modelos: si falta uno, la prueba
 * queda OMITIDA con el motivo. Las pruebas en línea (Gemini) gastan 1 solicitud y sólo se
 * ejecutan cuando el usuario las pulsa.
 */
class TestBench(context: Context) {
    private val ctx = context.applicationContext
    val dir = File(ctx.filesDir, "bench").apply { mkdirs() }
    private val resultsFile = File(dir, "resultados.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    data class Test(val id: String, val title: String, val what: String, val online: Boolean = false, val minutes: String = "< 1 min")

    class Skipped(message: String) : Exception(message)
    private class Outcome(val status: String, val summary: String, val details: List<String>, val artifact: String? = null)

    companion object {
        val TESTS = listOf(
            Test("qwen", "Guionista Qwen (local)", "Carga el modelo ya instalado y escribe un guion hipotético de 20 s.", minutes = "1–4 min"),
            Test("gemini_guion", "Guionista Gemini", "Un guion de 20 s en UNA solicitud con tu clave (gasta 1 solicitud).", online = true),
            Test("chatterbox", "Voz Chatterbox LATAM", "Carga el paquete instalado y narra una frase (sin caché).", minutes = "1–3 min"),
            Test("gemini_tts", "Voz Gemini TTS", "Narra una frase con tu clave (gasta 1 solicitud).", online = true),
            Test("narrativo", "Motor narrativo 2D/2.5D", "Producción «El humano sin teléfono» → proyecto → 2 s renderizados."),
            Test("composicion", "Motor de composición", "Compila todas las composiciones incluidas (ciudad, vehículos, cámaras)."),
            Test("gles", "Renderizado OpenGL ES 3D", "3 s de anatomía 3D a 1080×1920 con el codificador del teléfono."),
            Test("motion", "Motion graphics", "3 s de la composición V2 con gráficos y subtítulos."),
            Test("mezcla", "Mezcla de audio", "Voz + música + ambiente + efectos de la V2; picos, recortes y silencios."),
            Test("mp4", "Exportación MP4 completa", "Video V2 completo 1080×1920@30 con audio AAC, guardado en la galería.", minutes = "1–5 min"),
        )
        const val IDEA = "Qué pasaría si la Luna desapareciera de repente"
        const val VOICE_TEXT = "¿Qué pasaría si la Luna desapareciera esta noche? Las mareas serían mucho más pequeñas."
        private const val V2 = "compositions/trafico-v2.json"
        private const val V2_WAV = "compositions/trafico-mapa.wav"
        private const val NARRATIVE = "productions/humano-sin-telefono.json"
        private const val MEDICAL = "projects/cicatriza-herida.json"
    }

    fun results(): List<BenchResult> = runCatching {
        json.decodeFromString(ListSerializer(BenchResult.serializer()), resultsFile.readText())
    }.getOrDefault(emptyList())

    private fun store(r: BenchResult) {
        val all = results().filter { it.id != r.id } + r
        resultsFile.writeText(json.encodeToString(ListSerializer(BenchResult.serializer()), all))
    }

    fun clear() { resultsFile.delete() }

    private fun batteryC(): Float? = runCatching {
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
    }.getOrNull()

    private fun thermal() = Diagnostics.thermalName(ctx.getSystemService(PowerManager::class.java).currentThermalStatus)

    /** Ejecuta una prueba, la mide y guarda su resultado. Nunca lanza: los fallos quedan en el resultado. */
    suspend fun run(id: String, step: (String) -> Unit): BenchResult {
        val test = TESTS.first { it.id == id }
        val thermalBefore = thermal(); val batBefore = batteryC()
        val mem = MemoryPeak(ctx)
        val t0 = SystemClock.elapsedRealtime()
        var error: String? = null
        val o = try {
            when (id) {
                "qwen" -> qwen(step)
                "gemini_guion" -> geminiScript(step)
                "chatterbox" -> voice("chatterbox", step)
                "gemini_tts" -> voice("gemini", step)
                "narrativo" -> narrative(step)
                "composicion" -> compositions(step)
                "gles" -> gles(step)
                "motion" -> motion(step)
                "mezcla" -> mix(step)
                "mp4" -> mp4(step)
                else -> throw IllegalArgumentException("Prueba desconocida: $id")
            }
        } catch (e: Skipped) {
            Outcome("OMITIDA", e.message ?: "omitida", emptyList())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = ErrorReport.short(e)
            val diag = (e as? RemoteModelException)?.diagnostic ?: (e as? VoiceException)?.diagnostic
            Outcome("FALLO", e.message ?: e.javaClass.simpleName, listOfNotNull(diag?.let { com.viralstudio.ai.generator.QuotaError.redact(it) }))
        } finally {
            mem.close()
            System.gc()
        }
        val r = BenchResult(id, test.title, o.status, System.currentTimeMillis(), SystemClock.elapsedRealtime() - t0, mem.peakPssMb,
            mem.minFreeMb.takeIf { it != Long.MAX_VALUE } ?: 0, thermalBefore, thermal(), batBefore, batteryC(), o.summary, o.details, error, o.artifact)
        store(r)
        return r
    }

    // ------------------------------------------------------------------ guionistas

    private fun hookLine(first: String?): String {
        val f = first?.trim().orEmpty()
        return if (f.startsWith("¿Qué pasaría si", ignoreCase = true)) "Gancho hipotético correcto: «${f.take(90)}»"
        else "AVISO: la primera frase no empieza por «¿Qué pasaría si…?»: «${f.take(90)}»"
    }

    private fun qwen(step: (String) -> Unit): Outcome {
        val store = ModelStore(ctx)
        val m = store.selected() ?: throw Skipped("No hay modelo de IA local instalado. Impórtalo en Configuración › Modelo de IA (esta prueba no descarga nada).")
        step("Cargando ${m.name} (${m.sizeMb} MB)…")
        val t0 = SystemClock.elapsedRealtime()
        return LocalLlm.load(m.file, File(ctx.cacheDir, "llm").apply { mkdirs() }, threads = store.threads(), conditions = { DeviceState.snapshot(ctx) }).use { llm ->
            val load = SystemClock.elapsedRealtime() - t0
            step("Escribiendo un guion de 20 s…")
            val o = ScriptGenerator.narrative(llm, IDEA, "hipotetico", 20, "banco-qwen", seed = 7)
            val calls = o.audit.calls
            val tps = calls.mapNotNull { it.stats?.decodeTokensPerSecond }.takeIf { it.isNotEmpty() }?.average()
            File(dir, "qwen-auditoria.txt").writeText(o.audit.text())
            val lines = o.project?.scenes?.map { it.narration }.orEmpty()
            val details = buildList {
                add("Modelo: ${m.name} · ${DeviceState.cpu()} · hilos ${llm.threads ?: "del motor"}")
                add("Carga %.1f s · %d llamadas · %s".format(load / 1000.0, calls.size, tps?.let { "generación %.1f tok/s".format(it) } ?: "sin métricas de tokens"))
                if (lines.isNotEmpty()) add(hookLine(lines.first()))
                lines.forEachIndexed { i, l -> add("${i + 1}. $l") }
                o.warnings.take(6).forEach { add("Aviso: $it") }
                o.errors.take(6).forEach { add("Error: $it") }
            }
            if (o.project == null) Outcome("FALLO", "El modelo no produjo un guion válido", details)
            else Outcome(if (lines.firstOrNull()?.trim()?.startsWith("¿Qué pasaría si", true) == true) "OK" else "AVISO",
                "Guion válido: ${o.project.scenes.size} escenas", details, File(dir, "qwen-auditoria.txt").absolutePath)
        }
    }

    private fun geminiScript(step: (String) -> Unit): Outcome {
        ScriptEngines.geminiIssue(ctx)?.let { throw Skipped(it.first) }
        val provider = ScriptEngines.gemini(ctx)
        step("Enviando 1 solicitud a ${provider.label}…")
        val o = ScriptGenerator.narrative(provider, IDEA, "hipotetico", 20, "banco-gemini", seed = 7)
        File(dir, "gemini-auditoria.txt").writeText(o.audit.text())
        val lines = o.project?.scenes?.map { it.narration }.orEmpty()
        val details = buildList {
            add("Modelo: ${provider.label} · solicitudes: ${o.audit.calls.size}")
            if (lines.isNotEmpty()) add(hookLine(lines.first()))
            lines.forEachIndexed { i, l -> add("${i + 1}. $l") }
            o.warnings.take(6).forEach { add("Aviso: $it") }
            o.errors.take(6).forEach { add("Error: $it") }
        }
        return if (o.project == null) Outcome("FALLO", "Gemini no produjo un guion válido", details)
        else Outcome(if (lines.firstOrNull()?.trim()?.startsWith("¿Qué pasaría si", true) == true) "OK" else "AVISO",
            "Guion válido: ${o.project.scenes.size} escenas", details, File(dir, "gemini-auditoria.txt").absolutePath)
    }

    // ------------------------------------------------------------------ voces

    private suspend fun voice(engine: String, step: (String) -> Unit): Outcome {
        val reg = VoiceRegistry(ctx)
        val p: VoiceProvider = reg.get(engine)
        val av = p.availability()
        if (!av.ready) throw Skipped("${p.title}: ${av.status} ${av.action ?: ""}".trim())
        val style = NarrationDirector.Style.CURIOSIDAD
        val chosen = VoicePrefs(ctx).defaultFor(style.id)?.takeIf { it.engine == engine }?.voice
            ?: if (engine == "gemini") reg.gemini.settings.voice else null
        val direction = NarrationDirector.direct(listOf(VOICE_TEXT), style).first()
        step("Cargando ${p.title}…")
        val work = File(ctx.cacheDir, "bench-voz").apply { deleteRecursively(); mkdirs() }
        return p.open().use { s ->
            step(if (p.capabilities.sendsTextOnline) "Enviando 1 solicitud a ${p.title}…" else "Narrando una frase con ${p.title}…")
            val t0 = SystemClock.elapsedRealtime()
            val spoken = s.speak(SpeechRequest(VOICE_TEXT, chosen, "es-US", direction), work)
            val synth = (SystemClock.elapsedRealtime() - t0) / 1000.0
            val st = AudioStats.of(spoken.pcm)
            val wav = File(dir, "voz-$engine.wav"); Pcm.writeWav(spoken.pcm, wav)
            val rtf = synth / spoken.pcm.seconds.coerceAtLeast(0.01f)
            val details = listOf(
                "Modelo: ${s.model} · voz: ${chosen ?: "predeterminada"}",
                "Carga %.1f s · síntesis %.1f s para %.1f s de audio (×%.2f del tiempo real)".format(s.loadSeconds, synth, spoken.pcm.seconds, rtf),
                "Audio: ${st.summary()} · ${spoken.pcm.rate} Hz",
                "Controles reales del motor: ${p.capabilities.realControls().joinToString()}",
                "Escúchala con «Reproducir» y juzga la calidad: la prueba sólo mide, no evalúa la naturalidad.",
            )
            val audible = st.peakDb > -30f && spoken.pcm.seconds > 1f
            Outcome(if (audible) "OK" else "FALLO", if (audible) "Frase narrada: %.1f s de audio".format(spoken.pcm.seconds) else "El audio está vacío o es demasiado bajo",
                details, wav.absolutePath)
        }
    }

    // ------------------------------------------------------------------ motores

    private fun asset(name: String) = ctx.assets.open(name).bufferedReader().use { it.readText() }

    /** Fragmento de una fuente: permite medir el render real sin exportar el video entero. */
    private class Clip(val inner: FrameSource, val start: Int, frames: Int) : FrameSource {
        override val config: VideoConfig = inner.config.let { VideoConfig(it.width, it.height, it.fps, frames.coerceAtMost(it.durationInFrames - start).coerceAtLeast(1)) }
        override val label get() = inner.label + " (fragmento)"
        override fun validate() = inner.validate()
        override fun open(assets: android.content.res.AssetManager): FrameRenderer {
            val r = inner.open(assets)
            return object : FrameRenderer {
                override fun render(frame: Int, width: Int, height: Int) = r.render(frame + start, width, height)
                override val evalNanos get() = r.evalNanos
                override fun release() = r.release()
            }
        }
    }

    /** Render real (GLES → MediaCodec) de un fragmento y QC de los fotogramas decodificados del MP4. */
    private fun renderClip(source: FrameSource, start: Int, frames: Int, step: (String) -> Unit): Pair<List<String>, Boolean> {
        val out = File(ctx.cacheDir, "bench-render.mp4")
        val pm = ctx.getSystemService(PowerManager::class.java)
        val clip = Clip(source, start, frames)
        val t0 = SystemClock.elapsedRealtime()
        val stats = VideoExporter(ctx.assets).export(source = clip, output = out, thermalStatus = { pm.currentThermalStatus }) { f, total ->
            if (f % 15 == 0) step("Renderizando $f de $total…")
        }
        val ms = SystemClock.elapsedRealtime() - t0
        val qc = runCatching { VideoQc.analyze(out, null) }.getOrElse { listOf("QC no disponible: ${it.message}") }
        out.delete()
        val okFormat = stats.width == 1080 && stats.height == 1920 && stats.samplesInFile == stats.framesRendered
        return listOf(
            "Render: ${stats.framesRendered} fotogramas en %.1f s (%.1f fps) · %s%s".format(ms / 1000.0, stats.framesRendered * 1000f / ms.coerceAtLeast(1),
                stats.encoderName, if (stats.rotated) " (codificado girado 90°)" else ""),
            "MP4: ${stats.width}×${stats.height} @ ${stats.fps} fps · ${stats.samplesInFile} muestras · ${stats.sizeBytes / 1024} KB",
            "Tiempos: ${stats.timings.summary(stats.framesRendered)}",
        ) + qc to okFormat
    }

    private fun narrative(step: (String) -> Unit): Outcome {
        step("Convirtiendo la producción en proyecto…")
        val t0 = SystemClock.elapsedRealtime()
        val project = ProductionPlan(CompCatalog.parse(asset(NARRATIVE))).toProject("banco-narrativo", VoiceSpec())
        val errors = NarrativeCatalog.validate(project)
        if (errors.isNotEmpty()) return Outcome("FALLO", "Proyecto no válido", errors.take(8))
        val tl = NarrativeTimeline(project)
        val build = SystemClock.elapsedRealtime() - t0
        val (render, ok) = renderClip(NarrativeSource(tl), tl.totalFrames / 4, 60, step)
        return Outcome(if (ok) "OK" else "FALLO", "«${project.title}»: ${project.scenes.size} escenas, %.1f s (duración estimada sin voz)".format(tl.totalFrames / tl.fps.toFloat()),
            listOf("Proyecto en $build ms") + render)
    }

    private fun compositions(step: (String) -> Unit): Outcome {
        val lib = ProjectAssets(ctx).library
        val names = ctx.assets.list("compositions").orEmpty().filter { it.endsWith(".json") }.sorted()
        val details = ArrayList<String>(); var failed = 0
        for (n in names) {
            step("Compilando $n…")
            val t0 = SystemClock.elapsedRealtime()
            when (val r = CompositionLoader.load(asset("compositions/$n"), lib)) {
                is CompositionLoader.Result.Ok -> {
                    val rep = r.compiled.report
                    details += "$n: %d ms · %.1f s · %d planos · %d gráficos · %d efectos · %d avisos".format(SystemClock.elapsedRealtime() - t0, rep.totalSeconds,
                        rep.shots.size, rep.graphics, r.compiled.sound?.cues?.size ?: 0, rep.warnings.size)
                    rep.warnings.take(3).forEach { details += "   aviso: $it" }
                }
                is CompositionLoader.Result.Failed -> { failed++; details += "$n: ERROR · ${r.errors.take(3).joinToString(" | ")}" }
            }
        }
        return Outcome(if (failed == 0) "OK" else "FALLO", "${names.size - failed} de ${names.size} composiciones compiladas", details)
    }

    private fun v2(): Pair<com.viralstudio.ai.engine.compose.CompiledComposition, ProjectAssets> {
        val pa = ProjectAssets(ctx)
        return when (val r = CompositionLoader.load(asset(V2), pa.library)) {
            is CompositionLoader.Result.Ok -> r.compiled to pa
            is CompositionLoader.Result.Failed -> error("La composición V2 no compila: ${r.errors.take(3).joinToString(" | ")}")
        }
    }

    private fun gles(step: (String) -> Unit): Outcome {
        step("Preparando la escena 3D…")
        val pa = ProjectAssets(ctx)
        val p = ProjectJson.decodeFromString(VideoProject.serializer(), asset(MEDICAL)).copy(quality = "medio")
        val ev = ProjectEvaluator(p, pa.library, pa.models)
        val start = if (p.scenes.size > 1) ev.timeline.sceneStartFrame(1) else 0
        val (render, ok) = renderClip(ProjectSource(ev, pa), start, 90, step)
        return Outcome(if (ok) "OK" else "FALLO", "«${p.title}» · calidad media · 3 s", render)
    }

    private fun motion(step: (String) -> Unit): Outcome {
        step("Compilando la composición V2…")
        val (c, pa) = v2()
        val ev = ProjectEvaluator(c.project.copy(quality = "medio"), pa.library, pa.models)
        val total = ev.timeline.durationInFrames
        val (render, ok) = renderClip(ProjectSource(ev, pa), (total * 0.45f).toInt(), 90, step)
        return Outcome(if (ok) "OK" else "FALLO", "${c.report.graphics} gráficos y subtítulos «${c.report.captionSync}» en la V2", render +
            "Revisa el video completo (prueba MP4) para juzgar la legibilidad: esta prueba comprueba que se dibujan, no su calidad.")
    }

    private fun mix(step: (String) -> Unit): Outcome {
        step("Mezclando voz, música, ambiente y efectos…")
        val (c, _) = v2()
        val plan = c.sound ?: return Outcome("FALLO", "La composición V2 no tiene plan de sonido", emptyList())
        val voice = ctx.assets.open(V2_WAV).use { Pcm.readWav(it.readBytes()) }
        val t0 = SystemClock.elapsedRealtime()
        val m = CompositionMixer.mix(plan, voice)
        val ms = SystemClock.elapsedRealtime() - t0
        val st = AudioStats.of(m)
        val video = c.report.totalSeconds
        val wav = File(dir, "mezcla-v2.wav"); Pcm.writeWav(m, wav)
        val problems = buildList {
            if (st.clipped > m.rate / 100) add("recortes: ${st.clipped} muestras")
            if (st.trailingSilence > 1f) add("silencio final de %.1f s".format(st.trailingSilence))
            if (kotlin.math.abs(st.seconds - video) > 0.5f) add("la mezcla dura %.1f s y el video %.1f s".format(st.seconds, video))
            if (st.peakDb > -0.1f) add("pico a %.1f dBFS".format(st.peakDb))
        }
        return Outcome(if (problems.isEmpty()) "OK" else "AVISO", if (problems.isEmpty()) "Mezcla correcta" else problems.joinToString("; "), listOf(
            "Mezcla en $ms ms · ${st.summary()}",
            "Voz: %.2f s · video: %.2f s".format(voice.seconds, video),
            "Música ${plan.music}" + (plan.ambience?.let { ", ambiente $it" } ?: "") + " · ${plan.cues.size} efectos: " + plan.cues.groupBy { it.id }.entries.joinToString(", ") { "${it.value.size} ${it.key}" },
            "Escúchala con «Reproducir»: la voz debe entenderse siempre por encima de la música.",
        ), wav.absolutePath)
    }

    private suspend fun mp4(step: (String) -> Unit): Outcome {
        if (ExportController.state.value is ExportState.Running) throw Skipped("Hay otra exportación en curso; espera a que termine.")
        step("Compilando la composición V2…")
        val (c, _) = v2()
        val project = File(dir, "trafico-v2.proyecto.json").apply { writeText(ProjectJson.encodeToString(VideoProject.serializer(), c.project)) }
        val wav = File(dir, "trafico-mapa.wav").apply { ctx.assets.open(V2_WAV).use { i -> outputStream().use { o -> i.copyTo(o) } } }
        ExportController.acknowledge()
        ExportService.startProject(ctx, project, "medio", 1, wav)
        // Espera al servicio real (el mismo que exporta los proyectos) hasta que termine. El estado
        // se dejó en reposo antes de empezar, así que cualquier final que llegue es de esta prueba.
        val deadline = SystemClock.elapsedRealtime() + 30 * 60_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            when (val s = ExportController.state.value) {
                is ExportState.Running -> { step("${s.phase.ifBlank { "Exportando" }} · ${s.frame}/${s.totalFrames} · %.1f fps".format(s.renderFps)) }
                is ExportState.Finished -> {
                    val v = s.videos.firstOrNull() ?: return Outcome("FALLO", "La exportación terminó sin video", emptyList())
                    val st = v.stats
                    val audioOk = v.audio != null && kotlin.math.abs(v.audio.audioSeconds - v.audio.videoSeconds) < 0.5f
                    val ok = st.width == 1080 && st.height == 1920 && st.fps == 30 && st.samplesInFile == st.framesRendered && audioOk
                    return Outcome(if (ok) "OK" else "FALLO", "${v.displayName} guardado en la galería", listOf(
                        "MP4: ${st.width}×${st.height} @ ${st.fps} fps · ${st.framesRendered} fotogramas (${st.samplesInFile} en el archivo) · %.2f s · %.1f MB".format(st.durationUs / 1e6, st.sizeBytes / 1048576.0),
                        "Codificador: ${st.encoderName}${if (st.rotated) " (girado 90°)" else ""} · render %.1f s (%.1f fps)".format(st.elapsedMs / 1000.0, st.framesRendered * 1000f / st.elapsedMs.coerceAtLeast(1)),
                        v.audio?.let { "Audio AAC: %.2f s · video %.2f s · %d Hz".format(it.audioSeconds, it.videoSeconds, it.sampleRate) } ?: "Sin pista de audio",
                    ) + v.notes, v.uri.toString())
                }
                is ExportState.Failed -> return Outcome("FALLO", s.message, emptyList())
                is ExportState.Cancelled -> return Outcome("FALLO", "Exportación cancelada", emptyList())
                ExportState.Idle -> Unit
            }
            delay(500)
        }
        return Outcome("FALLO", "La exportación no terminó en 30 minutos", emptyList())
    }

    // ------------------------------------------------------------------ informe

    fun report(): String = buildString {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        appendLine("=== Asistente de pruebas · Viral Studio AI ===")
        appendLine("Fecha del informe: ${fmt.format(Date())}")
        appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE} · commit ${BuildConfig.GIT_SHA}")
        appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${DeviceState.cpu()}")
        appendLine("Memoria: ${Diagnostics.memory(ctx)} · estado: ${runCatching { DeviceState.snapshot(ctx) }.getOrDefault("—")}")
        val byId = results().associateBy { it.id }
        for (t in TESTS) {
            appendLine()
            val r = byId[t.id]
            if (r == null) { appendLine("[${t.title}] SIN EJECUTAR"); continue }
            appendLine("[${r.title}] ${r.status} · ${fmt.format(Date(r.at))} · %.1f s".format(r.ms / 1000.0))
            appendLine("  ${r.summary}")
            appendLine("  Memoria: pico del proceso ${r.peakPssMb} MB · RAM libre mínima ${r.minFreeMb} MB")
            appendLine("  Temperatura: ${r.thermalBefore} → ${r.thermalAfter}" +
                (if (r.batteryBeforeC != null && r.batteryAfterC != null) " · batería %.1f → %.1f °C".format(r.batteryBeforeC, r.batteryAfterC) else ""))
            r.details.forEach { appendLine("  · $it") }
            r.error?.let { appendLine("  Error técnico: $it") }
        }
    }
}
