package com.viralstudio.ai.audio

import com.viralstudio.ai.core.timeline.SeededRandom
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Diseño sonoro por síntesis (original, determinista, sin muestras de terceros): ambientes de
 * lugar, efectos concretos y la música de documental. Ver comp/SoundCatalog.kt.
 */
object SoundDesign {
    const val RATE = Soundtrack.RATE
    private const val TAU = (2 * PI).toFloat()
    private fun midi(n: Float) = 440f * 2f.pow((n - 69f) / 12f)

    /** Canto de pájaro: barrido de frecuencia con trémolo (varios gorjeos). */
    private fun chirp(out: FloatArray, at: Float, seed: Long, gain: Float) {
        val r = SeededRandom(seed)
        val notes = 2 + (r.nextFloat() * 4).toInt()
        var t0 = at
        val base = r.range(2600f, 4200f)
        for (k in 0 until notes) {
            val len = r.range(0.05f, 0.12f)
            val f0 = base * r.range(0.9f, 1.15f); val f1 = f0 * r.range(1.15f, 1.5f)
            val s = (t0 * RATE).toInt(); val n = (len * RATE).toInt()
            var ph = 0f
            for (i in 0 until n) {
                val j = s + i; if (j !in out.indices) break
                val p = i.toFloat() / n
                val f = f0 + (f1 - f0) * (if (k % 2 == 0) p else 1f - p)
                ph += TAU * f / RATE
                out[j] += gain * sin(ph) * sin(PI.toFloat() * p).pow(1.5f) * (0.8f + 0.2f * sin(TAU * 38f * i / RATE))
            }
            t0 += len + r.range(0.02f, 0.08f)
        }
    }

    /** Ambiente de [id] durante [seconds] (bucle sin cortes, nivel moderado). */
    fun ambience(id: String, seconds: Float, seed: Int): Pcm {
        val n = (seconds * RATE).toInt().coerceAtLeast(1)
        val out = FloatArray(n)
        val r = SeededRandom(seed.toLong() * 31 + id.hashCode())
        var lp = 0f; var lp2 = 0f; var hp = 0f; var prev = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val w = r.range(-1f, 1f)
            out[i] = when (id) {
                "parque", "bosque" -> { lp += (w - lp) * 0.012f; lp2 += (lp - lp2) * 0.05f; lp2 * (0.9f + 0.5f * sin(t * 0.31f)) * (if (id == "bosque") 2.6f else 1.6f) }
                "bus" -> {
                    lp += (w - lp) * 0.008f
                    val rpm = 52f + 3f * sin(t * 0.4f)
                    0.5f * sin(TAU * rpm * t) * (0.7f + 0.3f * sin(TAU * 2.1f * t)) + 0.35f * sin(TAU * rpm * 2f * t) + lp * 4f +
                        (if ((t * 3.7f) % 1f < 0.02f) w * 0.4f else 0f) // traqueteo
                }
                "banco", "interior", "laboratorio" -> {
                    lp += (w - lp) * 0.03f; lp2 += (lp - lp2) * 0.03f
                    var s = lp2 * 1.4f
                    if (id == "banco") {
                        // murmullo: ruido de banda de voz modulado a ritmo silábico
                        hp += (w - hp) * 0.25f; val band = hp - prev; prev = hp
                        s += band * 0.35f * (0.5f + 0.5f * sin(TAU * 3.1f * t + sin(TAU * 0.23f * t) * 4f)) * (0.6f + 0.4f * sin(TAU * 0.11f * t))
                    }
                    if (id == "laboratorio") s += 0.12f * sin(TAU * 120f * t)
                    s
                }
                "dormitorio" -> { lp += (w - lp) * 0.01f; lp * 0.8f }
                "ciudad" -> { lp += (w - lp) * 0.006f; lp2 += (lp - lp2) * 0.02f; lp2 * 5f + 0.05f * sin(TAU * 70f * t) }
                // Tráfico: rumor grave continuo + coches que pasan (cada 1,6–3,4 s, deterministas).
                "trafico" -> {
                    lp += (w - lp) * 0.005f; lp2 += (lp - lp2) * 0.03f
                    val cycle = 2.5f + 0.9f * sin(t * 0.37f)
                    val ph = (t % cycle) / cycle
                    val pass = sin(PI.toFloat() * ph).pow(6f)
                    hp += (w - hp) * (0.02f + 0.05f * pass)
                    lp2 * 6f + hp * pass * 2.2f + 0.06f * sin(TAU * (78f + 18f * ph) * t) * pass
                }
                "noche" -> {
                    val cr = ((t * 2.8f) % 1f)
                    (if (cr < 0.18f) sin(TAU * 4700f * t) * sin(PI.toFloat() * cr / 0.18f) * (0.5f + 0.5f * sin(TAU * 60f * t)) * 0.25f else 0f) + run { lp += (w - lp) * 0.01f; lp }
                }
                else -> 0f
            }
        }
        if (id == "parque" || id == "bosque" || id == "dormitorio") {
            var at = r.range(0.2f, 1.2f)
            var k = 0
            val gain = if (id == "dormitorio") 0.05f else 0.11f
            while (at < seconds - 0.5f) { chirp(out, at, seed * 97L + k, gain * r.range(0.5f, 1f)); at += r.range(0.8f, 2.6f); k++ }
        }
        loopFade(out)
        Soundtrack.normalize(out, 0.5f)
        return Pcm(RATE, out)
    }

    private fun loopFade(out: FloatArray) {
        val f = min(out.size / 2, RATE / 2)
        for (i in 0 until f) { val g = i.toFloat() / f; out[i] *= g; out[out.size - 1 - i] *= g }
    }

    /** Efecto concreto. */
    fun sfx(id: String, seed: Int): Pcm {
        val r = SeededRandom(seed.toLong() * 17 + id.hashCode())
        val len = when (id) {
            "pajaros" -> 2.2f; "brillo" -> 1.4f; "tic" -> 0.09f; "camara_lenta" -> 1.6f; "pasos" -> 1.2f; "murmullo" -> 2f
            "obturador" -> 0.25f; "golpe_comico" -> 0.5f; "suspiro_ambiente" -> 1.2f
            "motor" -> 1.6f; "frenada" -> 1.0f; "senal" -> 0.5f; "datos" -> 0.9f; "cierre" -> 2.4f
            else -> return Soundtrack.sfx(id, seed)
        }
        val n = (len * RATE).toInt()
        val out = FloatArray(n)
        var lp = 0f; var lp2 = 0f
        if (id == "pajaros") { var at = 0.05f; var k = 0; while (at < len - 0.3f) { chirp(out, at, seed * 13L + k, 0.5f); at += r.range(0.25f, 0.6f); k++ } }
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val p = t / len
            val w = r.range(-1f, 1f)
            out[i] += when (id) {
                // destello: campanas brillantes + barrido ascendente
                "brillo" -> {
                    val sweep = sin(TAU * (1800f + 2600f * p) * t) * exp(-t * 2.2f) * 0.25f
                    var bells = 0f
                    for ((k, f) in floatArrayOf(2093f, 2637f, 3136f, 4186f).withIndex()) { val d = t - k * 0.07f; if (d > 0f) bells += sin(TAU * f * d) * exp(-d * 3.2f) * 0.25f }
                    sweep + bells
                }
                "tic" -> (sin(TAU * 2400f * t) * 0.6f + w * 0.4f) * exp(-t * 90f)
                // cámara lenta: barrido grave descendente
                "camara_lenta" -> {
                    lp += (w - lp) * (0.02f + 0.1f * (1f - p)); lp2 += (lp - lp2) * 0.05f
                    lp2 * sin(PI.toFloat() * p).pow(0.7f) * 3f + sin(TAU * (160f - 110f * p) * t) * sin(PI.toFloat() * p) * 0.35f
                }
                "pasos" -> { val st = (t * 2.4f) % 1f; (if (st < 0.06f) (w * 0.6f + sin(TAU * 90f * t) * 0.6f) * exp(-st * 60f) else 0f) }
                "murmullo" -> { lp += (w - lp) * 0.2f; val band = lp - lp2; lp2 = lp; band * (0.5f + 0.5f * sin(TAU * 3.3f * t + sin(TAU * 0.5f * t) * 3f)) * 1.5f * sin(PI.toFloat() * p) }
                "obturador" -> (w * exp(-t * 60f) + (if (t > 0.1f) w * exp(-(t - 0.1f) * 70f) else 0f)) * 0.8f
                "golpe_comico" -> sin(TAU * (520f - 380f * p) * t) * exp(-t * 7f)
                "suspiro_ambiente" -> { lp += (w - lp) * 0.04f; lp * sin(PI.toFloat() * p) * 2f }
                // Motor que pasa: armónicos graves con subida de régimen + ruido de rodadura.
                "motor" -> {
                    lp += (w - lp) * 0.03f
                    val f = 62f + 30f * p
                    val env = sin(PI.toFloat() * p).pow(1.3f)
                    (0.5f * sin(TAU * f * t) + 0.3f * sin(TAU * f * 2f * t) + 0.15f * sin(TAU * f * 3f * t + 0.5f) + lp * 2.5f) * env
                }
                // Frenada: chirrido de neumático (banda estrecha con vibrato) + soplido del freno.
                "frenada" -> {
                    lp += (w - lp) * 0.3f; lp2 += (lp - lp2) * 0.3f
                    val squeal = sin(TAU * (1850f + 120f * sin(TAU * 7f * t) - 300f * p) * t) * (lp - lp2) * 6f
                    val env = min(1f, t / 0.04f) * exp(-t * 2.6f)
                    (squeal * 0.6f + sin(TAU * (1850f - 300f * p) * t) * 0.18f + lp2 * 0.6f) * env
                }
                // Señal digital: dos notas cortas ascendentes (dato enviado/recibido).
                "senal" -> {
                    val a = if (t < 0.09f) sin(TAU * 1320f * t) * exp(-t * 28f) else 0f
                    val d = t - 0.11f
                    a + (if (d > 0f) sin(TAU * 1760f * d) * exp(-d * 18f) + 0.3f * sin(TAU * 3520f * d) * exp(-d * 30f) else 0f)
                }
                // Datos: ráfaga de pitidos cortos deterministas (subida de datos).
                "datos" -> {
                    val k = (t / 0.11f).toInt(); val lt = t - k * 0.11f
                    val f = floatArrayOf(1568f, 2093f, 1760f, 2349f, 1976f, 2637f, 2093f, 2794f)[k % 8]
                    if (lt < 0.06f) sin(TAU * f * t) * exp(-lt * 40f) * (1f - p * 0.6f) else 0f
                }
                // Cierre: acorde mayor que crece y se resuelve con una campana (final intencionado).
                "cierre" -> {
                    var c = 0f
                    for ((k, n) in floatArrayOf(60f, 64f, 67f, 72f).withIndex()) c += sin(TAU * midi(n) * t + k) * 0.22f
                    val swell = min(1f, t / 0.5f) * exp(-max(0f, t - 0.5f) * 1.6f)
                    val bell = sin(TAU * midi(84f) * t) * exp(-t * 3f) * 0.35f + sin(TAU * midi(91f) * t) * exp(-t * 5f) * 0.15f
                    c * swell + bell
                }
                else -> 0f
            }
        }
        Soundtrack.normalize(out, 0.8f)
        return Pcm(RATE, out)
    }

    /**
     * Música de documental de naturaleza: cuerdas cálidas (pad lento) en una progresión menor y
     * un motivo de pizzicato discreto (la seriedad «exagerada» del género). [silences] = tramos
     * (inicio, fin) en que la música calla (silencio antes del remate).
     */
    fun music(style: String, seconds: Float, seed: Int, silences: List<Pair<Float, Float>> = emptyList()): Pcm {
        val pcm = if (style != "documental") Soundtrack.bed(style, seconds, seed) else documentary(seconds, seed)
        if (silences.isEmpty()) return pcm
        val d = pcm.data
        for (i in d.indices) {
            val t = i.toFloat() / RATE
            var g = 1f
            for ((a, b) in silences) {
                // baja en 0,25 s, silencio, vuelve en 0,8 s
                g = min(g, when {
                    t < a - 0.25f || t > b + 0.8f -> 1f
                    t < a -> (a - t) / 0.25f
                    t <= b -> 0f
                    else -> (t - b) / 0.8f
                })
            }
            d[i] *= g
        }
        return pcm
    }

    private fun documentary(seconds: Float, seed: Int): Pcm {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        val bar = 3.2f
        // Re menor: i – VI – III – VII
        val roots = floatArrayOf(50f, 46f, 53f, 48f)
        val chords = listOf(floatArrayOf(0f, 3f, 7f, 12f), floatArrayOf(0f, 4f, 7f, 12f), floatArrayOf(0f, 4f, 7f, 11f), floatArrayOf(0f, 4f, 7f, 12f))
        val pizz = floatArrayOf(0f, 7f, 12f, 7f, 3f, 7f, 10f, 7f)
        val r = SeededRandom(seed.toLong() + 404)
        var lpS = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val b = (t / bar).toInt()
            val inBar = t - b * bar
            val root = roots[b % roots.size]; val ch = chords[b % chords.size]
            val env = min(1f, inBar / 1.1f) * min(1f, (bar - inBar) / 0.7f + 0.35f).coerceAtMost(1f)
            var s = 0f
            for ((k, iv) in ch.withIndex()) {
                val f = midi(root + 12f + iv)
                // "cuerda": suma de armónicos con vibrato lento
                val vib = 1f + 0.003f * sin(TAU * 5.2f * t + k)
                for (h in 1..4) s += sin(TAU * f * h * vib * t + k * 0.7f) / (h * h * 1.6f) / ch.size
            }
            lpS += (s - lpS) * 0.25f
            var v = lpS * env * 0.7f
            v += 0.28f * sin(TAU * midi(root - 12f) * t) * env
            // pizzicato (corcheas suaves, a partir del 2.º compás)
            if (t > bar) {
                val step = bar / 8f
                val ni = (t / step).toInt(); val nt = t - ni * step
                val note = root + 12f + pizz[ni % pizz.size]
                v += 0.2f * exp(-nt * 18f) * (sin(TAU * midi(note) * t) + 0.3f * sin(TAU * midi(note) * 2f * t))
            }
            // timbal suave al inicio de cada 2 compases
            val tb = t % (bar * 2)
            if (tb < 0.8f) v += 0.22f * sin(TAU * 58f * tb) * exp(-tb * 5f)
            out[i] = tanh(v * 1.2f)
        }
        val fade = min(n / 2, RATE * 2)
        for (i in 0 until fade) { val g = i.toFloat() / fade; out[i] *= g }
        val fo = min(n / 2, RATE)
        for (i in 0 until fo) out[n - 1 - i] *= i.toFloat() / fo
        Soundtrack.normalize(out, 0.5f)
        return Pcm(RATE, out)
    }
}
