package com.viralstudio.ai.engine

import com.viralstudio.ai.engine.scene.Geometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class GeometryTest {
    @Test fun sphereIsUnitAndIndicesValid() {
        val m = Geometry.uvSphere(64, 32)
        assertEquals(65 * 33, m.vertexCount)
        for (i in 0 until m.vertexCount) {
            val o = i * 5
            val l = sqrt(m.vertices[o] * m.vertices[o] + m.vertices[o + 1] * m.vertices[o + 1] + m.vertices[o + 2] * m.vertices[o + 2])
            assertEquals(1f, l, 1e-4f)
        }
        val idx = m.indices!!
        assertEquals(64 * 32 * 6, idx.size)
        idx.forEach { assertTrue(it.toInt() and 0xFFFF < m.vertexCount) }
    }

    @Test fun sphereTrianglesFaceOutward() {
        // Las caras frontales (CCW) deben apuntar hacia fuera: el renderer culla GL_BACK en el planeta.
        val m = Geometry.uvSphere(32, 16)
        val v = m.vertices
        val idx = m.indices!!
        var outward = 0
        var total = 0
        for (t in idx.indices step 3) {
            fun p(k: Int) = (idx[t + k].toInt() and 0xFFFF) * 5
            val a = p(0); val b = p(1); val c = p(2)
            val e1 = floatArrayOf(v[b] - v[a], v[b + 1] - v[a + 1], v[b + 2] - v[a + 2])
            val e2 = floatArrayOf(v[c] - v[a], v[c + 1] - v[a + 1], v[c + 2] - v[a + 2])
            val n = floatArrayOf(e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0])
            val area = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (area < 1e-7f) continue // triángulos degenerados en los polos
            total++
            val cx = v[a] + v[b] + v[c]; val cy = v[a + 1] + v[b + 1] + v[c + 1]; val cz = v[a + 2] + v[b + 2] + v[c + 2]
            if (n[0] * cx + n[1] * cy + n[2] * cz > 0f) outward++
        }
        assertEquals(total, outward)
    }

    @Test fun starfieldOnSphere() {
        val s = Geometry.starfield(500, 80f, 3)
        assertEquals(500, s.vertexCount)
        for (i in 0 until 500) {
            val o = i * 6
            val l = sqrt(s.vertices[o] * s.vertices[o] + s.vertices[o + 1] * s.vertices[o + 1] + s.vertices[o + 2] * s.vertices[o + 2])
            assertEquals(80f, l, 1e-2f)
            assertTrue(s.vertices[o + 3] in 0.25f..1f)
        }
    }

    @Test fun particleRingWithinRadii() {
        val r = Geometry.particleRing(2000, 1.5f, 2.5f, 0.1f, 0.4f, 9)
        assertEquals(2000, r.vertexCount)
        for (i in 0 until 2000) {
            val o = i * 6
            assertTrue(r.vertices[o] in 1.5f..2.5f)
            assertTrue(kotlin.math.abs(r.vertices[o + 3]) <= 0.1f)
            assertTrue(r.vertices[o + 2] > 0f)
        }
    }

    @Test fun geometryIsDeterministic() {
        val a = Geometry.particleRing(100, 1f, 2f, 0.1f, 0.5f, 77).vertices
        val b = Geometry.particleRing(100, 1f, 2f, 0.1f, 0.5f, 77).vertices
        assertTrue(a.contentEquals(b))
    }
}
