package com.viralstudio.ai.core.timeline

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Configuración de un video, equivalente a `<Composition>` / `useVideoConfig()` de Remotion.
 * Todo el tiempo se expresa en frames: un frame es la unidad de verdad del motor.
 */
@Serializable
data class VideoConfig(
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    val durationInFrames: Int = 300,
) {
    init {
        require(width > 0 && height > 0) { "Resolución inválida: ${width}x$height" }
        require(width % 2 == 0 && height % 2 == 0) { "El codificador H.264 requiere dimensiones pares" }
        require(fps in 1..120) { "FPS fuera de rango: $fps" }
        require(durationInFrames > 0) { "La duración debe ser positiva" }
    }

    val aspect: Float get() = width.toFloat() / height.toFloat()
    val durationSeconds: Float get() = durationInFrames.toFloat() / fps

    fun secondsToFrames(seconds: Float): Int = Math.round(seconds * fps)

    /** Marca de tiempo de presentación en microsegundos para el frame indicado. */
    fun presentationTimeUs(frame: Int): Long = frame.toLong() * 1_000_000L / fps

    companion object {
        /** Formato vertical de TikTok: 1080 × 1920 a 30 FPS. */
        fun tiktok(durationSeconds: Int): VideoConfig =
            VideoConfig(1080, 1920, 30, durationSeconds * 30)
    }
}

enum class Extrapolate { CLAMP, EXTEND, IDENTITY }

/**
 * Port de `interpolate()` de Remotion: mapea [input] desde [inputRange] a [outputRange]
 * con easing por segmento. Los rangos deben tener la misma longitud (>= 2) y
 * [inputRange] debe ser estrictamente creciente.
 */
fun interpolate(
    input: Float,
    inputRange: FloatArray,
    outputRange: FloatArray,
    easing: (Float) -> Float = Easing.linear,
    extrapolateLeft: Extrapolate = Extrapolate.CLAMP,
    extrapolateRight: Extrapolate = Extrapolate.CLAMP,
): Float {
    require(inputRange.size == outputRange.size) { "inputRange y outputRange deben tener el mismo tamaño" }
    require(inputRange.size >= 2) { "Se necesitan al menos 2 puntos" }
    for (i in 1 until inputRange.size) {
        require(inputRange[i] > inputRange[i - 1]) { "inputRange debe ser estrictamente creciente" }
    }
    val last = inputRange.size - 1
    if (input < inputRange[0]) {
        when (extrapolateLeft) {
            Extrapolate.CLAMP -> return outputRange[0]
            Extrapolate.IDENTITY -> return input
            Extrapolate.EXTEND -> Unit
        }
    }
    if (input > inputRange[last]) {
        when (extrapolateRight) {
            Extrapolate.CLAMP -> return outputRange[last]
            Extrapolate.IDENTITY -> return input
            Extrapolate.EXTEND -> Unit
        }
    }
    var seg = 0
    while (seg < last - 1 && input > inputRange[seg + 1]) seg++
    val inMin = inputRange[seg]
    val inMax = inputRange[seg + 1]
    val outMin = outputRange[seg]
    val outMax = outputRange[seg + 1]
    var t = (input - inMin) / (inMax - inMin)
    // El easing sólo se aplica dentro del rango; fuera de él se extiende linealmente.
    if (t in 0f..1f) t = easing(t)
    return outMin + (outMax - outMin) * t
}

fun interpolate(input: Float, inputRange: Pair<Float, Float>, outputRange: Pair<Float, Float>, easing: (Float) -> Float = Easing.linear): Float =
    interpolate(input, floatArrayOf(inputRange.first, inputRange.second), floatArrayOf(outputRange.first, outputRange.second), easing)

/** Curvas de easing (equivalentes a `Easing` de Remotion / React Native). */
object Easing {
    val linear: (Float) -> Float = { it }
    val inQuad: (Float) -> Float = { it * it }
    val outQuad: (Float) -> Float = { 1f - (1f - it) * (1f - it) }
    val inOutCubic: (Float) -> Float = { t ->
        if (t < 0.5f) 4f * t * t * t else 1f - Math.pow((-2.0 * t + 2.0), 3.0).toFloat() / 2f
    }
    val outCubic: (Float) -> Float = { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
    val inOutSine: (Float) -> Float = { t -> (-(cos(Math.PI * t) - 1.0) / 2.0).toFloat() }
    val outExpo: (Float) -> Float = { t -> if (t >= 1f) 1f else 1f - Math.pow(2.0, -10.0 * t).toFloat() }

    /** Curva Bézier cúbica (como CSS `cubic-bezier`), resuelta con Newton-Raphson + bisección. */
    fun bezier(x1: Float, y1: Float, x2: Float, y2: Float): (Float) -> Float {
        require(x1 in 0f..1f && x2 in 0f..1f) { "x1 y x2 deben estar en [0,1]" }
        fun a(a1: Float, a2: Float) = 1f - 3f * a2 + 3f * a1
        fun b(a1: Float, a2: Float) = 3f * a2 - 6f * a1
        fun c(a1: Float) = 3f * a1
        fun calc(t: Float, a1: Float, a2: Float) = ((a(a1, a2) * t + b(a1, a2)) * t + c(a1)) * t
        fun slope(t: Float, a1: Float, a2: Float) = 3f * a(a1, a2) * t * t + 2f * b(a1, a2) * t + c(a1)
        return { x ->
            when {
                x <= 0f -> 0f
                x >= 1f -> 1f
                x1 == y1 && x2 == y2 -> x
                else -> {
                    var t = x
                    var ok = false
                    repeat(8) {
                        val s = slope(t, x1, x2)
                        if (abs(s) < 1e-6f) return@repeat
                        val err = calc(t, x1, x2) - x
                        if (abs(err) < 1e-6f) { ok = true; return@repeat }
                        t -= err / s
                    }
                    if (!ok || t !in 0f..1f) {
                        var lo = 0f
                        var hi = 1f
                        t = x
                        repeat(40) {
                            val v = calc(t, x1, x2)
                            if (abs(v - x) < 1e-6f) return@repeat
                            if (v < x) lo = t else hi = t
                            t = (lo + hi) / 2f
                        }
                    }
                    calc(t, y1, y2)
                }
            }
        }
    }

    fun byName(name: EasingName): (Float) -> Float = when (name) {
        EasingName.LINEAR -> linear
        EasingName.IN_QUAD -> inQuad
        EasingName.OUT_QUAD -> outQuad
        EasingName.IN_OUT_CUBIC -> inOutCubic
        EasingName.OUT_CUBIC -> outCubic
        EasingName.IN_OUT_SINE -> inOutSine
        EasingName.OUT_EXPO -> outExpo
        EasingName.CINEMATIC -> cinematic
    }

    /** Curva "cinematográfica": arranque suave y llegada muy amortiguada. */
    val cinematic: (Float) -> Float = bezier(0.45f, 0.05f, 0.15f, 1f)
}

@Serializable
enum class EasingName { LINEAR, IN_QUAD, OUT_QUAD, IN_OUT_CUBIC, OUT_CUBIC, IN_OUT_SINE, OUT_EXPO, CINEMATIC }

@Serializable
data class SpringConfig(
    val damping: Float = 10f,
    val mass: Float = 1f,
    val stiffness: Float = 100f,
)

/**
 * Port analítico de `spring()` de Remotion: oscilador armónico amortiguado que parte de
 * [from] en reposo y converge a [to]. Determinista: depende sólo del frame.
 */
fun spring(
    frame: Float,
    fps: Int,
    config: SpringConfig = SpringConfig(),
    from: Float = 0f,
    to: Float = 1f,
): Float {
    if (frame <= 0f) return from
    val t = frame / fps
    val k = config.stiffness.toDouble()
    val m = config.mass.toDouble()
    val c = config.damping.toDouble()
    val w0 = sqrt(k / m)
    val zeta = c / (2.0 * sqrt(k * m))
    // x(t): desplazamiento respecto al objetivo, normalizado (x(0) = 1, v(0) = 0)
    val x = when {
        zeta < 1.0 -> {
            val wd = w0 * sqrt(1.0 - zeta * zeta)
            exp(-zeta * w0 * t) * (cos(wd * t) + (zeta * w0 / wd) * sin(wd * t))
        }
        zeta == 1.0 -> exp(-w0 * t) * (1.0 + w0 * t)
        else -> {
            val s = sqrt(zeta * zeta - 1.0)
            val r1 = -w0 * (zeta - s)
            val r2 = -w0 * (zeta + s)
            // x(0)=1, x'(0)=0
            val a = r2 / (r2 - r1)
            val b = -r1 / (r2 - r1)
            a * exp(r1 * t) + b * exp(r2 * t)
        }
    }
    return (to + (from - to) * x).toFloat()
}

/**
 * Equivalente a `<Sequence from durationInFrames>`: ventana temporal de un elemento.
 */
@Serializable
data class Sequence(val from: Int, val durationInFrames: Int) {
    init {
        require(durationInFrames > 0) { "La secuencia debe durar al menos 1 frame" }
    }

    val endExclusive: Int get() = from + durationInFrames
    fun isActive(frame: Int): Boolean = frame >= from && frame < endExclusive
    fun localFrame(frame: Int): Int = frame - from

    /** Progreso lineal 0..1 dentro de la secuencia (limitado). */
    fun progress(frame: Float): Float =
        ((frame - from) / durationInFrames.toFloat()).coerceIn(0f, 1f)
}

/**
 * PRNG determinista (mulberry32). Igual que `random(seed)` en Remotion: nunca usar
 * Math.random() dentro de un render, o cada exportación sería distinta.
 */
class SeededRandom(seed: Long) {
    private var state: Int = (seed xor (seed ushr 32)).toInt() xor 0x6D2B79F5

    fun nextInt(): Int {
        state += 0x6D2B79F5
        var z = state
        z = (z xor (z ushr 15)) * (z or 1)
        z = z xor (z + (z xor (z ushr 7)) * (z or 61))
        return z xor (z ushr 14)
    }

    /** Uniforme en [0, 1). */
    fun nextFloat(): Float = ((nextInt().toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0).toFloat()

    fun range(min: Float, max: Float): Float = min + (max - min) * nextFloat()
}
