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
    /** Silencio natural después de la frase (s), decidido por el director de narración. */
    val pauseAfter: Float = 0f,
    /** Silencio REAL antes de la frase (s): pausa dramática o cómica (se añade al inicio de la escena). */
    val pauseBefore: Float = 0f,
)

/**
 * Convierte la voz real de cada escena en tiempos de escena (la narración marca la duración),
 * tiempos por palabra para los subtítulos, envolvente para la boca y la mezcla final.
 */
object NarrativeAudio {
    const val LEAD = 0.25f
    const val TAIL = 0.45f

    fun timings(project: NarrativeProject, spoken: List<SpokenScene?>): List<SceneTiming> =
        if (project.production != null) timings(project.scenes.map { it.narration }, project.scenes.map { it.duration }, project.fps, spoken, lead = ProductionAudio.LEAD, tail = ProductionAudio.TAIL)
        else timings(project.scenes.map { it.narration }, project.scenes.map { it.duration }, project.fps, spoken)

    /**
     * Tiempos de escena a partir de la voz real: duración = max(mínima, LEAD + voz + TAIL +
     * [extra] de la escena). Palabras exactas si el motor informó el inicio de cada una;
     * si no, repartidas por sílabas dentro de la duración real de la frase.
     */
    fun timings(narrations: List<String>, minDurations: List<Float?>, fps: Int, spoken: List<SpokenScene?>, extra: List<Float> = emptyList(),
                lead: Float = LEAD, tail: Float = TAIL): List<SceneTiming> =
        narrations.mapIndexed { i, text ->
            val sp = spoken.getOrNull(i)
            val min = minDurations.getOrNull(i)
            if (sp == null || text.isBlank()) {
                val est = Narration.estimate(text)
                est.copy(duration = maxOf(min ?: 0f, if (text.isBlank()) (min ?: 2f) else est.duration + extra.getOrElse(i) { 0f }))
            } else {
                val speech = sp.pcm.seconds
                val lead = lead + sp.pauseBefore
                val dur = maxOf(min ?: 0f, lead + speech + tail + sp.pauseAfter + extra.getOrElse(i) { 0f })
                val ws = Narration.words(text)
                val exact = sp.wordStarts != null && sp.wordStarts.size == ws.size
                val words = if (exact) {
                    val st = sp.wordStarts!!
                    ws.mapIndexed { k, (w, key) ->
                        val a = lead + st[k]
                        val b = if (k + 1 < st.size) lead + st[k + 1] - 0.02f else lead + speech
                        WordTiming(w, a, maxOf(a + 0.05f, b), key)
                    }
                } else Narration.distribute(text, lead, speech)
                val frames = (dur * fps).toInt() + 1
                SceneTiming(dur, words, measured = true, wordTimesExact = exact, envelope = sp.pcm.envelope(fps, lead, frames), speechStart = lead)
            }
        }

    fun bedFor(project: NarrativeProject): String = when (project.genre) {
        "terror" -> "terror"
        "humor" -> "humor"
        "historia" -> if (project.scenes.firstOrNull()?.mood in setOf("misterio", "terror")) "misterio" else "calido"
        else -> "curiosidad"
    }

    /** Mezcla voz + música + efectos sincronizados con la línea de tiempo. */
    /** Mezcla genérica: voz de cada escena en su inicio + cama musical + efectos (tiempo, nombre, ganancia). */
    fun mixScenes(starts: List<Float>, totalSeconds: Float, spoken: List<SpokenScene?>, bed: String?, seed: Int, fx: List<Triple<Float, String, Float>>): Pcm {
        val m = Mixer(totalSeconds + 0.1f)
        spoken.forEachIndexed { i, sp -> if (sp != null) m.addVoice(sp.pcm, starts[i] + LEAD + sp.pauseBefore) }
        if (bed != null && bed != "ninguno") m.setMusic(Soundtrack.bed(bed, totalSeconds, seed), 0.3f)
        fx.forEachIndexed { k, (t, name, gain) -> m.addFx(Soundtrack.sfx(name, k), maxOf(0f, t), gain) }
        return m.mix()
    }

    fun mix(project: NarrativeProject, timeline: NarrativeTimeline, spoken: List<SpokenScene?>, music: Boolean = true, sfx: Boolean = true): Pcm {
        if (project.production != null) return ProductionAudio.mix(timeline, spoken, music, sfx)
        val m = Mixer(timeline.totalSeconds + 0.1f)
        spoken.forEachIndexed { i, sp -> if (sp != null) m.addVoice(sp.pcm, timeline.starts[i] + LEAD + sp.pauseBefore) }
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
