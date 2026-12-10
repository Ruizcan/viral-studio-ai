package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.ActorSpec
import com.viralstudio.ai.narrative.NScene
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.ProjectMeta
import com.viralstudio.ai.narrative.SceneTiming
import com.viralstudio.ai.narrative.StorySpec
import com.viralstudio.ai.narrative.SubtitleSpec
import com.viralstudio.ai.narrative.VoiceCueSpec
import com.viralstudio.ai.narrative.VoiceSpec
import java.text.Normalizer

/**
 * Anclas de plano: una FRASE del guion hablado, buscada por posición de carácter (sin acentos ni
 * mayúsculas). Una palabra que aparece más de una vez (p. ej. «En») no vale como ancla: el
 * plano quedaría pegado a la aparición equivocada.
 */
object Anchors {
    /** Texto normalizado + mapa de cada carácter normalizado a su posición original. */
    private class Norm(val text: String, val map: IntArray)

    private fun norm(s: String): Norm {
        val sb = StringBuilder(); val map = ArrayList<Int>()
        s.forEachIndexed { i, ch ->
            val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
            for (c in base) {
                val out = if (c.isLetterOrDigit()) c else ' '
                if (out == ' ' && (sb.isEmpty() || sb.last() == ' ')) continue
                sb.append(out); map += i
            }
        }
        return Norm(sb.toString(), map.toIntArray())
    }

    /** Posiciones (en el texto original) donde empieza [phrase], sólo en límites de palabra. */
    fun find(spoken: String, phrase: String): List<Int> {
        val n = norm(spoken); val q = norm(phrase).text.trim()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        var i = n.text.indexOf(q)
        while (i >= 0) {
            val before = i == 0 || n.text[i - 1] == ' '
            val after = i + q.length >= n.text.length || n.text[i + q.length] == ' '
            if (before && after) out += n.map[i]
            i = n.text.indexOf(q, i + 1)
        }
        return out
    }

    /** Posición de inicio de cada plano, o errores con su causa. */
    fun positions(p: Production, script: ActingScript): Pair<List<Int>, List<String>> {
        val e = ArrayList<String>(); val pos = ArrayList<Int>()
        p.shots.forEachIndexed { i, s ->
            val hits = find(script.spoken, s.anchor)
            val words = s.anchor.trim().split(Regex("\\s+")).size
            when {
                hits.isEmpty() -> { e += "shots[$i].anchor: «${s.anchor}» no aparece en el guion hablado"; pos += -1 }
                hits.size > 1 && s.occurrence == null -> {
                    e += "shots[$i].anchor: «${s.anchor}» aparece ${hits.size} veces" + (if (words == 1) " (una palabra suelta no sirve de ancla)" else "") + "; usa una frase más larga o 'occurrence'"
                    pos += hits[0]
                }
                else -> {
                    val k = (s.occurrence ?: 1) - 1
                    if (k !in hits.indices) { e += "shots[$i].occurrence: sólo hay ${hits.size} apariciones de «${s.anchor}»"; pos += hits[0] } else pos += hits[k]
                }
            }
        }
        if (pos.isNotEmpty() && pos[0] > 0 && script.spoken.substring(0, pos[0]).any { it.isLetterOrDigit() } && e.isEmpty()) e += "shots[0].anchor: el primer plano debe empezar con la primera frase del guion"
        for (i in 1 until pos.size) if (pos[i] >= 0 && pos[i - 1] >= 0 && pos[i] <= pos[i - 1]) e += "shots[$i].anchor: «${p.shots[i].anchor}» está antes que el plano anterior"
        return pos to e
    }

    fun resolveErrors(p: Production, script: ActingScript) = positions(p, script).second
}

/**
 * Producción resuelta: líneas de voz (las del guion, cortadas también donde empieza cada plano)
 * y qué líneas forman cada plano. Es lo que se sintetiza, se mide y se renderiza.
 */
class ProductionPlan(val production: Production) {
    companion object {
        /** Segundos que se sostiene el último plano después de la voz. */
        const val END_HOLD = 1.4f
    }

    val script = ActingScript.parse(production.script)
    val lines: List<VoiceLine>
    /** Líneas de cada plano (índices en [lines]). */
    val shotLines: List<IntRange>
    val errors: List<String>

    init {
        val (pos, err) = Anchors.positions(production, script)
        errors = err
        // Cortar las líneas en el inicio de cada plano (sin pausa añadida: es el mismo aliento).
        val cuts = pos.filter { it >= 0 }.toSortedSet()
        val out = ArrayList<VoiceLine>()
        for (l in script.lines) {
            val inside = cuts.filter { it > l.start && it < l.end }
            if (inside.isEmpty()) { out += l; continue }
            val bounds = listOf(l.start) + inside + listOf(l.end)
            for (k in 0 until bounds.size - 1) {
                val a = bounds[k]; val b = bounds[k + 1]
                val text = script.spoken.substring(a, b).trim()
                if (text.isEmpty()) continue
                val s = a + script.spoken.substring(a, b).indexOf(text)
                out += l.copy(text = text, start = s, end = s + text.length,
                    pauseBefore = if (k == 0) l.pauseBefore else 0f,
                    pauseAfter = if (k == bounds.size - 2) l.pauseAfter else 0.05f,
                    notes = if (k == 0) l.notes else emptyList())
            }
        }
        // El último plano se sostiene tras la voz: el remate visual necesita aire antes del corte.
        if (out.isNotEmpty()) out[out.lastIndex] = out.last().let { it.copy(pauseAfter = maxOf(it.pauseAfter, END_HOLD)) }
        lines = out
        shotLines = production.shots.indices.map { i ->
            val a = pos.getOrElse(i) { 0 }.coerceAtLeast(0)
            val b = if (i + 1 < pos.size) pos[i + 1] else Int.MAX_VALUE
            val first = lines.indexOfFirst { it.start >= a }.let { if (it < 0) lines.lastIndex else it }
            val last = lines.indexOfLast { it.start < b }.coerceAtLeast(first)
            first..last
        }
    }

    /** Narración exacta de un plano. */
    fun narration(shot: Int): String = shotLines[shot].joinToString(" ") { lines[it].text }

    fun shotOfLine(line: Int): Int = shotLines.indexOfFirst { line in it }.coerceAtLeast(0)

    /**
     * Proyecto narrativo equivalente: una escena por línea de voz (así el narrador, la caché, las
     * pausas y los subtítulos existentes funcionan igual) + la producción, que manda en la imagen.
     */
    fun toProject(id: String, voice: VoiceSpec): NarrativeProject {
        val scenes = lines.mapIndexed { i, l ->
            val d = ActingDirection.of(l)
            val shot = production.shots[shotOfLine(i)]
            NScene(
                id = "${shot.id}-${i + 1}", narration = l.text, set = "parque",
                voice = VoiceCueSpec(intent = (d.intent ?: com.viralstudio.ai.narrative.story.VoiceIntent.SERIEDAD).id, intensity = 0.6f,
                    pace = if (d.androidRate < 0.96f) "lento" else if (d.androidRate > 1.04f) "rapido" else "normal",
                    pauseBefore = d.pauseBefore, pauseAfter = d.pauseAfter, acting = l.tags.map { it.id }),
                role = null,
            )
        }
        return NarrativeProject(
            id = id, title = production.concept.title, genre = genreFor(production.concept.genre), seed = production.seed,
            cast = production.cast, scenes = scenes, subtitles = SubtitleSpec("narrativo", 0.78f), voice = voice,
            meta = ProjectMeta(generator = "produccion", notes = listOf("Formato: ${production.concept.format} · ${production.shots.size} planos · ${lines.size} líneas de voz")),
            story = null, production = production,
        )
    }

    private fun genreFor(g: String) = if (g in com.viralstudio.ai.narrative.NarrativeCatalog.GENRES) g else "humor"
}

/** Tiempos REALES de cada plano a partir de los tiempos de sus líneas de voz. */
class ShotTimes(plan: ProductionPlan, lineStarts: List<Float>, lineDurations: List<Float>, val lineTimings: List<SceneTiming>) {
    val starts: List<Float> = plan.shotLines.map { lineStarts[it.first] }
    val durations: List<Float> = plan.shotLines.map { r -> lineStarts[r.last] + lineDurations[r.last] - lineStarts[r.first] }
    /** Palabras de cada plano con tiempo relativo al inicio del plano. */
    val words: List<List<com.viralstudio.ai.narrative.WordTiming>> = plan.shotLines.mapIndexed { s, r ->
        r.flatMap { li -> lineTimings[li].words.map { w -> w.copy(start = w.start + lineStarts[li] - starts[s], end = w.end + lineStarts[li] - starts[s]) } }
    }

    /** Tiempo (s, relativo al plano) en que se dice [phrase] dentro del plano [shot]; null si no aparece. */
    fun wordTime(shot: Int, phrase: String): Float? {
        val ws = words[shot]
        val q = Anchors.find(ws.joinToString(" ") { it.text }, phrase).firstOrNull() ?: return null
        // posición de carácter → índice de palabra
        var acc = 0
        for ((k, w) in ws.withIndex()) { if (q <= acc) return w.start; acc += w.text.length + 1; if (q < acc) return w.start }
        return ws.lastOrNull()?.start
    }
}
