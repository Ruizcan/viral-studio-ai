package com.viralstudio.ai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viralstudio.ai.data.ImportedFile
import com.viralstudio.ai.data.ProjectStore
import com.viralstudio.ai.data.StoredProject
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.ProjectLoader
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.ValidationError
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.export.ProjectSource
import com.viralstudio.ai.engine.project.LibraryItem
import com.viralstudio.ai.generator.AgentPrompt
import com.viralstudio.ai.generator.LibraryPreview
import com.viralstudio.ai.generator.GenerationRequest
import com.viralstudio.ai.generator.TemplateGenerator
import com.viralstudio.ai.render.ProjectAssets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de la pestaña de proyectos JSON v2. */
class ProjectsViewModel(app: Application) : AndroidViewModel(app) {
    val store = ProjectStore(app)
    val assets = ProjectAssets(app)

    private val _demos = MutableStateFlow<List<StoredProject>>(emptyList())
    val demos: StateFlow<List<StoredProject>> = _demos.asStateFlow()
    private val _mine = MutableStateFlow<List<StoredProject>>(emptyList())
    val mine: StateFlow<List<StoredProject>> = _mine.asStateFlow()

    /** Proyecto en edición (copia de trabajo). */
    private val _draft = MutableStateFlow<VideoProject?>(null)
    val draft: StateFlow<VideoProject?> = _draft.asStateFlow()
    private val _errors = MutableStateFlow<List<ValidationError>>(emptyList())
    val errors: StateFlow<List<ValidationError>> = _errors.asStateFlow()
    private val _source = MutableStateFlow<ProjectSource?>(null)
    val source: StateFlow<ProjectSource?> = _source.asStateFlow()
    private val _notes = MutableStateFlow<List<String>>(emptyList())
    val notes: StateFlow<List<String>> = _notes.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _quality = MutableStateFlow(QualityLevel.MEDIUM.id)
    val quality: StateFlow<String> = _quality.asStateFlow()
    private val _batch = MutableStateFlow(1)
    val batch: StateFlow<Int> = _batch.asStateFlow()
    private val _imports = MutableStateFlow<List<ImportedFile>>(emptyList())
    val imports: StateFlow<List<ImportedFile>> = _imports.asStateFlow()

    val exportState: StateFlow<ExportState> = ExportController.state

    private var rebuildJob: Job? = null

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _demos.value = runCatching { store.demos() }.getOrDefault(emptyList())
                _mine.value = runCatching { store.userProjects() }.getOrDefault(emptyList())
                _imports.value = runCatching { store.imports() }.getOrDefault(emptyList())
            }
        }
    }

    fun clearMessage() { _message.value = null }

    fun open(p: StoredProject) = importJson(p.json, announce = false)

    fun close() {
        _draft.value = null; _source.value = null; _errors.value = emptyList(); _notes.value = emptyList()
    }

    /** Analiza y valida un JSON (pegado, importado o de la lista). Los errores se muestran con su ruta. */
    fun importJson(json: String, announce: Boolean = true) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) { ProjectLoader.parse(json) }
            val p = parsed.project
            if (p == null) {
                _message.value = "No se pudo importar: " + parsed.errors.joinToString("\n") { it.toString() }
                return@launch
            }
            _notes.value = emptyList()
            setDraft(p, immediate = true)
            if (announce) _message.value = "Proyecto «${p.title}» importado"
        }
    }

    fun importJsonFile(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { store.readText(uri) } }
            text.onSuccess { importJson(it) }.onFailure { _message.value = "No se pudo leer el archivo: ${it.message}" }
        }
    }

    fun generateDraft(idea: String, style: String, seconds: Int) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) { TemplateGenerator.generate(GenerationRequest(idea, style, seconds), assets.library) }
            _notes.value = res.notes
            setDraft(res.project, immediate = true)
        }
    }

    suspend fun agentPrompt(idea: String, style: String, seconds: Int): String =
        withContext(Dispatchers.Default) { AgentPrompt.build(GenerationRequest(idea, style, seconds), assets.library) }

    fun setStyle(style: String) = _draft.value?.let { setDraft(it.copy(style = style)) }
    /** null = duración natural (suma de escenas). */
    fun setDuration(seconds: Int?) = _draft.value?.let { setDraft(it.copy(targetDurationSeconds = seconds?.toFloat())) }
    fun setTitle(title: String) = _draft.value?.let { setDraft(it.copy(title = title.take(120))) }
    fun setQuality(q: String) { _quality.value = q; _draft.value?.let { setDraft(it, immediate = true) } }
    fun setBatch(n: Int) { _batch.value = n.coerceIn(1, ExportService.MAX_BATCH) }

    fun editText(scene: Int, text: Int, value: String) {
        val p = _draft.value ?: return
        val scenes = p.scenes.toMutableList()
        val s = scenes[scene]
        val texts = s.texts.toMutableList()
        texts[text] = texts[text].copy(text = value.take(200))
        scenes[scene] = s.copy(texts = texts)
        setDraft(p.copy(scenes = scenes))
    }

    /** Revalida y reconstruye el evaluador (con retardo para no recalcular en cada tecla). */
    private fun setDraft(p: VideoProject, immediate: Boolean = false) {
        _draft.value = p
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            if (!immediate) delay(450)
            val q = QualityLevel.of(_quality.value)
            val result = withContext(Dispatchers.Default) {
                val v = ProjectLoader.validate(p, assets.library, assets.models)
                val src = if (v.errors.isEmpty()) runCatching { ProjectSource(ProjectEvaluator(p, assets.library, assets.models, q), assets) }.getOrNull() else null
                v.errors to src
            }
            _errors.value = result.first
            _source.value = result.second
        }
    }

    fun save() {
        val p = _draft.value ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(p) }
            _message.value = "Guardado en la app: ${p.id}.json"
            refresh()
        }
    }

    fun delete(p: StoredProject) {
        viewModelScope.launch { withContext(Dispatchers.IO) { store.delete(p.id) }; refresh() }
    }

    fun writeJson(uri: Uri) {
        val p = _draft.value ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt").use { out ->
                        requireNotNull(out).write(ProjectJson.encodeToString(VideoProject.serializer(), p).toByteArray())
                    }
                }
            }
            _message.value = r.fold({ "JSON exportado" }, { "No se pudo escribir: ${it.message}" })
        }
    }

    fun json(): String? = _draft.value?.let { ProjectJson.encodeToString(VideoProject.serializer(), it) }

    fun render() {
        val p = _draft.value ?: return
        if (_errors.value.isNotEmpty() || exportState.value is ExportState.Running) return
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) { store.saveForRender(p) }
            ExportService.startProject(getApplication(), f, _quality.value, _batch.value)
        }
    }

    fun cancelExport() = ExportController.requestCancel()
    fun acknowledgeExport() = ExportController.acknowledge()

    fun importAsset(uri: Uri) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { store.importFile(uri) } }
            _message.value = r.fold({ "Importado: ${it.name} (úsalo como \"${it.ref}\")" }, { "No se pudo importar: ${it.message}" })
            refresh()
        }
    }

    // ---- vista previa de recursos (biblioteca o modelos importados)
    private val _assetPreview = MutableStateFlow<ProjectSource?>(null)
    val assetPreview: StateFlow<ProjectSource?> = _assetPreview.asStateFlow()
    private val _assetInfo = MutableStateFlow<String?>(null)
    val assetInfo: StateFlow<String?> = _assetInfo.asStateFlow()

    fun previewItem(item: LibraryItem) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching { ProjectSource(ProjectEvaluator(LibraryPreview.item(item), assets.library, assets.models, QualityLevel.LOW), assets) }
            }
            _assetPreview.value = r.getOrNull()
            _assetInfo.value = r.fold({ "${item.name} · ${item.id}" }, { "No se pudo previsualizar: ${it.message}" })
        }
    }

    fun previewImport(f: ImportedFile) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching {
                    val model = assets.models.model(f.ref) ?: error("no es un glTF/GLB válido (o usa Draco/buffers externos)")
                    val clip = model.clipNames.firstOrNull()
                    val src = ProjectSource(ProjectEvaluator(LibraryPreview.model(f.ref, model.boundsRadius, clip), assets.library, assets.models, QualityLevel.LOW), assets)
                    src to "${f.name} · ${model.meshes.sumOf { it.size }} primitivas · ${model.skins.size} esqueletos · animaciones: ${model.clipNames.ifEmpty { listOf("ninguna") }.joinToString()}"
                }
            }
            _assetPreview.value = r.getOrNull()?.first
            _assetInfo.value = r.fold({ it.second }, { "No se pudo abrir ${f.name}: ${it.message}" })
        }
    }

    fun deleteImport(f: ImportedFile) {
        viewModelScope.launch { withContext(Dispatchers.IO) { store.deleteImport(f.name) }; refresh() }
    }
}
