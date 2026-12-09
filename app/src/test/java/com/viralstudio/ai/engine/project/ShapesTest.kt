package com.viralstudio.ai.engine.project

import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.mesh.Shapes
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapesTest {

    /** Normal geométrica de cada triángulo coherente con la normal de vértice (sentido antihorario). */
    private fun assertWinding(name: String, m: Mesh) {
        val v = m.vertices; val s = m.stride
        var agree = 0; var total = 0
        for (i in m.indices.indices step 3) {
            val a = m.indices[i]; val b = m.indices[i + 1]; val c = m.indices[i + 2]
            assertTrue("$name índice fuera de rango", maxOf(a, b, c) < m.vertexCount)
            val ab = floatArrayOf(v[b * s] - v[a * s], v[b * s + 1] - v[a * s + 1], v[b * s + 2] - v[a * s + 2])
            val ac = floatArrayOf(v[c * s] - v[a * s], v[c * s + 1] - v[a * s + 1], v[c * s + 2] - v[a * s + 2])
            val n = floatArrayOf(ab[1] * ac[2] - ab[2] * ac[1], ab[2] * ac[0] - ab[0] * ac[2], ab[0] * ac[1] - ab[1] * ac[0])
            val len = kotlin.math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (len < 1e-9f) continue
            val vn = floatArrayOf(v[a * s + 3] + v[b * s + 3] + v[c * s + 3], v[a * s + 4] + v[b * s + 4] + v[c * s + 4], v[a * s + 5] + v[b * s + 5] + v[c * s + 5])
            total++
            if (n[0] * vn[0] + n[1] * vn[1] + n[2] * vn[2] > 0f) agree++
        }
        assertTrue("$name: sólo $agree/$total triángulos con orientación correcta", total > 0 && agree >= total * 0.97)
    }

    @Test fun allShapesHaveConsistentWinding() {
        val specs = mapOf(
            "sphere" to GeometrySpec("sphere"), "box" to GeometrySpec("box"), "roundedBox" to GeometrySpec("roundedBox", cornerRadius = 0.2f),
            "cylinder" to GeometrySpec("cylinder"), "cone" to GeometrySpec("cone"), "capsule" to GeometrySpec("capsule"),
            "torus" to GeometrySpec("torus"), "plane" to GeometrySpec("plane", segments = 4), "disk" to GeometrySpec("disk"),
            "ring" to GeometrySpec("ring"), "lathe" to GeometrySpec("lathe", profile = listOf(listOf(0f, 1f), listOf(0.5f, 0.5f), listOf(0.6f, -0.5f), listOf(0f, -1f))),
            "tube" to GeometrySpec("tube", radius = 0.2f, path = listOf(listOf(0f, 0f, 0f), listOf(1f, 0.5f, 0f), listOf(2f, 0.5f, 0.5f), listOf(3f, 0f, 1f))),
            "helix" to GeometrySpec("helix"), "terrain" to GeometrySpec("terrain", width = 10f, depth = 10f, segments = 32),
            "rock" to GeometrySpec("rock"), "blob" to GeometrySpec("blob"),
        )
        assertTrue(specs.keys == Shapes.TYPES)
        for ((name, g) in specs) assertWinding(name, Shapes.build(g))
        assertWinding("flat cone", Shapes.build(GeometrySpec("cone", flat = true, segments = 9)))
    }

    @Test fun meshKeysAreDeterministicAndShared() {
        val g = GeometrySpec("sphere", radius = 2f)
        val k1 = MeshFactory.key(g, 1f)
        val k2 = MeshFactory.key(g.copy(), 1f)
        assertTrue(k1 == k2)
        assertTrue(MeshFactory.build(k1) === MeshFactory.build(k2))
        assertTrue(kotlin.math.abs(MeshFactory.build(k1).boundsRadius - 2f) < 1e-3f)
    }
}
