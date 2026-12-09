package com.viralstudio.ai.production

import com.viralstudio.ai.audio.NarrativeAudio
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.engine.project.AnimationSpec
import com.viralstudio.ai.engine.project.NodeSpec
import com.viralstudio.ai.engine.project.ProjectTimeline
import com.viralstudio.ai.engine.project.SceneSpec
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.narrative.CaptionTrack
import com.viralstudio.ai.narrative.SceneTiming

/**
 * Narración de un proyecto 3D (motor v2), sin dependencias de Android: la voz real de cada
 * escena fija su duración; la cámara, los textos y las animaciones no cíclicas se estiran en
 * la misma proporción para que el movimiento acompañe a la frase completa.
 */
object MedicalPlan {
    const val SUBTITLE_STYLE = "medico"
    /** Zona inferior central, por encima de la descripción y botones de TikTok. */
    const val SUBTITLE_Y = 0.70f

    class Plan(val project: VideoProject, val timings: List<SceneTiming>, val captions: CaptionTrack)

    fun plan(project0: VideoProject, spoken: List<SpokenScene?>, subtitleStyle: String = SUBTITLE_STYLE, subtitleY: Float = SUBTITLE_Y): Plan {
        // La narración manda: se ignora la duración objetivo fija.
        val project = project0.copy(targetDurationSeconds = null)
        val scenes = project.scenes
        // Margen para que la transición de la escena siguiente no pise el final de la frase.
        val extra = scenes.indices.map { i -> scenes.getOrNull(i + 1)?.transition?.let { if (it.type == "none") 0f else it.duration } ?: 0f }
        val timings = NarrativeAudio.timings(scenes.map { it.narration }, scenes.map { it.durationSeconds }, project.fps, spoken, extra)
        val retimed = project.copy(scenes = scenes.mapIndexed { i, s -> stretch(s, timings[i].duration) })
        val tl = ProjectTimeline(retimed)
        val track = CaptionTrack(tl.sceneStarts.toList(), timings.map { it.words }, subtitleStyle, subtitleY)
        return Plan(retimed, timings, track)
    }

    /** Escena con nueva duración; los tiempos internos se escalan si se alarga. */
    fun stretch(s: SceneSpec, newDuration: Float): SceneSpec {
        val k = newDuration / s.durationSeconds
        if (k <= 1.001f) return s.copy(durationSeconds = maxOf(newDuration, s.durationSeconds))
        return s.copy(
            durationSeconds = newDuration,
            camera = s.camera.copy(keyframes = s.camera.keyframes.map { it.copy(t = it.t * k) }),
            texts = s.texts.map { it.copy(from = it.from * k, to = it.to?.let { v -> v * k }) },
            nodes = s.nodes.map { scaleNode(it, k) },
            lights = s.lights.map { l -> l.copy(animations = l.animations.map { scaleAnim(it, k) }) },
        )
    }

    private fun scaleAnim(a: AnimationSpec, k: Float) = if (a.loop) a else a.copy(keyframes = a.keyframes.map { it.copy(t = it.t * k) })

    private fun scaleNode(n: NodeSpec, k: Float): NodeSpec = n.copy(
        from = n.from?.let { it * k }, to = n.to?.let { it * k },
        animations = n.animations.map { scaleAnim(it, k) },
        children = n.children.map { scaleNode(it, k) },
    )

    /** Audio: voz en el inicio de cada escena, cama "medico" y un "whoosh" en cada transición. */
    fun mix(plan: Plan, spoken: List<SpokenScene?>, music: Boolean): Pcm {
        val tl = ProjectTimeline(plan.project)
        val fx = ArrayList<Triple<Float, String, Float>>()
        plan.project.scenes.forEachIndexed { i, s ->
            val tr = s.transition
            if (i > 0 && tr != null && tr.type != "none") fx += Triple(tl.sceneStarts[i] - 0.15f, if (tr.type == "flash") "impacto" else "whoosh", 0.28f)
        }
        fx += Triple(0.05f, "campanita", 0.25f)
        return NarrativeAudio.mixScenes(tl.sceneStarts.toList(), tl.durationSeconds, spoken, if (music) "medico" else null, plan.project.seed.toInt(), fx)
    }
}
