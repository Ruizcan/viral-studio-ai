package com.viralstudio.ai.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viralstudio.ai.ai.DeviceState
import com.viralstudio.ai.ai.LocalLlm
import com.viralstudio.ai.ai.ModelStore
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.factory.BatchItem
import com.viralstudio.ai.factory.Diagnostics
import com.viralstudio.ai.factory.FactoryBatch
import com.viralstudio.ai.factory.FactoryController
import com.viralstudio.ai.factory.FactoryProgress
import com.viralstudio.ai.factory.FactoryRequest
import com.viralstudio.ai.factory.MemoryPeak
import com.viralstudio.ai.generator.MedicalKnowledge
import com.viralstudio.ai.generator.ScriptGenerator
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.voice.SystemTts
import com.viralstudio.ai.voice.VoiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FactoryViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val dir = File(app.filesDir, "factory").apply { mkdirs() }
    val batchFile = File(dir, "batch.json")
    private val store = ModelStore(app)

    private val _request = MutableStateFlow(FactoryRequest(kind = "narrativo", seed = (System.currentTimeMillis() % 100_000).toInt()))
    val request: StateFlow<FactoryRequest> = _request.asStateFlow()
    private val _ideasText = MutableStateFlow("")
    val ideasText: StateFlow<String> = _ideasText.asStateFlow()

    private val _voices = MutableStateFlow<List<VoiceInfo>>(emptyList())
    val voices: StateFlow<List<VoiceInfo>> = _voices.asStateFlow()
    private val _voiceStatus = MutableStateFlow("Buscando voces en español…")
    val voiceStatus: StateFlow<String> = _voiceStatus.asStateFlow()

    private val _models = MutableStateFlow<List<ModelStore.Model>>(emptyList())
    val models: StateFlow<List<ModelStore.Model>> = _models.asStateFlow()
    private val _selectedModel = MutableStateFlow<ModelStore.Model?>(null)
    val selectedModel: StateFlow<ModelStore.Model?> = _selectedModel.asStateFlow()
    private val _modelBusy = MutableStateFlow<String?>(null)
    val modelBusy: StateFlow<String?> = _modelBusy.asStateFlow()
    private val _benchmark = MutableStateFlow<String?>(null)
    val benchmark: StateFlow<String?> = _benchmark.asStateFlow()
    private val _threads = MutableStateFlow(store.threads())
    val threads: StateFlow<Int> = _threads.asStateFlow()

    /** Resultado de «Probar solo el guion» (sin renderizar). */
    data class ScriptPreview(
        val ok: Boolean,
        val title: String,
        val summary: String,
        val scenes: List<String>,
        val warnings: List<String>,
        val errors: List<String>,
        val audit: String,
        val projectPath: String?,
        /** Duración (s) de la narración importada para este guion, si la hay. */
        val importedSeconds: Float? = null,
    )
    private val _scriptPreview = MutableStateFlow<ScriptPreview?>(null)
    val scriptPreview: StateFlow<ScriptPreview?> = _scriptPreview.asStateFlow()
    private val _scriptBusy = MutableStateFlow<String?>(null)
    val scriptBusy: StateFlow<String?> = _scriptBusy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _lastBatch = MutableStateFlow<FactoryBatch?>(null)
    val lastBatch: StateFlow<FactoryBatch?> = _lastBatch.asStateFlow()

    val progress: StateFlow<FactoryProgress?> = FactoryController.state
    val exportState: StateFlow<ExportState> = ExportController.state

    val topics: List<String> by lazy {
        runCatching { MedicalKnowledge.parse(app.assets.open("knowledge/medico.json").bufferedReader().use { it.readText() }).temas.map { it.titulo } }.getOrDefault(emptyList())
    }

    init {
        refreshModels()
        refreshBatch()
        _benchmark.value = store.lastBenchmark()
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val tts = SystemTts.create(app)
                val vs = tts.spanishVoices()
                tts.shutdown()
                _voices.value = vs
                _voiceStatus.value = when {
                    vs.isEmpty() -> "El motor de voz no tiene voces en español. Instala una (ver «Voces sin Internet»)."
                    vs.none { it.offline } -> "Hay voces en español, pero ninguna descargada para usar sin Internet."
                    else -> "${vs.count { it.offline }} voces en español disponibles sin conexión"
                }
            } catch (e: Exception) {
                _voiceStatus.value = e.message ?: "Motor de voz no disponible"
            }
        }
    }

    fun update(t: (FactoryRequest) -> FactoryRequest) {
        val before = _request.value
        var r = t(before)
        // Al cambiar de tipo, el estilo de subtítulos sigue al tipo (se puede cambiar después).
        if (r.kind != before.kind) r = r.copy(subtitleStyle = if (r.kind == "medico") "medico" else "narrativo", subtitleY = if (r.kind == "medico") 0.70f else 0.72f)
        _request.value = r
    }

    fun setIdeas(text: String) { _ideasText.value = text }
    fun dismissMessage() { _message.value = null }

    fun refreshModels() {
        _models.value = store.list()
        _selectedModel.value = store.selected()
    }

    fun refreshBatch() {
        _lastBatch.value = Diagnostics.lastBatch(ctx)
    }

    private fun running() = exportState.value is ExportState.Running || progress.value?.running == true

    /** Botón «Generar»: crea el lote y arranca el servicio en primer plano. */
    fun generate() {
        if (running()) { _message.value = "Ya hay una generación en curso."; return }
        val r = _request.value.copy(ideas = _ideasText.value.lines().map { it.trim() }.filter { it.isNotEmpty() })
        val errs = r.validate()
        if (errs.isNotEmpty()) { _message.value = errs.joinToString("\n"); return }
        if (store.selected() == null) { _message.value = "Instala primero el modelo de IA local (botón «Modelo de IA»)."; return }
        engineProblem(r.voice.engine)?.let { _message.value = it; return }
        archiveBatch()
        val id = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val b = FactoryBatch.create(id, System.currentTimeMillis(), r)
        b.save(batchFile)
        _lastBatch.value = b
        FactoryController.clear()
        ExportService.startFactory(ctx, batchFile)
        _request.value = _request.value.copy(seed = _request.value.seed + 1)
    }

    /**
     * Demostraciones SIN IA: renderiza los proyectos de demostración incluidos en la app con el
     * mismo proceso (voz, subtítulos, render, audio, MP4). Sirve para probar el teléfono sin el
     * modelo. Se indica claramente que el guion es una demo, no generado.
     */
    fun generateDemos() {
        if (running()) { _message.value = "Ya hay una generación en curso."; return }
        val r = _request.value
        val names = if (r.kind == "narrativo") listOf("narrative/sin-dormir-nunca.json", "narrative/la-puerta-del-pasillo.json", "narrative/bostezo-contagioso.json")
        else listOf("projects/cicatriza-herida.json", "projects/foliculo-inflamado.json", "projects/nervio-regeneracion.json")
        archiveBatch()
        val id = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val demoDir = File(dir, "projects").apply { mkdirs() }
        val n = r.count.coerceIn(1, names.size)
        val b = FactoryBatch.create(id, System.currentTimeMillis(), r.copy(autoIdeas = false, ideas = listOf("demo"), count = n))
        b.ideasSource = "demostraciones incluidas en la app (sin IA)"
        b.items.forEachIndexed { i, item ->
            val text = ctx.assets.open(names[i]).bufferedReader().use { it.readText() }
            val f = File(demoDir, "demo-$id-${i + 1}.json").apply { writeText(text) }
            item.idea = "Demostración incluida (sin IA)"
            item.title = if (r.kind == "narrativo") NarrativeCatalog.parse(text).title else ProjectJson.decodeFromString(VideoProject.serializer(), text).title
            item.projectPath = f.absolutePath
            item.status = BatchItem.SCRIPTED
        }
        b.save(batchFile)
        _lastBatch.value = b
        FactoryController.clear()
        ExportService.startFactory(ctx, batchFile)
    }

    fun stop() = ExportController.requestCancel()

    /** Continúa un lote interrumpido (los videos terminados y los guiones escritos se conservan). */
    fun resume() {
        if (running()) return
        val b = FactoryBatch.load(batchFile) ?: return
        b.finished = false
        b.save(batchFile)
        ExportService.startFactory(ctx, batchFile)
    }

    val voiceRegistry = com.viralstudio.ai.voice.VoiceRegistry(app)

    /** null si el motor puede usarse; si no, el motivo (nunca se cambia de motor en silencio). */
    fun engineProblem(engine: String): String? {
        if (engine == "importado") return "La narración importada se usa desde «Probar solo el guion» (un audio por video), no en lotes automáticos."
        val p = voiceRegistry.get(engine)
        val a = p.availability()
        return if (a.ready) null else "${p.title}: ${a.status} ${a.action ?: ""}".trim()
    }

    /** Continúa un lote en pausa cambiando el motor de voz (p. ej. si se agotó la cuota de Gemini). */
    fun resumeWithEngine(engine: String) {
        if (running()) return
        engineProblem(engine)?.let { _message.value = it; return }
        val b = FactoryBatch.load(batchFile) ?: return
        val nb = b.copy(request = b.request.copy(voice = b.request.voice.copy(engine = engine, name = null)))
        nb.finished = false
        nb.save(batchFile)
        _lastBatch.value = nb
        ExportService.startFactory(ctx, batchFile)
    }

    fun retryFailed() {
        if (running()) return
        val b = FactoryBatch.load(batchFile) ?: return
        b.resetFailed()
        b.save(batchFile)
        _lastBatch.value = b
        ExportService.startFactory(ctx, batchFile)
    }

    private fun archiveBatch() {
        if (!batchFile.isFile) return
        val hist = File(dir, "history").apply { mkdirs() }
        batchFile.copyTo(File(hist, "batch-${System.currentTimeMillis()}.json"), overwrite = true)
        hist.listFiles()?.sortedBy { it.name }?.dropLast(20)?.forEach { it.delete() }
    }

    fun copyDiagnostics() {
        viewModelScope.launch(Dispatchers.Default) {
            val extra = listOf("Voces: ${_voiceStatus.value}") + _voices.value.take(8).map { "  · ${it.label} (calidad ${it.quality})" } +
                listOfNotNull(progress.value?.let { "Progreso actual: video ${it.videoIndex}/${it.videoCount} · ${it.stageName} · ${it.detail} · ${it.renderFps} fps" }) +
                listOf("prueba-guion" to "Última «Probar solo el guion»", "prueba-modelo" to "Última «Probar modelo»").mapNotNull { (f, t) ->
                    File(dir, "audit/$f.txt").takeIf { it.isFile }?.let { "\n##### $t #####\n" + it.readText().take(24_000) }
                }
            val text = Diagnostics.report(ctx, FactoryBatch.load(batchFile), extra)
            withContext(Dispatchers.Main) {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnóstico Viral Studio AI", text))
                _message.value = "Diagnóstico copiado (${text.length} caracteres). Pégalo en el chat."
            }
        }
    }

    // ---------------------------------------------------------------- modelo

    fun importModel(uri: Uri) {
        if (_modelBusy.value != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _modelBusy.value = "Copiando el modelo…"
            try {
                val m = store.import(uri) { p -> _modelBusy.value = "Copiando el modelo… ${(p * 100).toInt()} %" }
                _message.value = "Modelo instalado: ${m.name} (${m.sizeMb} MB). Pulsa «Probar modelo» para medir su velocidad."
            } catch (e: Exception) {
                _message.value = e.message ?: "No se pudo importar el modelo"
            } finally {
                _modelBusy.value = null
                refreshModels()
            }
        }
    }

    fun selectModel(m: ModelStore.Model) { store.select(m); refreshModels() }

    fun deleteModel(m: ModelStore.Model) {
        if (running()) { _message.value = "Espera a que termine la generación."; return }
        store.delete(m); refreshModels()
    }

    /**
     * Mantiene la CPU despierta durante una prueba de la IA (minutos de cálculo): sin esto, al
     * apagarse la pantalla Android duerme o frena la CPU y la generación se vuelve varias veces
     * más lenta. La pantalla se mantiene encendida desde la UI mientras la prueba está activa.
     */
    private fun awake(tag: String): PowerManager.WakeLock =
        ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:$tag")
            .apply { setReferenceCounted(false); acquire(45 * 60 * 1000L) }

    /** Hilos de CPU para la IA local (0 = automático). Se aplica al cargar el modelo. */
    fun setThreads(n: Int) { store.saveThreads(n); _threads.value = n }

    /** Prueba real del modelo: carga, guion por etapas de 15 s, compilación y memoria máxima. */
    fun benchmarkModel() {
        val m = store.selected() ?: return
        if (_modelBusy.value != null || running()) return
        viewModelScope.launch(Dispatchers.Default) {
            _modelBusy.value = "Cargando el modelo (puede tardar un minuto)…"
            val awake = awake("prueba-modelo")
            val mem = MemoryPeak(ctx)
            try {
                val t0 = SystemClock.elapsedRealtime()
                LocalLlm.load(m.file, File(ctx.cacheDir, "llm").apply { mkdirs() }, threads = store.threads(), conditions = { DeviceState.snapshot(ctx) }).use { llm ->
                    val load = SystemClock.elapsedRealtime() - t0
                    _modelBusy.value = "Generando un guion de prueba por etapas…"
                    val o = ScriptGenerator.narrative(llm, "Un gato descubre que puede hablar", "humor", 15, "prueba", seed = 7)
                    val calls = o.audit.calls
                    val tps = calls.mapNotNull { it.stats?.decodeTokensPerSecond }.takeIf { it.isNotEmpty() }?.average()
                    val pre = calls.mapNotNull { it.stats?.prefillTokensPerSecond }.takeIf { it.isNotEmpty() }?.average()
                    mem.close()
                    val text = "${m.name} · ${DeviceState.cpu()} · hilos: ${llm.threads ?: "los del motor"}: carga ${"%.1f".format(load / 1000.0)} s · ${calls.size} llamadas · " +
                        (tps?.let { "generación %.1f tok/s".format(it) } ?: "sin métricas de tokens") + (pre?.let { " · lectura %.0f tok/s".format(it) } ?: "") + " · " +
                        (if (o.project != null) "guion válido (${o.project.scenes.size} escenas, ${o.warnings.size} avisos)" else "guion NO válido: ${o.errors.take(2).joinToString("; ")}") +
                        " · memoria: ${mem.summary()} · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}"
                    File(dir, "audit").mkdirs(); File(dir, "audit/prueba-modelo.txt").writeText(o.audit.text())
                    store.saveBenchmark(text)
                    _benchmark.value = text
                }
            } catch (e: Throwable) {
                val text = "${m.name}: la prueba falló: ${e.message ?: e.javaClass.simpleName}"
                store.saveBenchmark(text); _benchmark.value = text
            } finally {
                mem.close()
                if (awake.isHeld) awake.release()
                System.gc()
                _modelBusy.value = null
            }
        }
    }

    /**
     * Diagnóstico: genera SOLO el guion con la IA local (sin voz ni render) para la idea y el
     * tipo elegidos, y muestra el guion, las escenas compiladas y la auditoría completa.
     */
    fun testScript() {
        val m = store.selected() ?: run { _message.value = "Instala primero el modelo de IA local (botón «Modelo de IA»)."; return }
        if (_scriptBusy.value != null || _modelBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        val r = _request.value
        val written = _ideasText.value.lines().map { it.trim() }.firstOrNull { it.isNotBlank() }
        viewModelScope.launch(Dispatchers.Default) {
            _scriptBusy.value = "Cargando la IA local…"
            val awake = awake("prueba-guion")
            val mem = MemoryPeak(ctx)
            try {
                LocalLlm.load(m.file, File(ctx.cacheDir, "llm").apply { mkdirs() }, threads = store.threads(), conditions = { DeviceState.snapshot(ctx) }).use { llm ->
                    val knowledge = MedicalKnowledge.parse(ctx.assets.open("knowledge/medico.json").bufferedReader().use { it.readText() })
                    val idea = written ?: if (r.kind == "medico") knowledge.temas[r.seed.mod(knowledge.temas.size)].titulo else {
                        _scriptBusy.value = "La IA propone una idea…"
                        ScriptGenerator.ideas(llm, r.genre, 1, r.seed).firstOrNull() ?: error("La IA no propuso ninguna idea; escribe una.")
                    }
                    _scriptBusy.value = "Escribiendo el guion por etapas: $idea"
                    val id = "prueba-" + SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
                    val o = if (r.kind == "medico") ScriptGenerator.medical(llm, idea, knowledge, com.viralstudio.ai.render.ProjectAssets(ctx).library, r.seconds, id, r.seed)
                    else ScriptGenerator.narrative(llm, idea, r.genre, r.seconds, id, r.voice, r.seed)
                    mem.close()
                    o.audit.parser += "Memoria durante la IA: ${mem.summary()}"
                    o.audit.parser += "CPU: ${DeviceState.cpu()} · hilos pedidos al motor: ${llm.threads ?: "los del motor"}"
                    val proj = File(dir, "projects").apply { mkdirs() }.let { File(it, "$id.json") }
                    val title = when (o) {
                        is ScriptGenerator.Narrative -> o.project?.let { proj.writeText(NarrativeCatalog.encode(it)); it.title }
                        is ScriptGenerator.Medical -> o.project?.let { proj.writeText(ProjectJson.encodeToString(VideoProject.serializer(), it)); it.title }
                    }
                    val audit = o.audit.text()
                    File(dir, "audit").mkdirs(); File(dir, "audit/prueba-guion.txt").writeText(audit)
                    val calls = o.audit.calls
                    val summary = "${calls.size} llamadas · ${calls.sumOf { it.stats?.prefillTokens ?: 0 }} tokens de entrada · ${calls.sumOf { it.stats?.decodeTokens ?: 0 }} generados · " +
                        "%.0f s".format(calls.sumOf { it.stats?.seconds ?: 0.0 }) +
                        (calls.mapNotNull { it.stats?.decodeTokensPerSecond }.takeIf { it.isNotEmpty() }?.let { " · %.1f tok/s".format(it.average()) } ?: "") +
                        " · memoria: ${mem.summary()}"
                    _scriptPreview.value = ScriptPreview(title != null, title ?: idea, summary, scenesOf(o.script), o.warnings, o.errors, audit, proj.takeIf { it.isFile }?.absolutePath)
                }
            } catch (e: Throwable) {
                _scriptPreview.value = ScriptPreview(false, "Error", "", emptyList(), emptyList(), listOf(e.message ?: e.javaClass.simpleName), "La prueba falló: ${e.message ?: e}", null)
            } finally {
                mem.close()
                if (awake.isHeld) awake.release()
                System.gc()
                _scriptBusy.value = null
            }
        }
    }

    /** Escenas legibles a partir del guion compacto compilado (una entrada por ESCENA). */
    private fun scenesOf(script: String): List<String> {
        val out = ArrayList<StringBuilder>()
        script.lines().forEach { l ->
            when {
                l.startsWith("ESCENA:") -> out += StringBuilder(l.removePrefix("ESCENA:").trim())
                out.isNotEmpty() && (l.startsWith("ACCION:") || l.startsWith("OBJETO:")) -> out.last().append("\n").append(l)
                out.isNotEmpty() && l.startsWith("NARRA:") -> out.last().append("\n🎙 ").append(l.removePrefix("NARRA:").trim())
            }
        }
        return out.mapIndexed { i, b -> "Escena ${i + 1}: $b" }
    }

    fun dismissPreview() { _scriptPreview.value = null }

    fun copyText(label: String, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        _message.value = "Copiado (${text.length} caracteres). Pégalo en el chat."
    }

    /** Renderiza el guion revisado en «Probar solo el guion» (no se vuelve a llamar a la IA). */
    fun renderPreview() {
        val p = _scriptPreview.value ?: return
        val path = p.projectPath ?: return
        if (running()) { _message.value = "Ya hay una generación en curso."; return }
        val r0 = _request.value
        val r = if (p.importedSeconds != null) r0.copy(voice = r0.voice.copy(engine = "importado")) else r0
        if (p.importedSeconds == null) engineProblem(r.voice.engine)?.let { _message.value = it; return }
        archiveBatch()
        val id = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val b = FactoryBatch.create(id, System.currentTimeMillis(), r.copy(autoIdeas = false, ideas = listOf(p.title), count = 1))
        b.ideasSource = "guion de «Probar solo el guion» (IA local)"
        b.items[0].apply {
            title = p.title; projectPath = path; status = BatchItem.SCRIPTED
            auditPath = File(dir, "audit/prueba-guion.txt").takeIf { it.isFile }?.absolutePath
        }
        b.save(batchFile)
        _lastBatch.value = b
        _scriptPreview.value = null
        FactoryController.clear()
        ExportService.startFactory(ctx, batchFile)
    }

    /** Importa una narración grabada (WAV/MP3/M4A) para el guion de la prueba. */
    fun importNarration(uri: Uri) {
        val p = _scriptPreview.value ?: return
        val path = p.projectPath ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = File(path).readText()
                val id = if (_request.value.kind == "medico") ProjectJson.decodeFromString(VideoProject.serializer(), text).id else NarrativeCatalog.parse(text).id
                val secs = voiceRegistry.imported.import(id, uri)
                _scriptPreview.value = p.copy(importedSeconds = secs)
                _message.value = "Narración importada (%.1f s). Al renderizar, las escenas se adaptan a su duración real.".format(secs)
            } catch (e: Throwable) {
                _message.value = e.message ?: "No se pudo importar la narración"
            }
        }
    }

    // ---------------------------------------------------------------- voz

    private var preview: TextToSpeech? = null

    fun previewVoice() {
        val r = _request.value
        preview?.shutdown()
        preview = TextToSpeech(ctx) { st ->
            val t = preview ?: return@TextToSpeech
            if (st != TextToSpeech.SUCCESS) { _message.value = "El motor de voz no respondió."; return@TextToSpeech }
            t.voices?.firstOrNull { it.name == r.voice.name }?.let { t.voice = it } ?: t.setLanguage(Locale.forLanguageTag(r.voice.locale))
            t.setPitch(r.voice.pitch); t.setSpeechRate(r.voice.rate)
            t.speak("Hola. Así sonará la narración de tus videos.", TextToSpeech.QUEUE_FLUSH, null, "preview")
        }
    }

    override fun onCleared() { preview?.shutdown() }
}
