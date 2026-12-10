package com.viralstudio.ai.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Tratamiento de la voz de cada escena antes de la mezcla (puro, sin Android):
 *  - recorta el silencio del principio y del final, conservando un margen natural;
 *  - acorta los silencios internos EXCESIVOS (> [maxPause]) a [maxPause], sin tocar las
 *    pausas normales; los tiempos por palabra se desplazan en consecuencia;
 *  - normaliza el volumen a un nivel de habla común ([targetDb] dBFS RMS en las partes con
 *    voz), de modo que todas las escenas suenan igual de fuertes;
 *  - evita la saturación con un limitador de picos ([ceiling]);
 *  - suaviza el principio y el final (10 ms) para que las uniones no hagan "clic".
 *
 * Nunca cambia la velocidad ni el tono: la duración del video se adapta a la voz.
 */
object VoicePost {
    const val DEFAULT_TARGET_DB = -18f
    const val CEILING = 0.89f // ≈ -1 dBFS

    class Result(val scene: SpokenScene, val gainDb: Float, val removedSilence: Float, val peakBefore: Float)

    fun process(sp: SpokenScene, targetDb: Float = DEFAULT_TARGET_DB, maxPause: Float = 0.7f, ceiling: Float = CEILING): Result {
        val p = sp.pcm
        if (p.data.isEmpty()) return Result(sp, 0f, 0f, 0f)
        val gate = gateLevel(p)
        // 1) Bordes
        var a = 0; var b = p.data.size - 1
        while (a < p.data.size && abs(p.data[a]) < gate) a++
        while (b > a && abs(p.data[b]) < gate) b--
        if (a >= b) return Result(sp, 0f, 0f, 0f)
        val padIn = p.rate * 3 / 100; val padOut = p.rate / 10
        val start = max(0, a - padIn); val end = min(p.data.size, b + padOut)
        val shift0 = start.toFloat() / p.rate
        // 2) Silencios internos excesivos (ventanas de 10 ms)
        val win = max(1, p.rate / 100)
        val out = FloatArray(end - start)
        var n = 0
        val cuts = ArrayList<Pair<Float, Float>>() // (instante original, segundos quitados)
        var i = start
        val maxRun = (maxPause * p.rate).toInt()
        while (i < end) {
            // ¿empieza aquí un tramo silencioso?
            var j = i
            while (j < end && windowRms(p.data, j, min(end, j + win)) < gate) j += win
            j = min(j, end)
            val run = j - i
            if (run > maxRun) {
                // conserva maxRun (mitad al principio y mitad al final del silencio)
                val keep = maxRun / 2
                System.arraycopy(p.data, i, out, n, keep); n += keep
                System.arraycopy(p.data, j - (maxRun - keep), out, n, maxRun - keep); n += maxRun - keep
                cuts += (i.toFloat() / p.rate) to ((run - maxRun).toFloat() / p.rate)
                i = j
            } else if (run > 0) {
                System.arraycopy(p.data, i, out, n, run); n += run; i = j
            } else {
                val k = min(end, i + win)
                System.arraycopy(p.data, i, out, n, k - i); n += k - i; i = k
            }
        }
        val data = out.copyOf(n)
        // 3) Volumen: RMS de las ventanas con voz
        val peakBefore = data.maxOf { abs(it) }
        val rms = speechRms(data, win, gate)
        var gain = if (rms > 1e-5f) 10f.pow((targetDb - 20f * log10(rms)) / 20f) else 1f
        gain = gain.coerceIn(0.1f, 8f)
        for (k in data.indices) data[k] *= gain
        // 4) Limitador suave de picos (sin distorsión audible en la voz)
        limit(data, ceiling, p.rate)
        // 5) Fundidos de 10 ms
        val f = min(data.size / 2, p.rate / 100)
        for (k in 0 until f) { val g = k.toFloat() / f; data[k] *= g; data[data.size - 1 - k] *= g }
        val removed = cuts.sumOf { it.second.toDouble() }.toFloat()
        val words = sp.wordStarts?.map { t0 ->
            val t = t0 - shift0
            // resta lo recortado ANTES de esta palabra
            (t - cuts.filter { it.first - shift0 < t }.sumOf { it.second.toDouble() }.toFloat()).coerceAtLeast(0f)
        }
        return Result(SpokenScene(Pcm(p.rate, data), words, sp.pauseAfter, sp.pauseBefore), 20f * log10(gain), removed, peakBefore)
    }

    /** Umbral de silencio relativo al pico (las voces de distintos motores tienen niveles muy distintos). */
    private fun gateLevel(p: Pcm): Float {
        val peak = p.data.maxOf { abs(it) }
        return max(0.004f, peak * 0.03f)
    }

    private fun windowRms(d: FloatArray, a: Int, b: Int): Float {
        if (b <= a) return 0f
        var acc = 0.0
        for (k in a until b) acc += d[k] * d[k]
        return sqrt(acc / (b - a)).toFloat()
    }

    private fun speechRms(d: FloatArray, win: Int, gate: Float): Float {
        var acc = 0.0; var cnt = 0L
        var k = 0
        while (k < d.size) {
            val e = min(d.size, k + win)
            if (windowRms(d, k, e) >= gate) { for (q in k until e) acc += d[q] * d[q]; cnt += e - k }
            k = e
        }
        return if (cnt == 0L) 0f else sqrt(acc / cnt).toFloat()
    }

    /** Limitador con anticipación de 5 ms y liberación de 80 ms. */
    fun limit(d: FloatArray, ceiling: Float, rate: Int) {
        val look = max(1, rate / 200)
        val rel = 1f - kotlin.math.exp(-1f / (0.08f * rate))
        var g = 1f
        val need = FloatArray(d.size)
        for (k in d.indices) need[k] = if (abs(d[k]) > ceiling) ceiling / abs(d[k]) else 1f
        // mínimo en la ventana de anticipación
        val ahead = FloatArray(d.size)
        for (k in d.indices) { var m = 1f; for (q in k until min(d.size, k + look)) m = min(m, need[q]); ahead[k] = m }
        for (k in d.indices) {
            val t = ahead[k]
            g = if (t < g) t else g + (t - g) * rel
            d[k] = (d[k] * g).coerceIn(-ceiling, ceiling)
        }
    }

    /** Nivel RMS (dBFS) de las partes con voz: para el diagnóstico. */
    fun speechDb(p: Pcm): Float {
        if (p.data.isEmpty()) return -120f
        val r = speechRms(p.data, max(1, p.rate / 100), gateLevel(p))
        return if (r <= 0f) -120f else 20f * log10(r)
    }
}
