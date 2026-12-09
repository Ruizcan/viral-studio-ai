package com.viralstudio.ai.audio

import com.viralstudio.ai.narrative.Narration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Divide UNA narración importada (todo el video en un solo archivo) en las frases de cada
 * escena. Puro (sin Android).
 *
 * Método (aproximado, se informa como tal): el punto esperado de cada corte se calcula por
 * sílabas de cada escena; después se ajusta a la pausa más larga cercana (±30 % de la escena),
 * que es donde un locutor separa naturalmente las frases. No inventa tiempos por palabra.
 */
object NarrationSplitter {
    class Split(val scenes: List<Pcm>, val snapped: Int, val notes: List<String>)

    fun split(audio: Pcm, narrations: List<String>): Split {
        val idx = narrations.indices.filter { narrations[it].isNotBlank() }
        require(idx.isNotEmpty()) { "El guion no tiene frases que narrar." }
        val w = idx.map { i -> Narration.words(narrations[i]).sumOf { (wd, _) -> Narration.syllables(wd).toDouble() }.coerceAtLeast(1.0) }
        val total = w.sum()
        val n = audio.data.size
        val win = max(1, audio.rate / 100) // 10 ms
        val frames = n / win
        val rms = FloatArray(frames) { f ->
            var acc = 0.0
            for (k in f * win until min(n, (f + 1) * win)) acc += audio.data[k] * audio.data[k]
            sqrt(acc / win).toFloat()
        }
        val peak = rms.maxOrNull() ?: 0f
        val gate = max(0.004f, peak * 0.06f)
        val cuts = ArrayList<Int>()
        var acc = 0.0
        var snapped = 0
        for (k in 0 until idx.size - 1) {
            acc += w[k]
            val expected = (acc / total * frames).toInt()
            val radius = max(10, (w[k] / total * frames * 0.3).toInt())
            // la pausa más larga dentro del radio
            var best = -1; var bestLen = 0
            var f = max(cuts.lastOrNull() ?: 0, expected - radius)
            val end = min(frames - 1, expected + radius)
            while (f <= end) {
                if (rms[f] < gate) {
                    // El tramo silencioso completo (también lo que empieza antes de la ventana)
                    var a = f
                    while (a > 0 && rms[a - 1] < gate) a--
                    var g = f
                    while (g < frames && rms[g] < gate) g++
                    // Toda pausa ≥ 300 ms vale igual: entonces gana la más cercana al punto esperado
                    val len = minOf(g - a, 30)
                    val mid = (a + g) / 2
                    if (len > bestLen || (len == bestLen && abs(mid - expected) < abs(best - expected))) { bestLen = len; best = mid }
                    f = g
                } else f++
            }
            val cut = if (best >= 0 && bestLen >= 8) { snapped++; best } else expected // ≥ 80 ms de pausa
            cuts += cut.coerceIn((cuts.lastOrNull() ?: 0) + 1, frames - 1)
        }
        val bounds = listOf(0) + cuts + listOf(frames)
        val parts = (0 until idx.size).map { k -> Pcm(audio.rate, audio.data.copyOfRange(bounds[k] * win, min(n, bounds[k + 1] * win))) }
        val out = narrations.indices.map { i -> idx.indexOf(i).let { k -> if (k >= 0) parts[k] else Pcm(audio.rate, FloatArray(0)) } }
        val notes = listOf("Narración importada dividida en ${idx.size} frases: $snapped de ${idx.size - 1} cortes ajustados a una pausa real; " +
            "el resto, por proporción de sílabas (revisa el resultado).")
        return Split(out, snapped, notes)
    }
}
