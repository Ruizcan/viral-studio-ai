package com.viralstudio.ai.audio

import com.viralstudio.ai.narrative.Narration
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.SceneTiming
import com.viralstudio.ai.narrative.WordTiming

/** Voz sintetizada de una escena: audio y, si el motor lo informa, inicio de cada palabra. */
class SpokenScene(
    val pcm: Pcm,
    /** Tiempo (s, relativo al inicio del audio) en que empieza cada palabra, o null. */
    val wordStarts: List<Float>?,
)

/**
 * Convierte la voz real de cada escena en tiempos de escena (la narración marca la duración),
 * tiempos por palabra para los subtítulos, envolvente para la boca y la mezcla final.
 */
object NarrativeAudio {
    const val LEAD = 0.25f
    const val TAIL = 0.45f

    fun timings(project: NarrativeProject, spoken: List<SpokenScene?>): List<SceneTiming> =
        project.scenes.mapIndexed { i, s ->
            val sp = spoken.getOrNull(i)
            if (sp == null || s.narration.isBlank()) {
                SceneTiming(s.duration ?: 2f, emptyList(), measured = false)
            } else {
                val speech = sp.pcm.seconds
                val dur = maxOf(s.duration ?: 0f, LEAD + speech + TAIL)
                val ws = Narration.words(s.narration)
                val exact = sp.wordStarts != null && sp.wordStarts.size == ws.size
                val words = if (exact) {
                    val st = sp.wordStarts!!
                    ws.mapIndexed { k, (w, key) ->
                        val a = LEAD + st[k]
                        val b = if (k + 1 < st.size) LEAD + st[k + 1] - 0.02f else LEAD + speech
                        WordTiming(w, a, maxOf(a + 0.05f, b), key)
                    }
                } else Narration.distribute(s.narration, LEAD, speech)
                val frames = (dur * project.fps).toInt() + 1
                SceneTiming(dur, words, measured = true, wordTimesExact = exact, envelope = sp.pcm.envelope(project.fps, LEAD, frames), speechStart = LEAD)
            }
        }

    fun bedFor(project: NarrativeProject): String = when (project.genre) {
        "terror" -> "terror"
        "humor" -> "humor"
        "historia" -> if (project.scenes.firstOrNull()?.mood in setOf("misterio", "terror")) "misterio" else "calido"
        else -> "curiosidad"
    }

    /** Mezcla voz + música + efectos sincronizados con la línea de tiempo. */
    fun mix(project: NarrativeProject, timeline: NarrativeTimeline, spoken: List<SpokenScene?>, music: Boolean = true, sfx: Boolean = true): Pcm {
        val m = Mixer(timeline.totalSeconds + 0.1f)
        spoken.forEachIndexed { i, sp -> if (sp != null) m.addVoice(sp.pcm, timeline.starts[i] + LEAD) }
        if (music) m.setMusic(Soundtrack.bed(bedFor(project), timeline.totalSeconds, project.seed), 0.32f)
        if (sfx) {
            project.scenes.forEachIndexed { i, s ->
                val t0 = timeline.starts[i]
                when (s.transition) {
                    "barrido", "zoom" -> m.addFx(Soundtrack.sfx("whoosh", i), maxOf(0f, t0 - 0.25f), 0.35f)
                    "destello" -> m.addFx(Soundtrack.sfx("impacto", i), t0, 0.4f)
                }
                if (i == 0) m.addFx(Soundtrack.sfx("impacto", 0), 0.05f, 0.45f)
                s.caption?.let { c -> if (c.style == "etiqueta" || c.style == "contador") m.addFx(Soundtrack.sfx("pop", i), t0 + 0.12f, 0.3f) }
                s.props.filter { it.anim == "aparecer" }.forEach { p -> m.addFx(Soundtrack.sfx("pop", i + 31), t0 + p.appear * timeline.durations[i], 0.22f) }
                if (project.genre == "terror" && s.mood == "terror" && s.fx.contains("ojos")) m.addFx(Soundtrack.sfx("latido", i), t0 + 0.4f, 0.45f)
            }
        }
        return m.mix()
    }
}
