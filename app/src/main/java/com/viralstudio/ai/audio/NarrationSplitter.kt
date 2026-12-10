package com.viralstudio.ai.audio

import com.viralstudio.ai.narrative.Narration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Divide UNA narración (todo el video en un solo audio: importada o sintetizada en una sola
 * solicitud) en las frases de cada escena. Puro (sin Android).
 *
 * Método (aproximado, se informa como tal):
 *  1. Duración esperada de cada frase ∝ sílabas / velocidad de actuación.
 *  2. Candidatos de corte: las pausas reales del audio (≥ 80 ms bajo el umbral de silencio).
 *  3. Se eligen los N−1 cortes A LA VEZ (programación dinámica) minimizando la distancia al
 *     punto esperado y premiando las pausas largas, que es donde un locutor separa las frases.
 *     Si no hay pausas suficientes, el corte que falta se pone en el punto esperado.
 * No inventa tiempos por palabra.
 */
object NarrationSplitter {
    class Split(val scenes: List<Pcm>, val snapped: Int, val notes: List<String>, val cutsSeconds: List<Float> = emptyList())

    private class Gap(val mid: Int, val len: Int)

    fun split(audio: Pcm, narrations: List<String>, rates: List<Float>? = null): Split {
        val idx = narrations.indices.filter { narrations[it].isNotBlank() }
        require(idx.isNotEmpty()) { "El guion no tiene frases que narrar." }
        val w = idx.map { i ->
            val syl = Narration.words(narrations[i]).sumOf { (wd, _) -> Narration.syllables(wd).toDouble() }.coerceAtLeast(1.0)
            syl / (rates?.getOrNull(i)?.toDouble()?.coerceIn(0.5, 2.0) ?: 1.0)
        }
        val total = w.sum()
        val n = audio.data.size
        val win = max(1, audio.rate / 100) // 10 ms
        val frames = max(1, n / win)
        val rms = FloatArray(frames) { f ->
            var acc = 0.0
            val end = min(n, (f + 1) * win)
            for (k in f * win until end) acc += audio.data[k] * audio.data[k]
            sqrt(acc / max(1, end - f * win)).toFloat()
        }
        val peak = rms.maxOrNull() ?: 0f
        val gate = max(0.004f, peak * 0.06f)
        // voz real: del primer al último frame con sonido (los silencios de los extremos no cuentan)
        val first = rms.indexOfFirst { it >= gate }.coerceAtLeast(0)
        val last = rms.indexOfLast { it >= gate }.let { if (it < first) frames - 1 else it }
        val span = (last - first + 1).coerceAtLeast(1)
        val gaps = ArrayList<Gap>()
        var f = first
        while (f <= last) {
            if (rms[f] < gate) {
                var g = f
                while (g <= last && rms[g] < gate) g++
                if (g - f >= 8) gaps += Gap((f + g) / 2, g - f)
                f = g
            } else f++
        }
        val k = idx.size - 1
        val expected = (0 until k).map { j -> first + (w.take(j + 1).sum() / total * span).toInt() }
        val avg = span.toDouble() / idx.size
        val cuts = IntArray(k)
        var snapped = 0
        if (k > 0) {
            // dp[j][c]: mejor coste con el corte j en el candidato c (los candidatos van en orden)
            val c = gaps.size
            val inf = Double.MAX_VALUE / 4
            fun cost(j: Int, g: Gap): Double {
                val d = (g.mid - expected[j]) / avg
                val bonus = min(g.len, 60) / 60.0
                return d * d * 4.0 - bonus
            }
            val miss = 1.6 // coste de no usar ninguna pausa para un corte (se usa el punto esperado)
            // estado: (j, último candidato usado c o -1) — dp sobre candidatos con opción «sin pausa»
            val dp = Array(k) { DoubleArray(c + 1) { inf } }   // índice c = «sin pausa»
            val prev = Array(k) { IntArray(c + 1) { -2 } }
            val lastUsed = Array(k) { IntArray(c + 1) { -1 } }
            for (j in 0 until k) {
                for (ci in 0..c) {
                    val here = if (ci < c) cost(j, gaps[ci]) else miss
                    if (j == 0) {
                        dp[j][ci] = here; prev[j][ci] = -1; lastUsed[j][ci] = if (ci < c) ci else -1
                        continue
                    }
                    for (pi in 0..c) {
                        if (dp[j - 1][pi] >= inf) continue
                        val lu = lastUsed[j - 1][pi]
                        if (ci < c && ci <= lu) continue // los cortes van en orden
                        val v = dp[j - 1][pi] + here
                        if (v < dp[j][ci]) { dp[j][ci] = v; prev[j][ci] = pi; lastUsed[j][ci] = if (ci < c) ci else lu }
                    }
                }
            }
            var ci = (0..c).minByOrNull { dp[k - 1][it] } ?: c
            for (j in k - 1 downTo 0) {
                cuts[j] = if (ci < c) { snapped++; gaps[ci].mid } else expected[j]
                ci = prev[j][ci].coerceAtLeast(0)
            }
            // orden estricto y dentro del audio
            for (j in 0 until k) cuts[j] = cuts[j].coerceIn((if (j == 0) 0 else cuts[j - 1]) + 1, frames - 1)
        }
        val bounds = listOf(0) + cuts.toList() + listOf(frames)
        val parts = (0 until idx.size).map { p -> Pcm(audio.rate, audio.data.copyOfRange(min(n, bounds[p] * win), if (p == idx.size - 1) n else min(n, bounds[p + 1] * win))) }
        val out = narrations.indices.map { i -> idx.indexOf(i).let { p -> if (p >= 0) parts[p] else Pcm(audio.rate, FloatArray(0)) } }
        val drift = if (k == 0) 0.0 else (0 until k).maxOf { abs(cuts[it] - expected[it]) / avg }
        val notes = listOf("Narración dividida en ${idx.size} frases: $snapped de $k cortes en una pausa real" +
            (if (snapped < k) "; el resto, por proporción de sílabas (revisa el resultado)" else "") +
            ". Desvío máximo respecto a lo esperado: %.0f %% de una frase media.".format(drift * 100))
        return Split(out, snapped, notes, cuts.map { it * win / audio.rate.toFloat() })
    }
}
