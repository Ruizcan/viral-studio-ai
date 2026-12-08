package com.viralstudio.ai.export

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Resultado de un video exportado y guardado en la galería. */
data class ExportedVideo(val uri: Uri, val displayName: String, val stats: ExportStats)

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(
        val videoIndex: Int,
        val videoCount: Int,
        val frame: Int,
        val totalFrames: Int,
        val renderFps: Float,
    ) : ExportState {
        val progress: Float get() = if (totalFrames == 0) 0f else frame.toFloat() / totalFrames
    }
    data class Finished(val videos: List<ExportedVideo>) : ExportState
    data class Failed(val message: String, val completed: List<ExportedVideo>) : ExportState
    data class Cancelled(val completed: List<ExportedVideo>) : ExportState
}

/** Estado observable de la exportación, compartido entre el servicio y la interfaz. */
object ExportController {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    @Volatile
    var cancelRequested: Boolean = false
        private set

    internal fun update(s: ExportState) { _state.value = s }
    fun requestCancel() { cancelRequested = true }
    internal fun resetCancel() { cancelRequested = false }
    fun acknowledge() { if (_state.value !is ExportState.Running) _state.value = ExportState.Idle }
}
