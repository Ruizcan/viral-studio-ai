package com.viralstudio.ai.core

import com.viralstudio.ai.core.math.Mat4
import com.viralstudio.ai.core.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mat4Test {
    @Test fun identityMultiply() {
        val r = Mat4.rotationY(0.7f)
        val p = r * Mat4.identity()
        for (i in 0 until 16) assertEquals(r.m[i], p.m[i], 1e-6f)
    }

    @Test fun lookAtPutsTargetInFrontOfCamera() {
        val eye = Vec3(3f, 2f, 5f)
        val view = Mat4.lookAt(eye, Vec3.ZERO, Vec3.UP)
        val p = view.transformPoint(Vec3.ZERO)
        assertEquals(0f, p[0], 1e-4f)
        assertEquals(0f, p[1], 1e-4f)
        assertEquals(-eye.length(), p[2], 1e-4f)
    }

    @Test fun perspectiveProjectsCenterToOrigin() {
        val vp = Mat4.perspective(40f, 9f / 16f, 0.1f, 100f) * Mat4.lookAt(Vec3(0f, 0f, 5f), Vec3.ZERO, Vec3.UP)
        val c = vp.transformPoint(Vec3.ZERO)
        assertEquals(0f, c[0] / c[3], 1e-5f)
        assertEquals(0f, c[1] / c[3], 1e-5f)
        val z = c[2] / c[3]
        assertTrue(z > -1f && z < 1f)
    }

    @Test fun rotationsAreOrthonormal() {
        listOf(Mat4.rotationX(0.3f), Mat4.rotationY(1.1f), Mat4.rotationZ(-2f)).forEach { r ->
            val n = r.upper3x3()
            for (c in 0 until 3) {
                val len = n[c * 3] * n[c * 3] + n[c * 3 + 1] * n[c * 3 + 1] + n[c * 3 + 2] * n[c * 3 + 2]
                assertEquals(1f, len, 1e-5f)
            }
        }
    }

    @Test fun rotationYTurnsZIntoX() {
        val p = Mat4.rotationY((Math.PI / 2).toFloat()).transformPoint(Vec3(0f, 0f, 1f))
        assertEquals(1f, p[0], 1e-5f)
        assertEquals(0f, p[2], 1e-5f)
    }
}
