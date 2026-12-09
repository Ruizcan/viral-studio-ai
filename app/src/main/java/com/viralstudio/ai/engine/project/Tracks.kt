package com.viralstudio.ai.engine.project

import com.viralstudio.ai.core.timeline.Easing
import com.viralstudio.ai.core.timeline.SpringConfig
import com.viralstudio.ai.core.timeline.spring
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull

/** Curvas de animación por nombre (las que acepta el JSON). */
object EasingNames {
    private val springFn: (Float) -> Float = { t -> spring(t * 30f, 30, SpringConfig(damping = 12f, stiffness = 120f)) }
    private val outBack: (Float) -> Float = { t ->
        val c1 = 1.70158f; val c3 = c1 + 1f
        val u = t - 1f
        1f + c3 * u * u * u + c1 * u * u
    }
    private val inCubic: (Float) -> Float = { it * it * it }
    private val step: (Float) -> Float = { if (it < 1f) 0f else 1f }

    val all: Map<String, (Float) -> Float> = mapOf(
        "linear" to Easing.linear,
        "inQuad" to Easing.inQuad,
        "outQuad" to Easing.outQuad,
        "inCubic" to inCubic,
        "outCubic" to Easing.outCubic,
        "inOutCubic" to Easing.inOutCubic,
        "inOutSine" to Easing.inOutSine,
        "outExpo" to Easing.outExpo,
        "cinematic" to Easing.cinematic,
        "outBack" to outBack,
        "spring" to springFn,
        "step" to step,
    )

    fun isValid(name: String) = name in all
    fun of(name: String): (Float) -> Float = all[name] ?: Easing.inOutCubic
}

/** Valor de keyframe: número o vector. */
fun JsonElement.toFloats(): FloatArray? {
    return when (this) {
        is JsonPrimitive -> floatOrNull?.let { floatArrayOf(it) }
        is JsonArray -> {
            val out = FloatArray(size)
            for (i in indices) {
                val p = this[i] as? JsonPrimitive ?: return null
                out[i] = p.floatOrNull ?: return null
            }
            out
        }
        else -> null
    }
}

/** Pista de keyframes precompilada (tiempos crecientes, valores de igual dimensión). */
class Track(val times: FloatArray, val values: Array<FloatArray>, val easings: Array<(Float) -> Float>, val loop: Boolean) {
    val dim: Int = values.firstOrNull()?.size ?: 0

    fun sample(time: Float, out: FloatArray = FloatArray(dim)): FloatArray {
        val n = times.size
        var t = time
        if (loop && n > 1 && times[n - 1] > times[0]) {
            val period = times[n - 1] - times[0]
            t = times[0] + ((t - times[0]) % period + period) % period
        }
        if (n == 1 || t <= times[0]) { values[0].copyInto(out); return out }
        if (t >= times[n - 1]) { values[n - 1].copyInto(out); return out }
        var i = 0
        while (i < n - 2 && t > times[i + 1]) i++
        val span = times[i + 1] - times[i]
        val u = if (span <= 0f) 1f else easings[i]((t - times[i]) / span)
        val a = values[i]; val b = values[i + 1]
        for (k in 0 until dim) out[k] = a[k] + (b[k] - a[k]) * u
        return out
    }

    companion object {
        fun from(spec: AnimationSpec): Track? {
            val keys = spec.keyframes.sortedBy { it.t }
            if (keys.isEmpty()) return null
            val vals = keys.map { it.v.toFloats() ?: return null }
            val dim = vals[0].size
            if (vals.any { it.size != dim }) return null
            return Track(
                FloatArray(keys.size) { keys[it].t },
                vals.toTypedArray(),
                Array(keys.size) { EasingNames.of(keys[it].easing) },
                spec.loop,
            )
        }
    }
}
