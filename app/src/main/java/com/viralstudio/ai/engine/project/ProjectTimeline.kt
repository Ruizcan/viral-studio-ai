package com.viralstudio.ai.engine.project

import com.viralstudio.ai.core.timeline.VideoConfig
import kotlin.math.roundToInt

/**
 * Línea de tiempo de un proyecto (como `<Series>` + `<TransitionSeries>` de Remotion):
 * escenas consecutivas con duración propia; cada transición de entrada se superpone con el
 * final de la escena anterior. Con `targetDurationSeconds` el tiempo se escala uniformemente.
 */
class ProjectTimeline(val project: VideoProject) {
    /** Inicio de cada escena en tiempo natural (s). */
    val sceneStarts: FloatArray
    val naturalDuration: Float
    /** Factor de estiramiento: tiempo real = tiempo natural × stretch. */
    val stretch: Float
    val durationInFrames: Int
    val fps: Int = project.fps

    init {
        val n = project.scenes.size
        sceneStarts = FloatArray(n)
        var t = 0f
        for (i in 0 until n) {
            if (i > 0) t -= overlap(i)
            sceneStarts[i] = t
            t += project.scenes[i].durationSeconds
        }
        naturalDuration = t
        stretch = project.targetDurationSeconds?.let { it / naturalDuration } ?: 1f
        durationInFrames = maxOf(1, (naturalDuration * stretch * fps).roundToInt())
    }

    val config: VideoConfig get() = VideoConfig(project.width, project.height, fps, durationInFrames)
    val durationSeconds: Float get() = durationInFrames.toFloat() / fps

    /** Superposición entre la escena i-1 y la i (s, tiempo natural). */
    fun overlap(i: Int): Float {
        val tr = project.scenes[i].transition ?: return 0f
        return if (i == 0 || tr.type == "none") 0f else tr.duration
    }

    /** Duración real (escalada) de cada escena, en segundos. */
    fun sceneDurationReal(i: Int): Float = project.scenes[i].durationSeconds * stretch

    /** Frame en que empieza la escena i. */
    fun sceneStartFrame(i: Int): Int = (sceneStarts[i] * stretch * fps).roundToInt()

    data class Point(
        val scene: Int,
        val sceneTime: Float,
        val incoming: Int = -1,
        val incomingTime: Float = 0f,
        val progress: Float = 0f,
    )

    /** Qué escena(s) se ven en [frame] y su tiempo local (natural). */
    fun at(frame: Int): Point {
        val t = (frame.coerceIn(0, durationInFrames - 1).toFloat() / fps) / stretch
        val scenes = project.scenes
        var i = scenes.size - 1
        while (i > 0 && t < sceneStarts[i]) i--
        // Primera escena con fundido de entrada desde negro
        if (i == 0) return Point(0, t)
        val ov = overlap(i)
        val into = t - sceneStarts[i]
        return if (ov > 0f && into < ov) {
            Point(i - 1, t - sceneStarts[i - 1], i, into, into / ov)
        } else {
            Point(i, into)
        }
    }
}
