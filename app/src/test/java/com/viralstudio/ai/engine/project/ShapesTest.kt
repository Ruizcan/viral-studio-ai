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
            "tissue" to GeometrySpec("tissue", width = 2f, height = 0.4f, depth = 1f, amplitude = 0.05f, amplitudeBottom = 0.08f, frequency = 3f, seedBottom = 7, segments = 40),
            "branch" to GeometrySpec("branch", radius = 0.1f, path = listOf(listOf(0f, -1f, 0f), listOf(0.1f, 0f, 0f), listOf(0f, 1f, 0.1f)), count = 3, levels = 2),
            "bundle" to GeometrySpec("bundle", width = 2f, radius = 0.3f, tube = 0.03f, count = 12, amplitude = 0.03f, frequency = 4f),
        )
        assertTrue(specs.keys == Shapes.TYPES)
        for ((name, g) in specs) assertWinding(name, Shapes.build(g))
        assertWinding("flat cone", Shapes.build(GeometrySpec("cone", flat = true, segments = 9)))
    }

    @Test fun anatomyShapesAreDeterministicAndBounded() {
        val t = GeometrySpec("tissue", width = 2f, height = 0.4f, depth = 1f, amplitude = 0.05f, amplitudeBottom = 0.08f, frequency = 3f, seedBottom = 7)
        val a = Shapes.build(t); val b = Shapes.build(t)
        assertTrue(a.vertices.contentEquals(b.vertices) && a.indices.contentEquals(b.indices))
        // Capas que encajan: la cara inferior de una coincide con la superior de la siguiente.
        val upper = Shapes.tissue(2f, 0.2f, 1f, 0f, 0.08f, 3f, 1, 7, 32)
        val lower = Shapes.tissue(2f, 0.6f, 1f, 0.08f, 0f, 3f, 7, 1, 32)
        val st = upper.stride
        val gridVerts = 33 * kotlin.math.max(4, (32 * 1f / 2f).toInt()).plus(1)
        for (i in 0 until gridVerts step 37) {
            val yBottomUpper = upper.vertices[(gridVerts + i) * st + 1] + 0.1f      // desplazada al origen común
            val yTopLower = lower.vertices[i * st + 1] - 0.3f
            assertTrue("interfaz $i: $yBottomUpper vs $yTopLower", kotlin.math.abs(yBottomUpper - yTopLower) < 1e-4f)
        }
        val br = Shapes.build(GeometrySpec("branch", radius = 0.1f, path = listOf(listOf(0f, -1f, 0f), listOf(0f, 1f, 0f)), count = 3, levels = 2))
        val trunkOnly = Shapes.build(GeometrySpec("branch", radius = 0.1f, path = listOf(listOf(0f, -1f, 0f), listOf(0f, 1f, 0f)), count = 3, levels = 0))
        assertTrue("las ramas añaden geometría", br.vertexCount > trunkOnly.vertexCount * 3)
        assertTrue(br.boundsRadius < 3f)
        // Corte: ningún vértice queda en z > 0.
        val cut = Shapes.build(GeometrySpec("blob", radius = 1f, amplitude = 0.1f, cut = true))
        for (i in 0 until cut.vertexCount) assertTrue(cut.vertices[i * cut.stride + 2] <= 0f)
        assertWinding("blob cortado", cut)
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
