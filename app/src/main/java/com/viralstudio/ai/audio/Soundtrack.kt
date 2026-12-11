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
 * Banda sonora generada por síntesis (sin muestras de terceros, sin licencias): un fondo
 * musical por género y efectos cortos para transiciones y rótulos. Determinista por semilla.
 */
object Soundtrack {
    const val RATE = 44100

    /** Estilos de fondo disponibles (catálogo para el compilador). */
    val BEDS = listOf("misterio", "terror", "curiosidad", "calido", "humor", "medico", "ninguno")
    val SFX = listOf("whoosh", "pop", "impacto", "latido", "campanita")

    private fun midi(n: Float) = 440f * 2f.pow((n - 69f) / 12f)

    /** Fondo musical de [seconds] segundos. */
    fun bed(style: String, seconds: Float, seed: Int): Pcm {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        if (style == "ninguno") return Pcm(RATE, out)
        val r = SeededRandom(seed.toLong() * 7919 + style.hashCode())
        // Progresiones (raíces MIDI) y acordes por estilo
        val (roots, chord, bar, bright) = when (style) {
            "terror" -> Quad(listOf(38f, 39f, 38f, 44f), listOf(0f, 3f, 6f), 6f, 0.15f)
            "misterio" -> Quad(listOf(45f, 41f, 43f, 40f), listOf(0f, 3f, 7f, 10f), 4f, 0.35f)
            "humor" -> Quad(listOf(48f, 53f, 55f, 48f), listOf(0f, 4f, 7f), 2f, 0.9f)
            "calido" -> Quad(listOf(48f, 45f, 41f, 43f), listOf(0f, 4f, 7f, 11f), 4f, 0.5f)
            "medico" -> Quad(listOf(50f, 47f, 43f, 45f), listOf(0f, 4f, 7f, 14f), 4f, 0.45f)
            else -> Quad(listOf(48f, 43f, 45f, 41f), listOf(0f, 4f, 7f, 12f), 3f, 0.6f)
        }
        val dt = 1f / RATE
        var lp = 0f
        for (i in 0 until n) {
            val t = i * dt
            val barIdx = (t / bar).toInt()
            val root = roots[barIdx % roots.size]
            val inBar = t - barIdx * bar
            // envolvente de pad (ataque lento, solape entre compases)
            val env = min(1f, inBar / 0.9f) * min(1f, (bar - inBar) / 0.6f + 0.25f).coerceAtMost(1f)
            var s = 0f
            for ((k, iv) in chord.withIndex()) {
                val f = midi(root + 12f + iv)
                val det = 1f + 0.0025f * (k - 1)
                s += (sin(2f * PI.toFloat() * f * det * t) + 0.3f * sin(2f * PI.toFloat() * f * 2f * t) * bright) / chord.size
            }
            s *= env * 0.55f
            // bajo
            s += 0.35f * sin(2f * PI.toFloat() * midi(root) * t) * env
            // arpegio (estilos luminosos)
            if (style == "curiosidad" || style == "humor" || style == "medico") {
                val step = if (style == "humor") 0.25f else 0.5f
                val ni = (t / step).toInt()
                val nt = t - ni * step
                val note = root + 24f + chord[ni % chord.size]
                val a = exp(-nt * (if (style == "humor") 14f else 6f))
                s += 0.22f * a * sin(2f * PI.toFloat() * midi(note) * t) * (if (style == "humor") 1.2f else 0.8f)
            }
            if (style == "terror") {
                // viento: ruido filtrado con oscilación lenta
                val noise = r.range(-1f, 1f)
                lp += (noise - lp) * 0.02f
                s += lp * (0.6f + 0.4f * sin(t * 0.37f)) * 0.9f
                // golpe grave cada ~8 s
                val hit = t % 8.3f
                if (hit < 1.5f) s += 0.7f * sin(2f * PI.toFloat() * 42f * hit) * exp(-hit * 3f)
            }
            out[i] = s
        }
        // fundidos de entrada y salida
        val fade = min(n / 2, RATE)
        for (i in 0 until fade) { val g = i.toFloat() / fade; out[i] *= g; out[n - 1 - i] *= g }
        normalize(out, 0.5f)
        return Pcm(RATE, out)
    }

    /** Efecto corto. */
    fun sfx(name: String, seed: Int): Pcm {
        val r = SeededRandom(seed.toLong() + name.hashCode())
        val len = when (name) { "whoosh" -> 0.55f; "pop" -> 0.12f; "impacto" -> 1.1f; "latido" -> 0.7f; else -> 0.8f }
        val n = (len * RATE).toInt()
        val out = FloatArray(n)
        var lp = 0f; var lp2 = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            val p = t / len
            out[i] = when (name) {
                "whoosh" -> {
                    val noise = r.range(-1f, 1f)
                    val cut = 0.02f + 0.25f * sin(PI.toFloat() * p)
                    lp += (noise - lp) * cut; lp2 += (lp - lp2) * cut
                    lp2 * sin(PI.toFloat() * p).pow(2) * 2.2f
                }
                "pop" -> sin(2f * PI.toFloat() * (900f - 500f * p) * t) * exp(-t * 40f)
                "impacto" -> (sin(2f * PI.toFloat() * (70f - 30f * p) * t) * exp(-t * 4f) + r.range(-1f, 1f) * exp(-t * 30f) * 0.5f)
                "latido" -> { val b = if (t < 0.35f) t else t - 0.3f; sin(2f * PI.toFloat() * 55f * b) * exp(-b * 18f) * (if (t < 0.35f) 1f else 0.7f) }
                else -> sin(2f * PI.toFloat() * 1568f * t) * exp(-t * 6f) * 0.6f + sin(2f * PI.toFloat() * 2349f * t) * exp(-t * 8f) * 0.3f
            }
        }
        normalize(out, 0.8f)
        return Pcm(RATE, out)
    }

    fun normalize(d: FloatArray, peak: Float) {
        var m = 1e-6f
        for (v in d) m = max(m, abs(v))
        val k = peak / m
        for (i in d.indices) d[i] *= k
    }

    private data class Quad(val a: List<Float>, val b: List<Float>, val c: Float, val d: Float)
}

/** Mezclador: voz + música con atenuación automática (ducking) + efectos, con limitador suave. */
class Mixer(val seconds: Float, val rate: Int = Soundtrack.RATE) {
    private val voice = FloatArray((seconds * rate).toInt() + 1)
    private val music = FloatArray(voice.size)
    private val fx = FloatArray(voice.size)

    fun addVoice(p: Pcm, at: Float, gain: Float = 1f) = add(voice, p, at, gain)
    fun addFx(p: Pcm, at: Float, gain: Float = 0.5f) = add(fx, p, at, gain)
    fun setMusic(p: Pcm, gain: Float) = add(music, p, 0f, gain)
    /** Pista que se atenúa bajo la voz (música o ambiente) colocada en [at]. */
    fun addMusic(p: Pcm, at: Float, gain: Float) = add(music, p, at, gain)

    private fun add(dst: FloatArray, p0: Pcm, at: Float, gain: Float) {
        val p = p0.resample(rate)
        val o = (at * rate).toInt()
        for (i in p.data.indices) { val j = o + i; if (j in dst.indices) dst[j] += p.data[i] * gain }
    }

    /** Mezcla final: la música baja a ~35 % mientras hay voz (ataque 60 ms, liberación 400 ms). */
    fun mix(): Pcm {
        val out = FloatArray(voice.size)
        var envV = 0f
        var duck = 1f
        val att = 1f - exp(-1f / (0.06f * rate)); val rel = 1f - exp(-1f / (0.4f * rate))
        for (i in out.indices) {
            val a = abs(voice[i])
            envV += (a - envV) * (if (a > envV) 0.05f else 0.0005f)
            val target = if (envV > 0.02f) 0.35f else 1f
            duck += (target - duck) * (if (target < duck) att else rel)
            val s = voice[i] + music[i] * duck + fx[i]
            out[i] = tanh(s * 1.1f) * 0.95f
        }
        return Pcm(rate, out)
    }
}
