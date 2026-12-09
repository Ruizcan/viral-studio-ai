package com.viralstudio.ai.voice.chatterbox

import kotlin.math.exp

/**
 * Muestreo del siguiente token de voz igual que `T3.inference` del original: guía sin clasificador
 * (CFG), penalización por repetición, temperatura, min-p y top-p. Determinista con la semilla.
 */
class CbSampler(
    private val cfgWeight: Float,
    private val temperature: Float,
    private val minP: Float,
    private val topP: Float,
    private val repetitionPenalty: Float,
    seed: Long,
) {
    private val rng = java.util.Random(seed)

    /** [logits] = [cond(V), uncond(V)]; [seen] = tokens ya generados (incluido el de inicio). */
    fun next(logits: FloatArray, vocab: Int, seen: Set<Int>): Int {
        val l = FloatArray(vocab) { logits[it] + cfgWeight * (logits[it] - logits[vocab + it]) }
        for (t in seen) if (t in 0 until vocab) l[t] = if (l[t] < 0) l[t] * repetitionPenalty else l[t] / repetitionPenalty
        val temp = temperature.coerceAtLeast(1e-3f)
        var max = Float.NEGATIVE_INFINITY
        for (i in 0 until vocab) { l[i] /= temp; if (l[i] > max) max = l[i] }
        val p = DoubleArray(vocab) { exp((l[it] - max).toDouble()) }
        var sum = p.sum(); for (i in p.indices) p[i] /= sum
        // min-p: descarta lo que tenga menos de minP × la probabilidad máxima.
        val top = p.max()
        for (i in p.indices) if (p[i] < minP * top) p[i] = 0.0
        // top-p: conserva los más probables hasta acumular topP.
        if (topP < 1f) {
            sum = p.sum()
            val order = p.indices.filter { p[it] > 0 }.sortedByDescending { p[it] }
            var acc = 0.0; var keep = 0
            for (i in order) { acc += p[i] / sum; keep++; if (acc >= topP) break }
            for (k in keep until order.size) p[order[k]] = 0.0
        }
        sum = p.sum()
        var r = rng.nextDouble() * sum
        for (i in p.indices) { r -= p[i]; if (r <= 0 && p[i] > 0) return i }
        return p.indices.last { p[it] > 0 }
    }
}
