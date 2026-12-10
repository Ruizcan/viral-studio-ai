package com.viralstudio.ai.engine.project

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Control de calidad sobre FOTOGRAMAS REALES (los del MP4 exportado o los del render de
 * verificación), reducidos a luminancia de baja resolución. Mide cuánto cambia la imagen
 * entre muestras consecutivas y entre planos, y cuánto duran las composiciones casi idénticas.
 * No sabe qué se mueve (eso lo hace [MotionQc]); sólo lo que ve el espectador.
 */
object PixelQc {
    const val W = 54
    const val H = 96
    /** Diferencia media de luminancia (0..255) por debajo de la cual dos muestras son "casi iguales". */
    const val SAME = 2.0f

    /** Convierte un fotograma ARGB de cualquier tamaño en luminancia W×H (promedio por bloques). */
    fun luma(argb: IntArray, width: Int, height: Int): FloatArray {
        val out = FloatArray(W * H)
        val cnt = IntArray(W * H)
        for (y in 0 until height) {
            val ty = y * H / height
            for (x in 0 until width) {
                val c = argb[y * width + x]
                val l = 0.2126f * ((c shr 16) and 0xff) + 0.7152f * ((c shr 8) and 0xff) + 0.0722f * (c and 0xff)
                val i = ty * W + x * W / width
                out[i] += l; cnt[i]++
            }
        }
        for (i in out.indices) if (cnt[i] > 0) out[i] /= cnt[i]
        return out
    }

    fun diff(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += abs(a[i] - b[i])
        return s / a.size
    }

    data class Frame(val t: Float, val luma: FloatArray)

    data class Report(
        val diffs: List<Pair<Float, Float>>,
        /** Tramo más largo de muestras casi idénticas (s) y dónde empieza. */
        val longestStill: Float,
        val longestStillAt: Float,
        val meanDiff: Float,
        /** Diferencia de imagen en cada cambio de plano (t, diff). */
        val cutDiffs: List<Pair<Float, Float>>,
        val darkFrames: List<Float>,
        val flatFrames: List<Float>,
    ) {
        fun summary(): String = "cambio medio entre muestras %.1f · composición casi idéntica más larga %.1f s (en %.1f s) · %d cortes (cambio medio %.1f) · %d fotogramas oscuros · %d planos sin contraste".format(
            meanDiff, longestStill, longestStillAt, cutDiffs.size, if (cutDiffs.isEmpty()) 0f else cutDiffs.map { it.second }.average().toFloat(), darkFrames.size, flatFrames.size)
    }

    /** @param cuts instantes (s) de cambio de plano, para medir la diferencia en cada corte. */
    fun analyze(frames: List<Frame>, cuts: List<Float> = emptyList()): Report {
        val diffs = frames.zipWithNext { a, b -> b.t to diff(a.luma, b.luma) }
        var longest = 0f; var at = 0f; var run = 0f; var runStart = 0f
        frames.zipWithNext().forEachIndexed { i, (a, b) ->
            if (diffs[i].second < SAME) { if (run == 0f) runStart = a.t; run += b.t - a.t; if (run > longest) { longest = run; at = runStart } } else run = 0f
        }
        val cutDiffs = cuts.mapNotNull { c ->
            val before = frames.lastOrNull { it.t < c - 0.02f } ?: return@mapNotNull null
            val after = frames.firstOrNull { it.t >= c + 0.02f } ?: return@mapNotNull null
            c to diff(before.luma, after.luma)
        }
        val dark = frames.filter { it.luma.average() < 10.0 }.map { it.t }
        val flat = frames.filter { f -> val m = f.luma.average(); sqrt(f.luma.sumOf { (it - m) * (it - m) } / f.luma.size) < 4.0 }.map { it.t }
        return Report(diffs, longest, at, if (diffs.isEmpty()) 0f else diffs.map { it.second }.average().toFloat(), cutDiffs, dark, flat)
    }
}
