package com.viralstudio.ai.skills

import com.viralstudio.ai.core.math.Vec3
import com.viralstudio.ai.core.timeline.Sequence
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.engine.scene.CameraKeyframe
import com.viralstudio.ai.engine.scene.CameraTrack
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.engine.scene.SceneElement
import com.viralstudio.ai.engine.scene.SceneEvaluator
import com.viralstudio.ai.engine.scene.SunLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contrato que debe cumplir TODA Skill registrada, y prueba de extensibilidad: una Skill nueva
 * se escribe sólo con la API declarativa, sin tocar el motor ni el exportador.
 */
class SkillContractTest {

    private fun checkContract(skill: SceneSkill) {
        assertTrue(skill.id.matches(Regex("[a-z0-9-]+")))
        assertTrue(skill.displayName.isNotBlank() && skill.description.isNotBlank())
        for (seed in 1L..10L) {
            val p = SkillParams(seed = seed, durationSeconds = 6)
            val scene = skill.build(p)
            assertEquals("${skill.id} seed $seed", emptyList<String>(), scene.validate())
            assertEquals(1080, scene.config.width)
            assertEquals(1920, scene.config.height)
            assertEquals(30, scene.config.fps)
            assertEquals(scene, Scene3D.fromJson(scene.toJson()))
            // Determinismo: dos construcciones con los mismos parámetros son idénticas.
            assertEquals(scene, skill.build(p))
            for (f in 0 until scene.config.durationInFrames step 15) SceneEvaluator.evaluate(scene, f)
        }
    }

    @Test fun everyRegisteredSkillHonoursTheContract() {
        assertTrue(SkillRegistry.all.isNotEmpty())
        assertEquals(SkillRegistry.all.size, SkillRegistry.all.map { it.id }.toSet().size)
        SkillRegistry.all.forEach(::checkContract)
        assertNotNull(SkillRegistry.byId("earth-cinematic"))
    }

    /** Skill mínima escrita sólo con la API pública: órbita lenta y título. */
    private object MinimalOrbitSkill : SceneSkill {
        override val id = "minimal-orbit"
        override val displayName = "Órbita mínima"
        override val description = "Skill de ejemplo para probar la extensibilidad del motor."
        override fun build(params: SkillParams): Scene3D {
            val cfg = VideoConfig.tiktok(params.durationSeconds)
            val n = cfg.durationInFrames
            return Scene3D(
                config = cfg,
                camera = CameraTrack(listOf(
                    CameraKeyframe(0, distance = 6f, yawDeg = 0f, pitchDeg = 10f),
                    CameraKeyframe(n, distance = 5f, yawDeg = 90f, pitchDeg = 5f),
                )),
                sun = SunLight(Vec3(1f, 0.3f, 0.5f)),
                elements = listOf(
                    SceneElement.Background(seed = params.seed),
                    SceneElement.Starfield(count = 500, seed = params.seed),
                    SceneElement.Planet(seed = params.seed, cloudCoverage = params.cloudCoverage),
                    SceneElement.Title(params.title, params.subtitle, Sequence(0, n)),
                ),
            )
        }
    }

    @Test fun newSkillCanBeWrittenWithOnlyTheDeclarativeApi() = checkContract(MinimalOrbitSkill)
}
