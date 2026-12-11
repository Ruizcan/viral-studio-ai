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
        /** Guion narrativo escena por escena (texto, intención, plan visual, avisos). */
        val details: List<SceneView> = emptyList(),
        /** Decisiones del director narrativo. */
        val plan: List<String> = emptyList(),
        /** Avisos del control de calidad que afectan al guion entero. */
        val qcGlobal: List<String> = emptyList(),
        /** Qué controles de interpretación aplica de verdad el motor de voz elegido. */
        val voiceInfo: String = "",
        val compare: Compare? = null,
        /** Último informe de la voz escuchada (motor, tiempos, intenciones aplicadas). */
        val voiceReport: String? = null,
        /** Proveedor del guion y skill usada. */
        val provider: String = "",
        val skill: List<String> = emptyList(),
        /** Modelo en línea que falló (para la tarjeta de error: probar, copiar diagnóstico, reanudar con otro). */
        val failedModel: String? = null,
        /** Afirmaciones por línea (tipo y respaldo) y si bloquean la exportación automática. */
        val claims: List<String> = emptyList(),
        val claimsSummary: String = "",
        val blocked: Boolean = false,
        /** Remates evaluados (humor). */
        val humor: List<String> = emptyList(),
        /** Comparación Qwen ↔ Gemini con la misma idea (texto del informe). */
        val providerComparison: String? = null,
    )

    data class SceneView(val index: Int, val role: String?, val narration: String, val cue: com.viralstudio.ai.narrative.VoiceCueSpec?,
                         val visual: String, val issues: List<String>)

    /** Dos interpretaciones de la misma escena, para escucharlas una tras otra. */
    data class Compare(val scene: Int, val a: String, val aLabel: String, val b: String, val bLabel: String)

    /** Estado editable del guion narrativo de la prueba (no se vuelve a llamar a la IA para recompilar). */
    private class StoryState(val idea: String, var story: com.viralstudio.ai.generator.StagedScript.Story, val audit: com.viralstudio.ai.generator.ScriptAudit,
                             val opt: com.viralstudio.ai.narrative.script.NarrativeCompiler.Options, val seconds: Int, val seed: Int, val path: File, val summary: String,
                             val providerId: String = com.viralstudio.ai.generator.ScriptProvider.QWEN, val wallMs: Long = 0, val memory: String? = null)
    private var storyState: StoryState? = null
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

    // ---------------------------------------------------------------- guionista (Qwen / Gemini)

    val geminiScript = com.viralstudio.ai.factory.GeminiScriptSettings(app)
    private val _scriptCfg = MutableStateFlow(0)
    /** Cambia cada vez que se modifican los ajustes del guionista (para refrescar la pantalla). */
    val scriptCfg: StateFlow<Int> = _scriptCfg.asStateFlow()
    private fun bump() { _scriptCfg.value = _scriptCfg.value + 1 }

    fun setGeminiScriptConsent(v: Boolean) { geminiScript.consent = v; bump() }
    fun setGeminiScriptModel(m: String) { if (m.isNotBlank()) geminiScript.model = m; bump() }
    fun setGeminiScriptLimit(n: Int) { geminiScript.dailyLimit = n; bump() }
    fun setGeminiGrounding(v: Boolean) { geminiScript.grounding = v; bump() }
    fun setGeminiOneRequest(v: Boolean) { geminiScript.oneRequest = v; bump() }
    fun scriptProviderProblem(id: String): String? = when (id) {
        com.viralstudio.ai.generator.ScriptProvider.GEMINI -> com.viralstudio.ai.factory.ScriptEngines.geminiProblem(ctx)
        else -> if (store.selected() == null) "Instala primero el modelo de IA local (botón «Modelo de IA»)." else null
    }

    /** Lista los modelos de texto que ofrece tu conexión de Gemini (no consume la cuota de generación). */
    fun fetchGeminiModels() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!geminiScript.consent) { _message.value = "Activa primero la autorización para enviar datos a Google."; return@launch }
                val list = com.viralstudio.ai.factory.ScriptEngines.listModels(ctx)
                geminiScript.knownModels = list.map { it.first }
                bump()
                _message.value = if (list.isEmpty()) "El servicio no devolvió modelos de texto." else "Modelos de texto disponibles: ${list.size}. Elige uno; Flash-Lite suele tener la cuota gratuita diaria más alta."
            } catch (e: Exception) { _message.value = "No se pudo obtener la lista de modelos: ${e.message}" }
        }
    }

    /**
     * Modos: profesional = Gemini escribe y Gemini TTS o Chatterbox narran (animación y render
     * siempre locales); autónomo = Qwen + Chatterbox, sin conexión; personalizado = libre.
     */
    fun setMode(mode: String) {
        update { r ->
            when (mode) {
                "profesional" -> r.copy(mode = mode, scriptProvider = com.viralstudio.ai.generator.ScriptProvider.GEMINI,
                    voice = if (r.voice.engine in setOf("gemini", "chatterbox")) r.voice else r.voice.copy(engine = "gemini", name = null))
                "autonomo" -> r.copy(mode = mode, scriptProvider = com.viralstudio.ai.generator.ScriptProvider.QWEN, voice = r.voice.copy(engine = "chatterbox", name = null))
                else -> r.copy(mode = mode)
            }
        }
    }

    fun setScriptProvider(id: String) = update { it.copy(scriptProvider = id, mode = "personalizado") }

    // ---------------------------------------------------------------- modelos de IA (guion y voz, por separado)

    private val aiHttp by lazy { com.viralstudio.ai.voice.GeminiHttp(ctx) }

    /** Modelo de guion elegido: «qwen-local» o el modelo de Gemini. */
    fun scriptModelId(r: FactoryRequest = _request.value): String =
        if (r.scriptProvider == com.viralstudio.ai.generator.ScriptProvider.QWEN) com.viralstudio.ai.generator.AiModels.QWEN else geminiScript.model

    /** Modelo de voz elegido: un TTS de Gemini, «chatterbox» u otro motor (android, importado). */
    fun voiceModelId(r: FactoryRequest = _request.value): String = when (r.voice.engine) {
        "gemini" -> voiceRegistry.gemini.settings.model
        "chatterbox" -> com.viralstudio.ai.generator.AiModels.CHATTERBOX
        else -> r.voice.engine
    }

    fun selectScriptModel(id: String) {
        if (id == com.viralstudio.ai.generator.AiModels.QWEN) { setScriptProvider(com.viralstudio.ai.generator.ScriptProvider.QWEN); return }
        geminiScript.model = id; bump()
        setScriptProvider(com.viralstudio.ai.generator.ScriptProvider.GEMINI)
    }

    fun selectVoiceModel(id: String) {
        if (id == com.viralstudio.ai.generator.AiModels.CHATTERBOX) { update { it.copy(voice = it.voice.copy(engine = "chatterbox", name = null), mode = "personalizado") }; return }
        if (id in com.viralstudio.ai.generator.AiModels.GEMINI_VOICE) {
            voiceRegistry.gemini.settings.model = id; bump()
            update { it.copy(voice = it.voice.copy(engine = "gemini", name = if (it.voice.engine == "gemini") it.voice.name else null), mode = "personalizado") }
        }
    }

    /** Estado de un modelo: disponibilidad (cuota, credencial, instalación) en una línea. */
    data class ModelStatus(val id: String, val label: String, val task: com.viralstudio.ai.generator.AiModels.Task, val usable: Boolean, val status: String, val today: Int, val limit: Int?)

    fun modelStatus(id: String): ModelStatus {
        val m = com.viralstudio.ai.generator.AiModels.of(id)
        val task = m?.task ?: com.viralstudio.ai.generator.AiModels.Task.VOICE
        val st = aiHttp.ledger.status(id, aiHttp::localTime)
        val setup: String? = when {
            id == com.viralstudio.ai.generator.AiModels.QWEN -> if (store.selected() == null) "Falta instalar el modelo local." else null
            id == com.viralstudio.ai.generator.AiModels.CHATTERBOX -> voiceRegistry.chatterbox.availability().takeIf { !it.ready }?.status
            task == com.viralstudio.ai.generator.AiModels.Task.SCRIPT -> when {
                !geminiScript.consent -> "Falta tu autorización para enviar la idea a Google."
                else -> aiHttp.connectionProblem()
            }
            else -> when {
                !voiceRegistry.gemini.settings.consent -> "Falta tu autorización para enviar el texto a Google."
                else -> aiHttp.connectionProblem()
            }
        }
        val usable = setup == null && st.usable
        val label = setup ?: st.label
        return ModelStatus(id, m?.label ?: id, task, usable, label, if (m?.remote == true) aiHttp.ledger.today(id) else 0, aiHttp.ledger.state(id).userDailyLimit)
    }

    /** Otros modelos gratuitos y autorizados de la misma tarea, utilizables ahora. */
    fun alternatives(task: com.viralstudio.ai.generator.AiModels.Task, current: String): List<ModelStatus> =
        (if (task == com.viralstudio.ai.generator.AiModels.Task.SCRIPT) com.viralstudio.ai.generator.AiModels.SCRIPT else com.viralstudio.ai.generator.AiModels.VOICE)
            .map { modelStatus(it.id) }.filter { it.id != current && it.usable }

    /** Pruebas de disponibilidad en curso o terminadas (modelo → resultado; null = en curso). */
    private val _probes = MutableStateFlow<Map<String, com.viralstudio.ai.voice.GeminiHttp.Probe?>>(emptyMap())
    val probes: StateFlow<Map<String, com.viralstudio.ai.voice.GeminiHttp.Probe?>> = _probes.asStateFlow()

    /** Prueba independiente de UN modelo en línea (gasta una solicitud de ese modelo). */
    fun probeModel(id: String) {
        val m = com.viralstudio.ai.generator.AiModels.of(id) ?: com.viralstudio.ai.generator.AiModels.Model(id, com.viralstudio.ai.generator.AiModels.Task.SCRIPT, id, true, "")
        if (!m.remote || _probes.value.containsKey(id) && _probes.value[id] == null) return
        val consent = if (m.task == com.viralstudio.ai.generator.AiModels.Task.SCRIPT) geminiScript.consent else voiceRegistry.gemini.settings.consent
        if (!consent) { _message.value = "Para probar ${m.label} falta tu autorización para enviar datos a Google."; return }
        _probes.value = _probes.value + (id to null)
        viewModelScope.launch(Dispatchers.IO) {
            val r = aiHttp.probe(m.task, id)
            _probes.value = _probes.value + (id to r)
            bump()
        }
    }

    /** Diagnóstico completo del último error de un modelo (sin clave), al portapapeles. */
    fun copyModelDiagnostic(id: String) {
        val st = aiHttp.ledger.state(id)
        val d = aiHttp.ledger.dayStats(id)
        val text = com.viralstudio.ai.generator.QuotaError.redact(buildString {
            appendLine("Modelo: $id (${com.viralstudio.ai.generator.AiModels.label(id)}) · conexión: ${aiHttp.describe()}")
            appendLine("Estado: ${aiHttp.ledger.status(id, aiHttp::localTime).label}")
            appendLine("Hoy (día del Pacífico): enviadas ${d.sent} · exitosas ${d.ok} · fallidas ${d.failed} · no enviadas ${d.skipped}" +
                (if (d.prompt != null || d.output != null) " · tokens entrada ${d.prompt ?: 0}, salida ${d.output ?: 0}" + (d.thought?.let { ", razonamiento $it" } ?: "") else " · tokens no informados"))
            if (st.probeAt > 0) appendLine("Última prueba: ${aiHttp.localTime(st.probeAt)} · ${if (st.probeOk == true) "correcta" else "fallida"} · ${st.probeDetail}")
            appendLine()
            append(st.diagnostic.ifBlank { "Sin errores registrados para este modelo." })
        })
        copyText("Diagnóstico de Gemini", text)
    }

    /** Totales de hoy de un modelo (solicitudes y tokens). */
    fun modelDay(id: String) = aiHttp.ledger.dayStats(id)
    fun hasDiagnostic(id: String) = aiHttp.ledger.state(id).diagnostic.isNotBlank()
    fun modelDiagnostic(id: String) = com.viralstudio.ai.generator.QuotaError.redact(aiHttp.ledger.state(id).diagnostic)

    /**
     * Desde la tarjeta de error de «Probar sólo el guion»: el USUARIO elige otro guionista
     * autorizado y se repite la prueba con él (la idea escrita se conserva).
     */
    fun retryScriptWith(id: String) {
        val st = modelStatus(id)
        if (!st.usable) { _message.value = "${st.label}: ${st.status}"; return }
        selectScriptModel(id)
        _scriptPreview.value = null
        testScript()
    }

    /** El usuario confirma que un modelo vuelve a estar disponible (p. ej. tras revisar AI Studio). */
    fun resetModelStatus(id: String) { aiHttp.ledger.clear(id); bump() }

    /** Límite diario que el usuario ve en AI Studio › Rate limit (0 = sin límite local). */
    fun setModelLimit(id: String, n: Int) { aiHttp.ledger.setUserLimit(id, n.takeIf { it > 0 }); bump() }

    /**
     * Continúa un lote en pausa con OTRO modelo que el usuario eligió (guion o voz). No se pierde
     * nada: los guiones escritos, los videos terminados y las narraciones en caché se conservan.
     */
    fun continueWithModel(task: com.viralstudio.ai.generator.AiModels.Task, id: String) {
        if (running()) return
        val st = modelStatus(id)
        if (!st.usable) { _message.value = "${st.label}: ${st.status}"; return }
        val b = FactoryBatch.load(batchFile) ?: return
        val req = if (task == com.viralstudio.ai.generator.AiModels.Task.SCRIPT) {
            if (id == com.viralstudio.ai.generator.AiModels.QWEN) b.request.copy(scriptProvider = com.viralstudio.ai.generator.ScriptProvider.QWEN)
            else { geminiScript.model = id; b.request.copy(scriptProvider = com.viralstudio.ai.generator.ScriptProvider.GEMINI) }
        } else {
            if (id == com.viralstudio.ai.generator.AiModels.CHATTERBOX) b.request.copy(voice = b.request.voice.copy(engine = "chatterbox", name = null))
            else { voiceRegistry.gemini.settings.model = id; b.request.copy(voice = b.request.voice.copy(engine = "gemini")) }
        }
        val nb = b.copy(request = req)
        nb.finished = false; nb.scriptPause = null
        nb.addLog("Continuación elegida por el usuario: ${task.label} con ${st.label}")
        nb.save(batchFile)
        _lastBatch.value = nb
        _request.value = _request.value.copy(scriptProvider = req.scriptProvider, voice = _request.value.voice.copy(engine = req.voice.engine))
        bump()
        FactoryController.clear()
        ExportService.startFactory(ctx, batchFile)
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
        scriptProviderProblem(r.scriptProvider)?.let { _message.value = it; return }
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
        val names = if (r.kind == "narrativo") listOf("productions/humano-sin-telefono.json", "narrative/sin-dormir-nunca.json", "narrative/la-puerta-del-pasillo.json", "narrative/bostezo-contagioso.json")
        else listOf("projects/cicatriza-herida.json", "projects/foliculo-inflamado.json", "projects/nervio-regeneracion.json")
        archiveBatch()
        val id = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val demoDir = File(dir, "projects").apply { mkdirs() }
        val n = r.count.coerceIn(1, names.size)
        val b = FactoryBatch.create(id, System.currentTimeMillis(), r.copy(autoIdeas = false, ideas = listOf("demo"), count = n))
        b.ideasSource = "demostraciones incluidas en la app (sin IA)"
        b.items.forEachIndexed { i, item ->
            val raw = ctx.assets.open(names[i]).bufferedReader().use { it.readText() }
            // las producciones por planos se convierten en proyecto con la voz elegida
            val text = if (names[i].startsWith("productions/")) NarrativeCatalog.encode(
                com.viralstudio.ai.narrative.comp.ProductionPlan(com.viralstudio.ai.narrative.comp.CompCatalog.parse(raw)).toProject("demo-$id-${i + 1}", r.voice)) else raw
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

    /** Aprueba manualmente un guion en revisión (datos sin respaldo) y lo pone en la cola de render. */
    fun approveReviewed(index: Int) {
        if (running()) return
        val b = FactoryBatch.load(batchFile) ?: return
        val it = b.items.getOrNull(index)?.takeIf { it.status == BatchItem.REVIEW } ?: return
        it.status = BatchItem.SCRIPTED
        it.notes = it.notes + "Aprobado manualmente con ${it.claims.size} afirmaciones sin respaldo: ${it.claims.joinToString(" | ")}"
        it.error = null; it.failedStage = null
        b.finished = false
        b.save(batchFile); _lastBatch.value = b
        ExportService.startFactory(ctx, batchFile)
    }

    /** Descarta un guion en revisión (no se exporta). */
    fun discardReviewed(index: Int) {
        if (running()) return
        val b = FactoryBatch.load(batchFile) ?: return
        val it = b.items.getOrNull(index)?.takeIf { it.status == BatchItem.REVIEW } ?: return
        it.status = BatchItem.ERROR
        it.failedStage = "Verificación de datos"
        it.error = "Descartado por el usuario: afirmaciones sin respaldo."
        b.save(batchFile); _lastBatch.value = b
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
            val extra = listOf(com.viralstudio.ai.voice.GeminiHttp(ctx).ledger.summary(), "Modelos elegidos: guion ${scriptModelId()} · voz ${voiceModelId()}", "Voces: ${_voiceStatus.value}") + _voices.value.take(8).map { "  · ${it.label} (calidad ${it.quality})" } +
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

    /** Ejecuta [block] con el proveedor de guion elegido (carga y descarga la IA local si es Qwen). */
    private suspend fun <T> withProvider(id: String, block: suspend (com.viralstudio.ai.generator.ScriptProvider, MemoryPeak?) -> T): T {
        val lib = com.viralstudio.ai.factory.ScriptEngines.library(ctx)
        if (id == com.viralstudio.ai.generator.ScriptProvider.GEMINI) return block(com.viralstudio.ai.factory.ScriptEngines.gemini(ctx), null)
        val m = store.selected() ?: error("Instala primero el modelo de IA local (botón «Modelo de IA»).")
        val mem = MemoryPeak(ctx)
        try {
            return LocalLlm.load(m.file, File(ctx.cacheDir, "llm").apply { mkdirs() }, threads = store.threads(), conditions = { DeviceState.snapshot(ctx) }).use { llm ->
                block(com.viralstudio.ai.generator.QwenLocalScriptProvider(llm, lib), mem)
            }
        } finally { mem.close() }
    }

    private fun summaryOf(audit: com.viralstudio.ai.generator.ScriptAudit, mem: MemoryPeak?, wallMs: Long): String {
        val calls = audit.calls
        return "${calls.size} llamadas · ${calls.sumOf { it.stats?.prefillTokens ?: 0 }} tokens de entrada · ${calls.sumOf { it.stats?.decodeTokens ?: 0 }} generados · " +
            "%.0f s de modelo · %.0f s en total".format(calls.sumOf { it.stats?.seconds ?: 0.0 }, wallMs / 1000.0) +
            (calls.mapNotNull { it.stats?.decodeTokensPerSecond }.takeIf { it.isNotEmpty() }?.let { " · %.1f tok/s".format(it.average()) } ?: "") +
            " · memoria: " + (mem?.summary() ?: "en línea (sin modelo local)")
    }

    /**
     * Diagnóstico: genera SOLO el guion (sin voz ni render) con el guionista elegido (IA local o
     * Gemini) y muestra el guion, la clasificación de datos, el humor, la dirección y la auditoría.
     */
    fun testScript() {
        val r = _request.value
        scriptProviderProblem(r.scriptProvider)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || _modelBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        val written = _ideasText.value.lines().map { it.trim() }.firstOrNull { it.isNotBlank() }
        viewModelScope.launch(Dispatchers.Default) {
            _scriptBusy.value = if (r.scriptProvider == com.viralstudio.ai.generator.ScriptProvider.GEMINI) "Conectando con Gemini…" else "Cargando la IA local…"
            val awake = awake("prueba-guion")
            try {
                withProvider(r.scriptProvider) { provider, mem ->
                    val llm = provider.model
                    val knowledge = MedicalKnowledge.parse(ctx.assets.open("knowledge/medico.json").bufferedReader().use { it.readText() })
                    // Con Gemini y sin idea escrita, la idea la propone el modelo en la MISMA solicitud del guion.
                    val idea0 = written ?: if (r.kind == "medico") knowledge.temas[r.seed.mod(knowledge.temas.size)].titulo else if (provider.remote) "" else {
                        _scriptBusy.value = "La IA propone una idea…"
                        ScriptGenerator.ideas(llm, r.genre, 1, r.seed).firstOrNull() ?: error("La IA no propuso ninguna idea; escribe una.")
                    }
                    var idea = idea0
                    _scriptBusy.value = if (idea.isBlank()) "Idea y guion en una solicitud (${provider.label})…" else "Escribiendo el guion (${provider.label}): $idea"
                    val id = "prueba-" + SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
                    val t0 = SystemClock.elapsedRealtime()
                    if (r.kind != "medico") {
                        val opt = com.viralstudio.ai.narrative.script.NarrativeCompiler.Options(id = id, idea = idea, targetSeconds = r.seconds, voice = r.voice, seed = r.seed, generator = provider.label)
                        val audit = com.viralstudio.ai.generator.ScriptAudit("narrativo 2D/2.5D", idea)
                        audit.provider = provider.label
                        val st = provider.story(audit, idea, r.genre, r.seconds, emptyList(), r.seed, emptyList(), emptyList(), emptyList())
                        st?.idea?.let { idea = it }
                        if (st != null) {
                            _scriptBusy.value = "Eligiendo recursos y dirección visual…"
                            com.viralstudio.ai.generator.StagedScript.compileStory(if (st.directions != null) null else llm, audit, idea, st, r.seconds, opt, r.seed, st.directions)
                        }
                        mem?.close()
                        val wall = SystemClock.elapsedRealtime() - t0
                        val summary = summaryOf(audit, mem, wall)
                        if (st == null) {
                            audit.result = "ERROR: el modelo no produjo ninguna escena utilizable"
                            _scriptPreview.value = ScriptPreview(false, idea, summary, emptyList(), emptyList(), listOf("El modelo no produjo ninguna escena utilizable."), audit.text(), null,
                                provider = provider.label)
                        } else {
                            val proj = File(dir, "projects").apply { mkdirs() }.let { File(it, "$id.json") }
                            storyState = StoryState(idea, st, audit, opt, r.seconds, r.seed, proj, summary, provider.id, wall, mem?.summary())
                            refreshStory(compile = true)
                        }
                        return@withProvider
                    }
                    val o = ScriptGenerator.medical(llm, idea, knowledge, com.viralstudio.ai.render.ProjectAssets(ctx).library, r.seconds, id, r.seed,
                        skills = com.viralstudio.ai.factory.ScriptEngines.library(ctx))
                    mem?.close()
                    o.audit.parser += "Memoria durante la IA: ${mem?.summary() ?: "en línea"}"
                    val proj = File(dir, "projects").apply { mkdirs() }.let { File(it, "$id.json") }
                    val title = o.project?.let { proj.writeText(ProjectJson.encodeToString(VideoProject.serializer(), it as VideoProject)); it.title }
                    val audit = o.audit.text()
                    File(dir, "audit").mkdirs(); File(dir, "audit/prueba-guion.txt").writeText(audit)
                    val c = o.audit.claims
                    _scriptPreview.value = ScriptPreview(title != null, title ?: idea, summaryOf(o.audit, mem, SystemClock.elapsedRealtime() - t0), scenesOf(o.script), o.warnings, o.errors,
                        audit, proj.takeIf { it.isFile }?.absolutePath, provider = provider.label, skill = o.audit.skill.toList(),
                        claims = c?.lines().orEmpty(), claimsSummary = c?.summary().orEmpty(), blocked = c?.blocked == true)
                }
            } catch (e: com.viralstudio.ai.generator.RemoteModelException) {
                _scriptPreview.value = ScriptPreview(false, "Error", "", emptyList(), emptyList(), listOf(e.message ?: "Error de Gemini"), "La prueba falló: ${e.message}", null,
                    failedModel = e.model ?: geminiScript.model)
            } catch (e: Throwable) {
                _scriptPreview.value = ScriptPreview(false, "Error", "", emptyList(), emptyList(), listOf(e.message ?: e.javaClass.simpleName), "La prueba falló: ${e.message ?: e}", null)
            } finally {
                if (awake.isHeld) awake.release()
                System.gc()
                _scriptBusy.value = null
            }
        }
    }

    /**
     * Producción creativa: el director creativo elige el formato, la IA (Qwen local o Gemini)
     * escribe guion actuado + storyboard, el compositor arma cada plano con operaciones
     * validadas y el crítico creativo la evalúa. Sólo queda lista para renderizar si se aprueba.
     */
    fun produceCreative() {
        val r = _request.value
        val pasted = com.viralstudio.ai.narrative.comp.CreativeDirector.isScript(_ideasText.value.trim())
        // un guion pegado no necesita IA (ni modelo instalado ni Gemini)
        if (!pasted) scriptProviderProblem(r.scriptProvider)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || _modelBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        val text = _ideasText.value.trim()
        val idea = (if (com.viralstudio.ai.narrative.comp.CreativeDirector.isScript(text)) text.lines().joinToString(" ") { it.trim() }.trim()
            else text.lines().map { it.trim() }.firstOrNull { it.isNotBlank() }) ?: run { _message.value = "Escribe una idea o pega un guion para la producción."; return }
        viewModelScope.launch(Dispatchers.Default) {
            _scriptBusy.value = if (pasted) "Armando el storyboard de tu guion…" else if (r.scriptProvider == com.viralstudio.ai.generator.ScriptProvider.GEMINI) "Conectando con Gemini…" else "Cargando la IA local…"
            val awake = awake("produccion")
            try {
                val work: suspend (com.viralstudio.ai.generator.ScriptProvider?, MemoryPeak?) -> Unit = { provider, mem ->
                    val brief = com.viralstudio.ai.narrative.comp.CreativeDirector.direct(idea)
                    if (provider != null) _scriptBusy.value = "Director creativo: ${brief.skill.label}. Escribiendo (${provider.label})…"
                    val t0 = SystemClock.elapsedRealtime()
                    // Gemini escribe el storyboard completo; la IA local (1,5 B) sólo el guion, y el
                    // storyboard lo arma el código. Un guion pegado por el usuario no usa la IA.
                    val gemini = provider?.id == com.viralstudio.ai.generator.ScriptProvider.GEMINI
                    val o = if (gemini && !pasted)
                        com.viralstudio.ai.generator.ProductionGenerator.generate(provider!!.model, idea, r.seconds.coerceAtLeast(25), r.seed)
                    else com.viralstudio.ai.generator.ProductionGenerator.fromScript(provider?.model, idea, r.seconds.coerceAtLeast(25), r.seed)
                    mem?.close()
                    val wall = SystemClock.elapsedRealtime() - t0
                    val id = "produccion-" + SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
                    val prod = o.production
                    val plan = prod?.let { com.viralstudio.ai.narrative.comp.ProductionPlan(it) }
                    val story = plan?.let { com.viralstudio.ai.narrative.comp.StoryboardDoc.markdown(it) }.orEmpty()
                    val report = o.report() + "\n" + story
                    File(dir, "audit").mkdirs(); File(dir, "audit/prueba-guion.txt").writeText(report)
                    val path = if (o.approved && plan != null) File(File(dir, "projects").apply { mkdirs() }, "$id.json").apply {
                        writeText(NarrativeCatalog.encode(plan.toProject(id, r.voice)))
                    }.absolutePath else null
                    val issues = o.review?.issues.orEmpty()
                    _scriptPreview.value = ScriptPreview(o.approved, prod?.concept?.title ?: idea,
                        "${brief.skill.label} · ${o.review?.score ?: 0}/100 · %.0f s".format(wall / 1000.0) + " · memoria: " + (mem?.summary() ?: "en línea"),
                        prod?.shots?.mapIndexed { i, s -> "${s.id} · ${com.viralstudio.ai.narrative.comp.CameraType.of(s.comp.camera.first().type)?.label ?: s.camera} · ${com.viralstudio.ai.narrative.comp.Stages.label(s.comp.stage)}\n${plan?.narration(i).orEmpty()}\n→ ${s.action}" }.orEmpty(),
                        issues.filter { it.level == com.viralstudio.ai.narrative.comp.CreativeCritic.Level.AVISO }.map { (it.shot?.let { s -> "$s: " } ?: "") + it.text },
                        issues.filter { it.level == com.viralstudio.ai.narrative.comp.CreativeCritic.Level.BLOQUEA }.map { (it.shot?.let { s -> "$s: " } ?: "") + it.text } +
                            (if (prod == null) listOf("La IA no devolvió un storyboard utilizable.") else emptyList()),
                        report, path, provider = provider?.label ?: "guion propio (sin IA)", skill = listOf(brief.skill.label) + brief.reasons,
                        plan = listOfNotNull(prod?.concept?.logline, prod?.concept?.narrator, prod?.concept?.humor).filter { it.isNotBlank() })
                }
                if (pasted) work(null, null) else withProvider(r.scriptProvider) { provider, mem -> work(provider, mem) }
            } catch (e: Throwable) {
                _scriptPreview.value = ScriptPreview(false, "Error", "", emptyList(), emptyList(), listOf(e.message ?: e.javaClass.simpleName), "La producción falló: ${e.message ?: e}", null)
            } finally {
                if (awake.isHeld) awake.release()
                System.gc()
                _scriptBusy.value = null
            }
        }
    }

    /**
     * Escribe la MISMA idea con el otro guionista (Qwen ↔ Gemini) y muestra la comparación con
     * métricas medidas y los dos guiones. No elige ganador.
     */
    fun compareProviders() {
        val s = storyState ?: return
        val other = if (s.providerId == com.viralstudio.ai.generator.ScriptProvider.GEMINI) com.viralstudio.ai.generator.ScriptProvider.QWEN else com.viralstudio.ai.generator.ScriptProvider.GEMINI
        scriptProviderProblem(other)?.let { _message.value = "Para comparar: $it"; return }
        if (_scriptBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        viewModelScope.launch(Dispatchers.Default) {
            val awake = awake("comparar")
            try {
                _scriptBusy.value = "Escribiendo la misma idea con el otro guionista…"
                withProvider(other) { provider, mem ->
                    val audit = com.viralstudio.ai.generator.ScriptAudit("narrativo 2D/2.5D", s.idea)
                    audit.provider = provider.label
                    val t0 = SystemClock.elapsedRealtime()
                    val st = provider.story(audit, s.idea, _request.value.genre, s.seconds, emptyList(), s.seed, emptyList(), emptyList(), emptyList())
                    mem?.close()
                    val wall = SystemClock.elapsedRealtime() - t0
                    val a = com.viralstudio.ai.generator.ProviderComparison.Side(s.audit.provider, s.story, s.audit, s.wallMs, s.memory)
                    val b = com.viralstudio.ai.generator.ProviderComparison.Side(provider.label, st, audit, wall, mem?.summary())
                    val text = com.viralstudio.ai.generator.ProviderComparison.text(s.idea, a, b) + "\n\n" + audit.text()
                    File(dir, "audit").mkdirs(); File(dir, "audit/comparacion-guionistas.txt").writeText(text)
                    _scriptPreview.value = _scriptPreview.value?.copy(providerComparison = text)
                }
            } catch (e: Throwable) {
                _message.value = "No se pudo comparar: ${e.message ?: e}"
            } finally {
                if (awake.isHeld) awake.release()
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
                out.isNotEmpty() && l.startsWith("NARRA:") -> out.last().append("\nNarración: ").append(l.removePrefix("NARRA:").trim())
            }
        }
        return out.mapIndexed { i, b -> "Escena ${i + 1}: $b" }
    }

    /**
     * Recompila el guion narrativo de la prueba SIN llamar a la IA (tras editar o regenerar una
     * escena) y rehace la vista: texto, intención, plan visual y control de calidad.
     */
    private fun refreshStory(compile: Boolean, compare: Compare? = null, voiceReport: String? = null) {
        val s = storyState ?: return
        val st = s.story
        val r = if (compile) com.viralstudio.ai.generator.StagedScript.compileStory(null, s.audit, s.idea, st, s.seconds, s.opt, s.seed, s.audit.directions) else null
        r?.project?.let { s.path.writeText(NarrativeCatalog.encode(it)) }
        val script = s.audit.parser.lastOrNull { it.startsWith("Guion compacto") }?.substringAfter('\n').orEmpty()
        val qc = com.viralstudio.ai.narrative.story.ScriptQuality.check(st.lines, st.plan, s.seconds, st.cues)
        val details = st.lines.mapIndexed { i, l ->
            SceneView(i, st.plan.roles.getOrNull(i), l, st.cues.getOrNull(i), s.audit.visual.getOrNull(i)?.substringAfter("]: ").orEmpty(), qc.forLine(i).map { it.message })
        }
        val engine = _request.value.voice.engine
        val prov = runCatching { voiceRegistry.get(engine) }.getOrNull()
        val voiceInfo = prov?.let { p -> "${p.title}: aplica ${p.capabilities.realControls().joinToString()}" +
            p.capabilities.missingControls().takeIf { it.isNotEmpty() }?.let { "; no admite ${it.joinToString()} (no se simula)" }.orEmpty() } ?: ""
        File(dir, "audit").mkdirs(); File(dir, "audit/prueba-guion.txt").writeText(s.audit.text())
        val prev = _scriptPreview.value
        val ok = s.path.isFile && (r?.ok ?: true)
        _scriptPreview.value = ScriptPreview(ok, (r?.project?.title ?: prev?.title ?: s.idea), s.summary, scenesOf(script), r?.warnings ?: prev?.warnings.orEmpty(),
            r?.errors ?: prev?.errors.orEmpty(), s.audit.text(), s.path.takeIf { it.isFile }?.absolutePath, prev?.importedSeconds,
            details, s.audit.plan.toList(), qc.issues.filter { it.line < 0 }.map { it.message }, voiceInfo, compare ?: prev?.compare, voiceReport ?: prev?.voiceReport,
            provider = s.audit.provider, skill = s.audit.skill.toList(), claims = st.claims?.lines().orEmpty(), claimsSummary = st.claims?.summary().orEmpty(),
            blocked = st.claims?.blocked == true, humor = st.humor?.lines().orEmpty(), providerComparison = prev?.providerComparison)
    }

    /** Vuelve a clasificar y verificar SÓLO la línea cambiada (las demás conservan su revisión). */
    private fun recheckClaim(st: com.viralstudio.ai.generator.StagedScript.Story, lines: List<String>, index: Int): com.viralstudio.ai.narrative.story.ClaimReport? {
        val old = st.claims ?: return null
        if (lines[index] == st.lines[index]) return old
        val lib = com.viralstudio.ai.factory.ScriptEngines.library(ctx)
        val fresh = com.viralstudio.ai.narrative.story.ClaimGuard.check(listOf(lines[index]), st.plan.genre, lib.facts).claims[0].copy(line = index)
        return com.viralstudio.ai.narrative.story.ClaimReport(old.claims.map { if (it.line == index) fresh else it })
    }

    /** Edita a mano el texto y/o la interpretación de una escena (sin IA). */
    fun editScene(index: Int, narration: String, cue: com.viralstudio.ai.narrative.VoiceCueSpec?) {
        val s = storyState ?: return
        val text = narration.trim().replace(Regex("\\s+"), " ")
        if (text.isBlank()) { _message.value = "La escena no puede quedar vacía."; return }
        val lines = s.story.lines.toMutableList().also { it[index] = text }
        val cues = if (cue != null && text == s.story.lines[index]) s.story.cues.toMutableList().also { it[index] = cue }
            else com.viralstudio.ai.narrative.story.VoiceDirector.cues(lines, s.story.plan.roles, s.story.plan.genre, s.story.plan.hook).let { fresh ->
                s.story.cues.toMutableList().also { it[index] = cue?.copy(emphasis = fresh[index].emphasis) ?: fresh[index] } }
        if (text != s.story.lines[index]) s.audit.directions = s.audit.directions - (index + 1) // la dirección visual se deduce del texto nuevo
        s.story = s.story.copy(lines = lines, cues = cues, claims = recheckClaim(s.story, lines, index))
        s.audit.quality += "Escena ${index + 1} editada a mano."
        viewModelScope.launch(Dispatchers.Default) { refreshStory(compile = true) }
    }

    /** Pide a la IA local una versión nueva SÓLO de esta escena, con el resto del guion como contexto. */
    fun regenerateScene(index: Int) {
        val s = storyState ?: return
        scriptProviderProblem(s.providerId)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        viewModelScope.launch(Dispatchers.Default) {
            _scriptBusy.value = "Reescribiendo la escena ${index + 1}…"
            val awake = awake("escena")
            try {
                withProvider(s.providerId) { provider, _ ->
                    val llm = provider.model
                    val st = s.story
                    val report = com.viralstudio.ai.narrative.story.QcReport(listOf(com.viralstudio.ai.narrative.story.QcIssue(index, "regenerar",
                        "escríbela de nuevo con otro hecho concreto que siga la historia; no repitas ninguna otra línea")))
                    val (sys, user) = com.viralstudio.ai.narrative.story.ScriptQuality.repairPrompt(st.lines, report, st.plan, s.idea)
                    val text = llm.generate(sys, user, null, s.seed + 1000 + index * 13 + (SystemClock.elapsedRealtime() % 97).toInt(), 120, 0.8)
                    val (out, notes) = com.viralstudio.ai.narrative.story.ScriptQuality.applyRepair(st.lines, report, text, st.plan, s.seconds, force = true)
                    s.audit.quality += "Regenerar escena ${index + 1}:"; s.audit.quality += notes
                    if (out[index] == st.lines[index]) _message.value = "La IA no devolvió una versión válida de la escena ${index + 1}; se conserva."
                    else {
                        s.audit.directions = s.audit.directions - (index + 1)
                        val cues = com.viralstudio.ai.narrative.story.VoiceDirector.cues(out, st.plan.roles, st.plan.genre, st.plan.hook)
                        s.story = st.copy(lines = out, cues = st.cues.toMutableList().also { it[index] = cues[index] }, claims = recheckClaim(st, out, index))
                        refreshStory(compile = true)
                    }
                }
            } catch (e: Throwable) {
                _message.value = "No se pudo regenerar la escena: ${e.message ?: e}"
            } finally {
                if (awake.isHeld) awake.release()
                _scriptBusy.value = null
            }
        }
    }

    private var player: android.media.MediaPlayer? = null

    private fun play(files: List<File>) {
        player?.release(); player = null
        val queue = ArrayDeque(files)
        fun next() {
            val f = queue.removeFirstOrNull() ?: return
            player = android.media.MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener { it.release(); if (player === it) player = null; next() }
                prepare(); start()
            }
        }
        next()
    }

    fun stopPlayback() { player?.release(); player = null }

    /** Sintetiza [narrations] con el motor elegido y devuelve un WAV sólo de voz, con las pausas reales. */
    private suspend fun voiceOnly(narrations: List<String>, cues: List<com.viralstudio.ai.narrative.VoiceCueSpec?>, genre: String, projectId: String, out: File,
                                  voice: com.viralstudio.ai.narrative.VoiceSpec = _request.value.voice): String {
        val res = com.viralstudio.ai.voice.Narrator(ctx).narrate(narrations, "narrativo", genre, voice, projectId,
            File(ctx.cacheDir, "tts-preview").apply { mkdirs() }, { _scriptBusy.value = it }, cues)
        val timings = com.viralstudio.ai.audio.NarrativeAudio.timings(narrations, narrations.map { null }, 30, res.spoken)
        val starts = timings.runningFold(0f) { a, t -> a + t.duration }
        val pcm = com.viralstudio.ai.audio.NarrativeAudio.mixScenes(starts.dropLast(1), starts.last(), res.spoken, null, 1, emptyList())
        com.viralstudio.ai.audio.Pcm.writeWav(pcm, out)
        return res.report.text()
    }

    /** «Escuchar narración»: toda la voz del guion con sus intenciones y pausas, sin renderizar. */
    fun listenNarration() {
        val s = storyState ?: return
        engineProblem(_request.value.voice.engine)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val f = File(ctx.cacheDir, "prueba-voz.wav")
                val report = voiceOnly(s.story.lines, s.story.cues, s.story.plan.genre, s.opt.id, f)
                s.audit.quality += "Narración escuchada sin renderizar."
                refreshStory(compile = false, voiceReport = report)
                withContext(Dispatchers.Main) { play(listOf(f)) }
            } catch (e: Throwable) {
                _message.value = "No se pudo narrar: ${e.message ?: e}"
            } finally { _scriptBusy.value = null }
        }
    }

    /** «Comparar interpretaciones»: la escena con su intención prevista (A) y con otra (B). */
    fun compareScene(index: Int, altIntent: String) {
        val s = storyState ?: return
        engineProblem(_request.value.voice.engine)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        val text = s.story.lines[index]
        val cueA = s.story.cues.getOrNull(index)
        val alt = com.viralstudio.ai.narrative.story.VoiceIntent.of(altIntent) ?: return
        val cueB = (cueA ?: com.viralstudio.ai.narrative.VoiceCueSpec(alt.id)).copy(intent = alt.id, pace = alt.pace)
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val a = File(ctx.cacheDir, "comparar-a.wav"); val b = File(ctx.cacheDir, "comparar-b.wav")
                voiceOnly(listOf(text), listOf(cueA), s.story.plan.genre, s.opt.id, a)
                val report = voiceOnly(listOf(text), listOf(cueB), s.story.plan.genre, s.opt.id, b)
                val cmp = Compare(index, a.absolutePath, "A: ${cueA?.intent ?: "estilo general"}", b.absolutePath, "B: ${alt.id}")
                refreshStory(compile = false, compare = cmp, voiceReport = report)
                withContext(Dispatchers.Main) { play(listOf(a, b)) }
            } catch (e: Throwable) {
                _message.value = "No se pudo comparar: ${e.message ?: e}"
            } finally { _scriptBusy.value = null }
        }
    }

    /**
     * Comparar voces: la MISMA escena con la voz actual (A) y con otra voz del mismo motor (B).
     * Las narraciones quedan en la caché: repetir la comparación no vuelve a llamar al servicio.
     */
    fun compareVoice(index: Int, otherVoice: String) {
        val s = storyState ?: return
        val r = _request.value
        engineProblem(r.voice.engine)?.let { _message.value = it; return }
        if (_scriptBusy.value != null || running()) { _message.value = "Espera a que termine la tarea en curso."; return }
        val text = s.story.lines[index]
        val cue = s.story.cues.getOrNull(index)
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val a = File(ctx.cacheDir, "voz-a.wav"); val b = File(ctx.cacheDir, "voz-b.wav")
                voiceOnly(listOf(text), listOf(cue), s.story.plan.genre, s.opt.id, a)
                val report = voiceOnly(listOf(text), listOf(cue), s.story.plan.genre, s.opt.id, b, r.voice.copy(name = otherVoice))
                val cmp = Compare(index, a.absolutePath, "A: ${r.voice.name ?: "voz elegida"}", b.absolutePath, "B: $otherVoice")
                refreshStory(compile = false, compare = cmp, voiceReport = report)
                withContext(Dispatchers.Main) { play(listOf(a, b)) }
            } catch (e: Throwable) {
                _message.value = "No se pudo comparar: ${e.message ?: e}"
            } finally { _scriptBusy.value = null }
        }
    }

    private val _engineVoices = MutableStateFlow<List<com.viralstudio.ai.voice.VoiceOption>>(emptyList())
    /** Voces del motor elegido (para comparar voces con el mismo guion). */
    val engineVoices: StateFlow<List<com.viralstudio.ai.voice.VoiceOption>> = _engineVoices.asStateFlow()
    fun loadEngineVoices() {
        viewModelScope.launch(Dispatchers.IO) {
            _engineVoices.value = runCatching { voiceRegistry.get(_request.value.voice.engine).voices() }.getOrDefault(emptyList())
        }
    }

    fun playFile(path: String) = play(listOf(File(path)))

    fun dismissPreview() { _scriptPreview.value = null; storyState = null; stopPlayback() }

    fun copyText(label: String, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        _message.value = "Copiado (${text.length} caracteres). Pégalo en el chat."
    }

    /** Renderiza el guion revisado en «Probar solo el guion» (no se vuelve a llamar a la IA). */
    fun renderPreview(confirmUnsupported: Boolean = false) {
        val p = _scriptPreview.value ?: return
        val path = p.projectPath ?: return
        if (running()) { _message.value = "Ya hay una generación en curso."; return }
        // Un aviso no basta: con datos sin respaldo hace falta tu aprobación explícita.
        if (p.blocked && !confirmUnsupported) { _message.value = "El guion tiene afirmaciones sin respaldo verificado. Corrígelas (editar o regenerar la escena) o apruébalo explícitamente bajo tu responsabilidad."; return }
        val r0 = _request.value
        val r = if (p.importedSeconds != null) r0.copy(voice = r0.voice.copy(engine = "importado")) else r0
        if (p.importedSeconds == null) engineProblem(r.voice.engine)?.let { _message.value = it; return }
        archiveBatch()
        val id = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val b = FactoryBatch.create(id, System.currentTimeMillis(), r.copy(autoIdeas = false, ideas = listOf(p.title), count = 1))
        b.ideasSource = "guion de «Probar solo el guion» (${p.provider})"
        b.items[0].apply {
            title = p.title; projectPath = path; status = BatchItem.SCRIPTED
            auditPath = File(dir, "audit/prueba-guion.txt").takeIf { it.isFile }?.absolutePath
            provider = p.provider
            if (p.blocked) notes = notes + "Aprobado manualmente con afirmaciones sin respaldo: ${p.claimsSummary}"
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

    override fun onCleared() { preview?.shutdown(); player?.release() }
}
