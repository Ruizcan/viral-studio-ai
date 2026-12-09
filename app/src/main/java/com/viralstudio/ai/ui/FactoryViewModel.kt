package com.viralstudio.ai.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.viralstudio.ai.generator.MedicalKnowledge
import com.viralstudio.ai.generator.ScriptPrompts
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
                listOfNotNull(progress.value?.let { "Progreso actual: video ${it.videoIndex}/${it.videoCount} · ${it.stageName} · ${it.detail} · ${it.renderFps} fps" })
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

    /** Prueba real: carga el modelo, genera un mini guion y mide tiempos y tokens/s. */
    fun benchmarkModel() {
        val m = store.selected() ?: return
        if (_modelBusy.value != null || running()) return
        viewModelScope.launch(Dispatchers.Default) {
            _modelBusy.value = "Cargando el modelo (puede tardar un minuto)…"
            val memBefore = Diagnostics.memory(ctx)
            try {
                val t0 = SystemClock.elapsedRealtime()
                LocalLlm.load(m.file, File(ctx.cacheDir, "llm").apply { mkdirs() }).use { llm ->
                    val load = SystemClock.elapsedRealtime() - t0
                    _modelBusy.value = "Generando un guion de prueba…"
                    val p = ScriptPrompts.narrative("Un gato descubre que puede hablar", "humor", 15)
                    val out = llm.generate(p.system, p.user, com.viralstudio.ai.narrative.script.Guion.RESPONSE_REGEX, 7, 400)
                    val memDuring = Diagnostics.memory(ctx)
                    val r = com.viralstudio.ai.narrative.script.NarrativeCompiler.compile(out, com.viralstudio.ai.narrative.script.NarrativeCompiler.Options(id = "prueba", targetSeconds = 15))
                    val text = "${m.name}: carga ${"%.1f".format(load / 1000.0)} s · ${llm.lastStats?.summary() ?: "sin métricas"} · " +
                        (if (r.ok) "guion válido (${r.project!!.scenes.size} escenas, ${r.warnings.size} avisos)" else "guion NO válido: ${r.errors.take(2).joinToString("; ")}") +
                        " · memoria antes: $memBefore · con el modelo cargado: $memDuring · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}"
                    store.saveBenchmark(text)
                    _benchmark.value = text
                }
            } catch (e: Throwable) {
                val text = "${m.name}: la prueba falló: ${e.message ?: e.javaClass.simpleName}"
                store.saveBenchmark(text); _benchmark.value = text
            } finally {
                System.gc()
                _modelBusy.value = null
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
