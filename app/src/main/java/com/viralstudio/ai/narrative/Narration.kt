package com.viralstudio.ai.narrative

import kotlin.math.max

/** Palabra narrada con su tiempo (segundos desde el inicio de la escena). */
data class WordTiming(val text: String, val start: Float, val end: Float, val key: Boolean)

/**
 * Tiempos de la narración de una escena. [measured] = true cuando provienen del audio real
 * sintetizado (duración exacta del WAV); false = estimación por sílabas (sin voz).
 * [envelope] = energía de la voz por frame (0–1) para la sincronía labial, o null.
 */
data class SceneTiming(
    val duration: Float,
    val words: List<WordTiming>,
    val measured: Boolean,
    val wordTimesExact: Boolean = false,
    val envelope: FloatArray? = null,
    val speechStart: Float = 0.25f,
)

object Narration {
    private val KEY = Regex("\\*([^*]+)\\*")

    /** Texto para el sintetizador (sin marcas de énfasis). */
    fun speakable(text: String): String = text.replace("*", "").replace(Regex("\\s+"), " ").trim()

    /** Palabras con marca de énfasis (*palabra* o números). */
    fun words(text: String): List<Pair<String, Boolean>> {
        val out = mutableListOf<Pair<String, Boolean>>()
        var last = 0
        val src = text.trim()
        fun plain(s: String) = s.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { w -> out += w to w.any(Char::isDigit) }
        for (m in KEY.findAll(src)) {
            plain(src.substring(last, m.range.first))
            m.groupValues[1].split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { out += it to true }
            last = m.range.last + 1
        }
        plain(src.substring(last))
        // La puntuación suelta ("*solo*.") se une a la palabra anterior
        val merged = mutableListOf<Pair<String, Boolean>>()
        for ((w, k) in out) {
            if (merged.isNotEmpty() && w.all { !it.isLetterOrDigit() }) merged[merged.size - 1] = (merged.last().first + w) to merged.last().second
            else merged += w to k
        }
        return merged
    }

    /** Sílabas aproximadas de una palabra española (núcleos vocálicos). */
    fun syllables(w: String): Int {
        val s = w.lowercase()
        var n = 0
        var prevVowel = false
        for (ch in s) {
            val v = ch in "aeiouáéíóúü"
            val strong = ch in "aeoáéíóú"
            if (v && (!prevVowel || strong)) n++
            prevVowel = v
        }
        return max(1, n) + (if (s.any(Char::isDigit)) s.count(Char::isDigit) else 0)
    }

    /** Duración estimada (sin voz): ~5,2 sílabas/s, con pausas por puntuación. */
    fun estimate(text: String, rate: Float = 1f): SceneTiming {
        val ws = words(text)
        if (ws.isEmpty()) return SceneTiming(2f, emptyList(), measured = false)
        val lead = 0.25f
        var t = lead
        val out = ArrayList<WordTiming>()
        for ((w, k) in ws) {
            val d = syllables(w) / (5.2f * rate)
            out += WordTiming(w, t, t + d, k)
            t += d + if (w.last() in ".!?…") 0.35f else if (w.last() in ",;:") 0.18f else 0.03f
        }
        return SceneTiming(t + 0.45f, out, measured = false)
    }

    /**
     * Reparte las palabras en el audio real de duración [speechSeconds] proporcionalmente a sus
     * sílabas (cuando el motor de voz no informa el tiempo de cada palabra).
     */
    fun distribute(text: String, speechStart: Float, speechSeconds: Float): List<WordTiming> {
        val ws = words(text)
        if (ws.isEmpty()) return emptyList()
        val weights = ws.map { (w, _) -> syllables(w) + if (w.last() in ".!?…,;:") 1.2f else 0f }
        val total = weights.sum()
        var t = speechStart
        return ws.mapIndexed { i, (w, k) ->
            val d = speechSeconds * weights[i] / total
            WordTiming(w, t, t + d * 0.92f, k).also { t += d }
        }
    }
}
