package com.viralstudio.ai.engine.project

import com.viralstudio.ai.engine.gltf.CharacterFactory
import com.viralstudio.ai.engine.gltf.GltfModel
import com.viralstudio.ai.engine.gltf.GltfPose
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Los GLB de personajes de la biblioteca se GENERAN con CharacterFactory (originales).
 * Esta prueba los regenera si faltan (o con -Dregenerate.assets=true) y comprueba que los
 * archivos incluidos coinciden byte a byte con el generador (regresión).
 */
class CharacterAssetsTest {

    @Test fun libraryModelsMatchGenerator() {
        val regen = System.getProperty("regenerate.assets") == "true"
        for (kind in CharacterFactory.KINDS) {
            val bytes = CharacterFactory.build(kind)
            val f = File(TestAssets.root, "library/models/$kind.glb")
            if (regen || !f.exists()) { f.parentFile.mkdirs(); f.writeBytes(bytes) }
            assertArrayEquals("$kind.glb no coincide con CharacterFactory (regenera con -Dregenerate.assets=true)", bytes, f.readBytes())
        }
    }

    @Test fun glbRoundTripHasSkeletonAndClips() {
        for (kind in CharacterFactory.KINDS) {
            val m = GltfModel.parse(CharacterFactory.build(kind))
            assertEquals(1, m.skins.size)
            assertEquals(17, m.skins[0].joints.size)
            assertEquals(listOf("idle", "walk", "wave", "talk", "celebrate"), m.clipNames)
            assertTrue(m.meshes[0].all { it.skinned })
            // Altura aproximada de una persona (pies en 0, cabeza ≈ 1,8)
            val maxY = m.meshes[0].maxOf { prim -> (0 until prim.vertexCount).maxOf { prim.vertices[it * prim.stride + 1] } }
            assertTrue("$kind altura $maxY", maxY in 1.5f..2.2f)
        }
    }

    @Test fun animationActuallyMovesJoints() {
        val m = GltfModel.parse(CharacterFactory.build("persona"))
        val skin = m.skins[0]
        val walk = m.clip("walk")!!
        val a = GltfPose.jointMatrices(m, skin, GltfPose.globals(m, GltfPose.sampleLocals(m, walk, 0.0f, true)))
        val b = GltfPose.jointMatrices(m, skin, GltfPose.globals(m, GltfPose.sampleLocals(m, walk, 0.25f, true)))
        // En reposo, la matriz de hueso es la identidad (global · inversa de bind)
        val rest = GltfPose.jointMatrices(m, skin, GltfPose.globals(m, GltfPose.restLocals(m)))
        for (j in 0 until 17) for (k in 0 until 16) assertEquals(if (k % 5 == 0) 1f else 0f, rest[j * 16 + k], 1e-4f)
        val legL = CharacterFactory.ULEG_L
        val diff = (0 until 16).sumOf { kotlin.math.abs(a[legL * 16 + it] - b[legL * 16 + it]).toDouble() }
        assertTrue("La pierna debe moverse al caminar", diff > 0.1)
        // Bucle: t y t + duración dan la misma pose
        val c = GltfPose.jointMatrices(m, skin, GltfPose.globals(m, GltfPose.sampleLocals(m, walk, 0.25f + walk.duration, true)))
        for (k in b.indices) assertEquals(b[k], c[k], 1e-4f)
    }

    @Test fun rejectsInvalidFiles() {
        val bad = listOf(ByteArray(0), "hola".toByteArray(), """{"asset":{"version":"1.0"}}""".toByteArray())
        for (b in bad) {
            val r = runCatching { GltfModel.parse(b) }
            assertTrue(r.isFailure)
        }
    }
}
