package com.viralstudio.ai.tools

import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.project.FrameScene
import com.viralstudio.ai.engine.project.MeshFactory
import com.viralstudio.ai.engine.project.ParticleFactory
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.generator.LibraryPreview
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/**
 * Exporta, para el arnés WebGL2 (tools/render-preview/harness-v2.js), lo que evalúa el motor
 * v2 en frames concretos de cada proyecto demo: mallas, partículas y FrameScene. Así la
 * verificación visual usa EXACTAMENTE los datos del motor Kotlin y los mismos shaders.
 *
 * -Dpreview.every=N (por defecto 45) · -Dpreview.project=id · -Dpreview.quality=bajo|medio|alto ·
 * -Dpreview.range=desde:hasta (frames)
 */
class ProjectHarnessExportTest {

    private fun b64f(a: FloatArray): String {
        val bb = ByteBuffer.allocate(a.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        a.forEach { bb.putFloat(it) }
        return Base64.getEncoder().encodeToString(bb.array())
    }

    private fun b64i(a: IntArray): String {
        val bb = ByteBuffer.allocate(a.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        a.forEach { bb.putInt(it) }
        return Base64.getEncoder().encodeToString(bb.array())
    }

    private fun meshJson(m: Mesh): JsonObject = buildJsonObject {
        put("v", b64f(m.vertices)); put("i", b64i(m.indices)); put("skinned", m.skinned)
    }

    @Test fun exportDemoFrames() {
        val every = System.getProperty("preview.every")?.toIntOrNull() ?: 45
        val only = System.getProperty("preview.project")
        val q = QualityLevel.of(System.getProperty("preview.quality") ?: "medio")
        val outDir = File("build/preview-data/v2").also { it.mkdirs() }
        var exported = 0
        // -Dpreview.library=histologia,instrumental → un frame de la vista previa de cada asset
        val libCats = System.getProperty("preview.library")?.split(',')?.map { it.trim() }?.toSet()
        val projects = if (libCats != null) {
            TestAssets.library.categories.filter { it.category in libCats }.flatMap { it.items }.map { LibraryPreview.item(it) }
        } else (System.getProperty("preview.file")?.let { listOf(File(it)) } ?: TestAssets.projectFiles()).map { ProjectJson.decodeFromString(VideoProject.serializer(), it.readText()) }
        val libEvery = if (libCats != null) 1000 else every
        for (project in projects) {
            if (only != null && project.id != only) continue
            val every = if (libCats != null) libEvery else every
            val ev = ProjectEvaluator(project, TestAssets.library, TestAssets.models, q)
            val frames = ArrayList<FrameScene>()
            var f = 0
            if (libCats != null) frames += ev.evaluate(60)
            else {
                // -Dpreview.range=desde:hasta (frames) para exportar videos largos por tramos.
                val range = System.getProperty("preview.range")?.split(':')?.map { it.toInt() }
                f = range?.get(0) ?: 0
                val end = minOf(range?.get(1) ?: Int.MAX_VALUE, ev.timeline.durationInFrames)
                while (f < end) { frames += ev.evaluate(f); f += every }
            }
            val meshKeys = LinkedHashSet<String>(); val particleKeys = LinkedHashSet<String>()
            frames.forEach { fs ->
                listOfNotNull(fs.primary, fs.secondary).forEach { sf ->
                    sf.draws.forEach { meshKeys += it.mesh }
                    sf.atmospheres.forEach { meshKeys += it.mesh }
                    sf.particles.forEach { particleKeys += it.key }
                }
            }
            val json = buildJsonObject {
                put("project", buildJsonObject {
                    put("id", project.id); put("width", project.width); put("height", project.height)
                    put("fps", project.fps); put("frames", ev.timeline.durationInFrames); put("every", every)
                })
                put("quality", buildJsonObject {
                    put("id", q.id); put("msaa", q.msaa); put("shadowSize", q.shadowSize); put("pcf", q.pcf)
                    put("bloom", q.bloom); put("dof", q.dof); put("renderScale", q.renderScale); put("bakeSize", q.bakeSize)
                })
                put("meshes", buildJsonObject {
                    for (k in meshKeys) {
                        val mesh = if (MeshFactory.isGeometryKey(k)) MeshFactory.build(k) else {
                            val (path, mi, pi) = MeshFactory.parseModelKey(k)
                            TestAssets.models.model(path)!!.meshes[mi][pi]
                        }
                        put(k, meshJson(mesh))
                    }
                })
                put("particles", buildJsonObject { for (k in particleKeys) put(k, JsonPrimitive(b64f(ParticleFactory.build(k)))) })
                put("frames", buildJsonArray { frames.forEach { add(ProjectJson.encodeToJsonElement(FrameScene.serializer(), it)) } })
            }
            File(outDir, "${project.id}.json").writeText(json.toString())
            exported++
        }
        assertTrue(exported > 0)
    }
}
