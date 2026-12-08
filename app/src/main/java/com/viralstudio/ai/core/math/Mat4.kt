package com.viralstudio.ai.core.math

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Matriz 4x4 en orden column-major (el formato que espera OpenGL ES en glUniformMatrix4fv).
 * Implementación en Kotlin puro para poder probarla en la JVM sin Android.
 */
class Mat4(val m: FloatArray = identityArray()) {
    init { require(m.size == 16) }

    operator fun get(col: Int, row: Int): Float = m[col * 4 + row]

    operator fun times(o: Mat4): Mat4 {
        val r = FloatArray(16)
        for (c in 0 until 4) for (rr in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += this[k, rr] * o[c, k]
            r[c * 4 + rr] = s
        }
        return Mat4(r)
    }

    fun transformPoint(v: Vec3): FloatArray {
        val out = FloatArray(4)
        for (r in 0 until 4) {
            out[r] = this[0, r] * v.x + this[1, r] * v.y + this[2, r] * v.z + this[3, r]
        }
        return out
    }

    /** Submatriz 3x3 superior izquierda (column-major), útil como matriz normal para rotaciones. */
    fun upper3x3(): FloatArray = floatArrayOf(
        m[0], m[1], m[2],
        m[4], m[5], m[6],
        m[8], m[9], m[10],
    )

    companion object {
        fun identityArray() = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        fun identity() = Mat4()

        fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): Mat4 {
            val f = 1f / tan(Math.toRadians(fovYDeg / 2.0)).toFloat()
            val r = FloatArray(16)
            r[0] = f / aspect
            r[5] = f
            r[10] = (far + near) / (near - far)
            r[11] = -1f
            r[14] = 2f * far * near / (near - far)
            return Mat4(r)
        }

        fun lookAt(eye: Vec3, target: Vec3, up: Vec3): Mat4 {
            val f = (target - eye).normalized()
            val s = (f cross up).normalized()
            val u = s cross f
            val r = identityArray()
            r[0] = s.x; r[4] = s.y; r[8] = s.z
            r[1] = u.x; r[5] = u.y; r[9] = u.z
            r[2] = -f.x; r[6] = -f.y; r[10] = -f.z
            r[12] = -(s dot eye)
            r[13] = -(u dot eye)
            r[14] = f dot eye
            return Mat4(r)
        }

        fun translation(t: Vec3) = Mat4(identityArray().also { it[12] = t.x; it[13] = t.y; it[14] = t.z })

        fun scale(s: Float) = Mat4(identityArray().also { it[0] = s; it[5] = s; it[10] = s })

        fun rotationY(rad: Float): Mat4 {
            val c = cos(rad); val s = sin(rad)
            return Mat4(floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, 0f, 0f, 0f, 1f))
        }

        fun rotationX(rad: Float): Mat4 {
            val c = cos(rad); val s = sin(rad)
            return Mat4(floatArrayOf(1f, 0f, 0f, 0f, 0f, c, s, 0f, 0f, -s, c, 0f, 0f, 0f, 0f, 1f))
        }

        fun rotationZ(rad: Float): Mat4 {
            val c = cos(rad); val s = sin(rad)
            return Mat4(floatArrayOf(c, s, 0f, 0f, -s, c, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
        }
    }
}
