package com.viralstudio.ai.engine.project

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Operaciones de matrices 4x4 (column-major) y cuaterniones sobre FloatArray, sin
 * asignaciones innecesarias: el evaluador las usa miles de veces por frame.
 */
object M4 {
    fun identity(): FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)

    fun mul(a: FloatArray, b: FloatArray, out: FloatArray = FloatArray(16)): FloatArray {
        val r = if (out === a || out === b) FloatArray(16) else out
        for (c in 0 until 4) for (row in 0 until 4) {
            r[c * 4 + row] = a[row] * b[c * 4] + a[4 + row] * b[c * 4 + 1] + a[8 + row] * b[c * 4 + 2] + a[12 + row] * b[c * 4 + 3]
        }
        if (r !== out) r.copyInto(out)
        return out
    }

    /** Traslación · rotación (cuaternión x,y,z,w) · escala. */
    fun trs(t: FloatArray, q: FloatArray, s: FloatArray, out: FloatArray = FloatArray(16)): FloatArray {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        out[0] = (1 - 2 * (yy + zz)) * s[0]; out[1] = 2 * (xy + wz) * s[0]; out[2] = 2 * (xz - wy) * s[0]; out[3] = 0f
        out[4] = 2 * (xy - wz) * s[1]; out[5] = (1 - 2 * (xx + zz)) * s[1]; out[6] = 2 * (yz + wx) * s[1]; out[7] = 0f
        out[8] = 2 * (xz + wy) * s[2]; out[9] = 2 * (yz - wx) * s[2]; out[10] = (1 - 2 * (xx + yy)) * s[2]; out[11] = 0f
        out[12] = t[0]; out[13] = t[1]; out[14] = t[2]; out[15] = 1f
        return out
    }

    fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(Math.toRadians(fovYDeg / 2.0)).toFloat()
        val r = FloatArray(16)
        r[0] = f / aspect; r[5] = f
        r[10] = (far + near) / (near - far); r[11] = -1f
        r[14] = 2f * far * near / (near - far)
        return r
    }

    fun ortho(l: Float, r: Float, b: Float, t: Float, n: Float, f: Float): FloatArray {
        val m = identity()
        m[0] = 2f / (r - l); m[5] = 2f / (t - b); m[10] = -2f / (f - n)
        m[12] = -(r + l) / (r - l); m[13] = -(t + b) / (t - b); m[14] = -(f + n) / (f - n)
        return m
    }

    fun lookAt(eye: FloatArray, target: FloatArray, up: FloatArray): FloatArray {
        var fx = target[0] - eye[0]; var fy = target[1] - eye[1]; var fz = target[2] - eye[2]
        val fl = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6f)
        fx /= fl; fy /= fl; fz /= fl
        var ux = up[0]; var uy = up[1]; var uz = up[2]
        // Si la dirección de vista es paralela a "up", se usa otro eje.
        if (abs(fx * ux + fy * uy + fz * uz) > 0.999f) { ux = 0f; uy = 0f; uz = 1f }
        var sx = fy * uz - fz * uy; var sy = fz * ux - fx * uz; var sz = fx * uy - fy * ux
        val sl = sqrt(sx * sx + sy * sy + sz * sz)
        sx /= sl; sy /= sl; sz /= sl
        val vx = sy * fz - sz * fy; val vy = sz * fx - sx * fz; val vz = sx * fy - sy * fx
        val m = identity()
        m[0] = sx; m[4] = sy; m[8] = sz
        m[1] = vx; m[5] = vy; m[9] = vz
        m[2] = -fx; m[6] = -fy; m[10] = -fz
        m[12] = -(sx * eye[0] + sy * eye[1] + sz * eye[2])
        m[13] = -(vx * eye[0] + vy * eye[1] + vz * eye[2])
        m[14] = fx * eye[0] + fy * eye[1] + fz * eye[2]
        return m
    }

    fun transformPoint(m: FloatArray, x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14],
        m[3] * x + m[7] * y + m[11] * z + m[15],
    )

    fun invert(m: FloatArray): FloatArray {
        val inv = FloatArray(16)
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]
        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]
        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]
        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]
        var det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (abs(det) < 1e-12f) return identity()
        det = 1f / det
        for (i in 0 until 16) inv[i] *= det
        return inv
    }

    /** Matriz normal 3x3 (inversa transpuesta de la parte lineal). */
    fun normalMatrix(m: FloatArray): FloatArray {
        val a = m[0]; val b = m[4]; val c = m[8]
        val d = m[1]; val e = m[5]; val f = m[9]
        val g = m[2]; val h = m[6]; val i = m[10]
        val A = e * i - f * h; val B = -(d * i - f * g); val C = d * h - e * g
        val det = a * A + b * B + c * C
        val inv = if (abs(det) < 1e-12f) 0f else 1f / det
        // (M^-1)^T, column-major
        return floatArrayOf(
            A * inv, (-(b * i - c * h)) * inv, (b * f - c * e) * inv,
            B * inv, (a * i - c * g) * inv, (-(a * f - c * d)) * inv,
            C * inv, (-(a * h - b * g)) * inv, (a * e - b * d) * inv,
        )
    }

    /** Escala máxima de los ejes (para radios de bounding sphere). */
    fun maxScale(m: FloatArray): Float {
        val sx = sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        val sy = sqrt(m[4] * m[4] + m[5] * m[5] + m[6] * m[6])
        val sz = sqrt(m[8] * m[8] + m[9] * m[9] + m[10] * m[10])
        return maxOf(sx, sy, sz)
    }
}

object Quat {
    fun identity() = floatArrayOf(0f, 0f, 0f, 1f)

    /** Euler en grados, orden de aplicación X, luego Y, luego Z (R = Rz·Ry·Rx). */
    fun fromEulerDeg(x: Float, y: Float, z: Float): FloatArray {
        val hx = Math.toRadians(x.toDouble()) / 2; val hy = Math.toRadians(y.toDouble()) / 2; val hz = Math.toRadians(z.toDouble()) / 2
        val cx = cos(hx); val sx = sin(hx); val cy = cos(hy); val sy = sin(hy); val cz = cos(hz); val sz = sin(hz)
        return floatArrayOf(
            (sx * cy * cz - cx * sy * sz).toFloat(),
            (cx * sy * cz + sx * cy * sz).toFloat(),
            (cx * cy * sz - sx * sy * cz).toFloat(),
            (cx * cy * cz + sx * sy * sz).toFloat(),
        )
    }

    fun slerp(a: FloatArray, b: FloatArray, t: Float): FloatArray {
        var bx = b[0]; var by = b[1]; var bz = b[2]; var bw = b[3]
        var cos = a[0] * bx + a[1] * by + a[2] * bz + a[3] * bw
        if (cos < 0f) { cos = -cos; bx = -bx; by = -by; bz = -bz; bw = -bw }
        val k0: Float
        val k1: Float
        if (cos > 0.9995f) {
            k0 = 1f - t; k1 = t
        } else {
            val th = acos(cos.coerceIn(-1f, 1f))
            val s = sin(th)
            k0 = sin((1f - t) * th) / s; k1 = sin(t * th) / s
        }
        val r = floatArrayOf(a[0] * k0 + bx * k1, a[1] * k0 + by * k1, a[2] * k0 + bz * k1, a[3] * k0 + bw * k1)
        return normalize(r)
    }

    fun normalize(q: FloatArray): FloatArray {
        val l = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        if (l < 1e-8f) return identity()
        return floatArrayOf(q[0] / l, q[1] / l, q[2] / l, q[3] / l)
    }
}

/** Color lineal-sRGB (0..1) con alfa. */
data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
    fun rgb() = floatArrayOf(r, g, b)
    fun scaled(k: Float) = Rgba(r * k, g * k, b * k, a)
    fun lerp(o: Rgba, t: Float) = Rgba(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t, a + (o.a - a) * t)

    companion object {
        val WHITE = Rgba(1f, 1f, 1f)
        val BLACK = Rgba(0f, 0f, 0f)
        private val HEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8}|[0-9a-fA-F]{3})$")

        fun isValid(s: String?): Boolean = s != null && HEX.matches(s)

        /** "#RRGGBB", "#RRGGBBAA" o "#RGB". Lanza IllegalArgumentException si no es válido. */
        fun parse(s: String): Rgba {
            require(HEX.matches(s)) { "Color inválido '$s' (usa #RRGGBB o #RRGGBBAA)" }
            val h = s.substring(1)
            val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h
            val v = full.chunked(2).map { it.toInt(16) / 255f }
            return Rgba(v[0], v[1], v[2], if (v.size > 3) v[3] else 1f)
        }

        fun parseOr(s: String?, def: Rgba): Rgba = if (s != null && isValid(s)) parse(s) else def
    }
}
