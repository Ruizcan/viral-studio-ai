package com.viralstudio.ai.tools

import com.viralstudio.ai.core.math.Mat4
import com.viralstudio.ai.engine.scene.Geometry
import com.viralstudio.ai.engine.scene.SceneElement
import com.viralstudio.ai.engine.scene.SceneEvaluator
import com.viralstudio.ai.skills.EarthCinematicSkill
import com.viralstudio.ai.skills.SkillParams
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Exporta, para el arnés WebGL2 de tools/render-preview, el estado evaluado por el motor
 * (matrices, visibilidad del sol, opacidades…) y la geometría procedural. Así la verificación
 * visual en CI usa EXACTAMENTE los datos que produce el motor Kotlin y los mismos shaders.
 */
class PreviewDataExportTest {

    private val prettyJson = kotlinx.serialization.json.Json(com.viralstudio.ai.engine.scene.SceneJson) { prettyPrint = true }

    private fun arr(a: FloatArray): JsonArray = JsonArray(a.map { JsonPrimitive(it) })

    @Test fun exportPreviewData() {
        val seed = System.getProperty("preview.seed")?.toLongOrNull() ?: 1L
        val step = System.getProperty("preview.step")?.toIntOrNull() ?: 1
        val scene = EarthCinematicSkill.build(SkillParams(seed = seed, durationSeconds = 12))
        val out = File("build/preview-data/scene.json")
        out.parentFile?.mkdirs()

        val json = buildJsonObject {
            put("sceneJson", scene.toJson())
            put("stars", buildJsonArray {
                scene.elements.filterIsInstance<SceneElement.Starfield>().forEach { add(arr(Geometry.starfield(it.count, it.radius, it.seed).vertices)) }
            })
            put("rings", buildJsonArray {
                scene.elements.filterIsInstance<SceneElement.ParticleRing>().forEach {
                    add(arr(Geometry.particleRing(it.count, it.innerRadius, it.outerRadius, it.thickness, it.speed, it.seed).vertices))
                }
            })
            put("frames", buildJsonArray {
                for (f in 0 until scene.config.durationInFrames step step) {
                    val fs = SceneEvaluator.evaluate(scene, f)
                    val viewRot = fs.camera.view.m.copyOf().also { it[12] = 0f; it[13] = 0f; it[14] = 0f }
                    add(buildJsonObject {
                        put("frame", f)
                        put("time", fs.timeSeconds)
                        put("eye", arr(fs.camera.eye.toArray()))
                        put("viewProj", arr(fs.camera.viewProjection.m))
                        put("skyViewProj", arr((fs.camera.projection * Mat4(viewRot)).m))
                        put("sunDir", arr(fs.sunDirection.toArray()))
                        put("sunNdc", arr(floatArrayOf(fs.sunNdcX, fs.sunNdcY)))
                        put("sunVis", fs.sunVisibility)
                        put("planets", buildJsonArray {
                            fs.planets.forEach { p -> add(buildJsonObject { put("model", arr(p.model.m)); put("normalMat", arr(p.model.upper3x3())) }) }
                        })
                        put("rings", buildJsonArray {
                            fs.rings.forEach { r -> add(buildJsonObject { put("model", arr(r.model.m)); put("opacity", r.opacity) }) }
                        })
                        put("titles", buildJsonArray {
                            fs.titles.forEach { t -> add(buildJsonObject { put("opacity", t.opacity); put("offsetY", t.offsetY); put("scale", t.scale) }) }
                        })
                    })
                }
            })
        }
        out.writeText(json.toString())
        // Escena de ejemplo legible (se copia a skills/viral-studio-3d/examples/ al actualizarla).
        File("build/preview-data/earth-cinematic.json").writeText(
            prettyJson.encodeToString(com.viralstudio.ai.engine.scene.Scene3D.serializer(), scene),
        )
        assertTrue(out.length() > 0)
    }
}
