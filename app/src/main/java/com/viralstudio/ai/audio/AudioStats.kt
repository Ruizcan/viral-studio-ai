package com.viralstudio.ai.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Medidas objetivas de una mezcla (sin Android: se prueba en la JVM). Las usa el asistente de
 * pruebas para comprobar la mezcla real: picos, nivel medio, recortes y silencio al final.
 */
data class AudioStats(
    val seconds: Float,
    val peakDb: Float,
    val rmsDb: Float,
    /** Muestras a ≥ 0,999 de escala completa (recorte audible si son muchas). */
    val clipped: Int,
    /** Silencio continuo al final (s) por debajo de [SILENCE_DB]. */
    val trailingSilence: Float,
    /** Silencio continuo al principio (s). */
    val leadingSilence: Float,
) {
    fun summary() = "%.2f s · pico %.1f dBFS · RMS %.1f dBFS · %d muestras recortadas · silencio inicial %.2f s · final %.2f s"
        .format(seconds, peakDb, rmsDb, clipped, leadingSilence, trailingSilence)

    companion object {
        const val SILENCE_DB = -50f

        fun db(v: Double): Float = if (v <= 1e-9) -120f else (20 * log10(v)).toFloat()

        fun of(p: Pcm, windowSeconds: Float = 0.05f): AudioStats {
            val d = p.data
            var peak = 0.0; var sum = 0.0; var clipped = 0
            for (x in d) { val a = abs(x.toDouble()); peak = max(peak, a); sum += a * a; if (a >= 0.999) clipped++ }
            val rms = if (d.isEmpty()) 0.0 else sqrt(sum / d.size)
            // Silencio por ventanas: una ventana es silenciosa si su RMS está bajo el umbral.
            val w = (p.rate * windowSeconds).toInt().coerceAtLeast(1)
            val n = (d.size + w - 1) / w
            fun silent(i: Int): Boolean {
                var s = 0.0; val a = i * w; val b = minOf(d.size, a + w)
                for (k in a until b) s += d[k].toDouble() * d[k]
                return db(sqrt(s / (b - a).coerceAtLeast(1))) < SILENCE_DB
            }
            var tail = 0; while (tail < n && silent(n - 1 - tail)) tail++
            var head = 0; while (head < n && silent(head)) head++
            val win = w.toFloat() / p.rate
            return AudioStats(p.seconds, db(peak), db(rms), clipped, minOf(p.seconds, tail * win), minOf(p.seconds, head * win))
        }
    }
}
