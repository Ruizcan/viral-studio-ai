package com.viralstudio.ai.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.viralstudio.ai.data.LibraryVideo
import com.viralstudio.ai.data.VideoLibrary
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.export.ExportState
import com.viralstudio.ai.export.VideoExporter
import com.viralstudio.ai.skills.EarthCinematicSkill
import com.viralstudio.ai.skills.SceneSkill
import com.viralstudio.ai.skills.SkillParams
import com.viralstudio.ai.skills.SkillRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class EncoderInfo(val ok: Boolean, val text: String)

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    val skills: List<SceneSkill> = SkillRegistry.all

    private val _skill = MutableStateFlow<SceneSkill>(EarthCinematicSkill)
    val skill: StateFlow<SceneSkill> = _skill.asStateFlow()

    private val _params = MutableStateFlow(SkillParams())
    val params: StateFlow<SkillParams> = _params.asStateFlow()

    private val _scene = MutableStateFlow(EarthCinematicSkill.build(SkillParams()))
    val scene: StateFlow<Scene3D> = _scene.asStateFlow()

    private val _sceneError = MutableStateFlow<String?>(null)
    val sceneError: StateFlow<String?> = _sceneError.asStateFlow()

    private val _batch = MutableStateFlow(1)
    val batch: StateFlow<Int> = _batch.asStateFlow()

    private val _encoder = MutableStateFlow<EncoderInfo?>(null)
    val encoder: StateFlow<EncoderInfo?> = _encoder.asStateFlow()

    private val _library = MutableStateFlow<List<LibraryVideo>>(emptyList())
    val library: StateFlow<List<LibraryVideo>> = _library.asStateFlow()

    val exportState: StateFlow<ExportState> = ExportController.state

    init {
        viewModelScope.launch(Dispatchers.Default) {
            _encoder.value = try {
                val choice = VideoExporter.findEncoder(1080, 1920, 30)
                val hw = if (choice.isHardware) "hardware" else "software"
                val mode = if (choice.rotated) {
                    "codificado 1920×1080 con rotación 90° (se ve vertical)"
                } else {
                    "vertical nativo"
                }
                EncoderInfo(true, "H.264 1080×1920 @30 FPS disponible · ${choice.info.name} ($hw, $mode)")
            } catch (e: Exception) {
                EncoderInfo(false, e.message ?: "Sin codificador compatible")
            }
        }
        refreshLibrary()
    }

    fun selectSkill(s: SceneSkill) {
        _skill.value = s
        rebuild()
    }

    fun updateParams(transform: (SkillParams) -> SkillParams) {
        _params.value = transform(_params.value)
        rebuild()
    }

    fun randomizeSeed() = updateParams { it.copy(seed = Random.nextLong(1, 1_000_000)) }

    fun setBatch(n: Int) { _batch.value = n.coerceIn(1, ExportService.MAX_BATCH) }

    private fun rebuild() {
        val p = _params.value
        val errs = p.validate()
        if (errs.isNotEmpty()) {
            _sceneError.value = errs.joinToString("\n")
            return
        }
        try {
            _scene.value = _skill.value.build(p)
            _sceneError.value = null
        } catch (e: Exception) {
            _sceneError.value = e.message
        }
    }

    fun startExport() {
        if (_sceneError.value != null) return
        if (exportState.value is ExportState.Running) return
        ExportService.start(getApplication(), _skill.value.id, _params.value, _batch.value)
    }

    fun cancelExport() = ExportController.requestCancel()
    fun acknowledgeExport() {
        ExportController.acknowledge()
        refreshLibrary()
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _library.value = withContext(Dispatchers.IO) {
                runCatching { VideoLibrary.list(getApplication()) }.getOrDefault(emptyList())
            }
        }
    }
}
