package com.viralstudio.ai.factory

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Las 10 etapas del proceso, tal como se muestran al usuario. */
object FactoryStages {
    val ALL = listOf(
        "Interpretación de la idea", "Generación del guion", "División en escenas", "Selección de recursos visuales",
        "Dirección y animación", "Generación de narración", "Sincronización de subtítulos", "Renderizado",
        "Integración del audio", "Exportación MP4",
    )
}

/** Instantánea del progreso de la fábrica (la publica el servicio, la muestra la UI). */
data class FactoryProgress(
    val batchId: String,
    val running: Boolean,
    val videoIndex: Int,
    val videoCount: Int,
    /** 1..10 (ver [FactoryStages]) o 0 si no aplica. */
    val stage: Int,
    val detail: String,
    val overall: Float,
    val elapsedMs: Long,
    /** null = todavía no se puede estimar con datos reales. */
    val etaMs: Long?,
    val modelStatus: String,
    val memory: String,
    val thermal: String,
    val renderFps: Float,
    val frame: Int,
    val totalFrames: Int,
    val completed: Int,
    val failed: Int,
    val errors: List<String>,
    val finishedMessage: String? = null,
) {
    val stageName: String get() = FactoryStages.ALL.getOrNull(stage - 1) ?: detail
}

object FactoryController {
    private val _state = MutableStateFlow<FactoryProgress?>(null)
    val state: StateFlow<FactoryProgress?> = _state.asStateFlow()
    internal fun update(p: FactoryProgress) { _state.value = p }
    fun clear() { if (_state.value?.running != true) _state.value = null }

    /**
     * Estimación del tiempo restante a partir de lo medido en este lote: duración media de los
     * videos terminados, o (en el primero) los frames que faltan a la velocidad actual.
     */
    fun eta(completedMs: List<Long>, remainingVideos: Int, framesLeft: Int, fps: Float, scriptsLeft: Int, msPerScript: Long?): Long? {
        val scriptPart = if (scriptsLeft > 0) msPerScript?.let { it * scriptsLeft } ?: return null else 0L
        if (completedMs.isNotEmpty()) {
            val avg = completedMs.average().toLong()
            val current = if (fps > 0f && framesLeft > 0) (framesLeft / fps * 1000).toLong() else avg / 2
            return scriptPart + current + avg * (remainingVideos - 1).coerceAtLeast(0)
        }
        if (fps > 0f && framesLeft > 0 && remainingVideos <= 1) return scriptPart + (framesLeft / fps * 1000).toLong()
        return null
    }
}
