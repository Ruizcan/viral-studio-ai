package com.viralstudio.ai.audio

import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.comp.ProductionPlan
import com.viralstudio.ai.narrative.comp.ShotTimes

/**
 * Mezcla de una producción por planos: voz de cada línea en su sitio, música con silencio REAL
 * antes del remate, ambiente de cada lugar (con fundido entre planos) y efectos anclados a la
 * palabra que los motiva. Pura (sin Android).
 */
object ProductionAudio {
    /** Margen antes y después de cada línea de voz (las pausas las decide la actuación). */
    const val LEAD = 0.06f
    const val TAIL = 0.04f
    /** Una pausa previa ≥ esto se considera «pausa dramática»: la música calla. */
    const val DRAMATIC = 0.75f

    class Report(val ambiences: List<String>, val sfx: List<String>, val silences: List<Pair<Float, Float>>, val notes: List<String>)

    fun plan(timeline: NarrativeTimeline): Pair<ProductionPlan, ShotTimes> {
        val plan = ProductionPlan(requireNotNull(timeline.project.production))
        return plan to ShotTimes(plan, timeline.starts, timeline.durations, timeline.timings)
    }

    /** Silencios de música: desde el inicio de cada pausa dramática hasta el final de esa línea. */
    fun silences(timeline: NarrativeTimeline, spoken: List<SpokenScene?>): List<Pair<Float, Float>> =
        timeline.project.scenes.indices.mapNotNull { i ->
            val sp = spoken.getOrNull(i) ?: return@mapNotNull null
            if (sp.pauseBefore < DRAMATIC) null
            else timeline.starts[i] to (timeline.starts[i] + LEAD + sp.pauseBefore + sp.pcm.seconds)
        }

    fun report(timeline: NarrativeTimeline, spoken: List<SpokenScene?>): Report {
        val (plan, times) = plan(timeline)
        val prod = plan.production
        val sfx = prod.shots.flatMapIndexed { s, shot -> shot.sfx.map { c -> "${shot.id}: ${c.id}" + (c.word?.let { w -> " en «$w» (%.2f s)".format((times.wordTime(s, w) ?: 0f) + times.starts[s]) } ?: "") } }
        return Report(prod.shots.map { "${it.id}: ${it.ambience ?: "—"}" }, sfx, silences(timeline, spoken),
            listOf("Sonido sintetizado en la app (original, sin muestras de terceros)."))
    }

    fun mix(timeline: NarrativeTimeline, spoken: List<SpokenScene?>, music: Boolean = true, sfx: Boolean = true): Pcm {
        val (plan, times) = plan(timeline)
        val prod = plan.production
        val total = timeline.totalSeconds
        val m = Mixer(total + 0.1f)
        spoken.forEachIndexed { i, sp -> if (sp != null) m.addVoice(sp.pcm, timeline.starts[i] + LEAD + sp.pauseBefore) }
        if (music && prod.music != "ninguno") m.addMusic(SoundDesign.music(prod.music, total, prod.seed, silences(timeline, spoken)), 0f, 0.26f)
        if (sfx) {
            prod.shots.forEachIndexed { s, shot ->
                val t0 = times.starts[s]; val d = times.durations[s]
                shot.ambience?.let { a ->
                    // ambiente del lugar, con 0,3 s de solape para que el corte no se oiga seco
                    val start = (t0 - 0.15f).coerceAtLeast(0f)
                    val amb = SoundDesign.ambience(a, d + 0.45f, prod.seed + s)
                    m.addMusic(amb, start, 0.22f)
                }
                shot.sfx.forEachIndexed { k, c ->
                    val at = c.word?.let { times.wordTime(s, it) } ?: ((c.at ?: 0f) * d)
                    m.addFx(SoundDesign.sfx(c.id, prod.seed + s * 7 + k), t0 + at, c.gain)
                }
            }
        }
        return m.mix()
    }
}
