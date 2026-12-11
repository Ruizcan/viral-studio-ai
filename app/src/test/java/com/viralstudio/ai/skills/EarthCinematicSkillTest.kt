package com.viralstudio.ai.skills

import com.viralstudio.ai.core.math.Vec3
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.engine.scene.SceneElement
import com.viralstudio.ai.engine.scene.SceneEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EarthCinematicSkillTest {

    @Test fun buildsValidTikTokScenesForManySeedsAndDurations() {
        for (seed in 1L..40L) for (d in listOf(5, 12, 30, 60)) {
            val s = EarthCinematicSkill.build(SkillParams(seed = seed, durationSeconds = d))
            assertEquals(emptyList<String>(), s.validate())
            assertEquals(1080, s.config.width)
            assertEquals(1920, s.config.height)
            assertEquals(30, s.config.fps)
            assertEquals(d * 30, s.config.durationInFrames)
        }
    }

    @Test fun sceneJsonRoundTrip() {
        val s = EarthCinematicSkill.build(SkillParams(seed = 7, title = "Planeta Tierra ñ á", durationSeconds = 10))
        val json = s.toJson()
        assertEquals(s, Scene3D.fromJson(json))
        assertTrue(json.contains("\"type\":\"planet\""))
    }

    @Test fun evaluationIsDeterministic() {
        val s = EarthCinematicSkill.build(SkillParams(seed = 5))
        for (f in listOf(0, 50, 199, 359)) {
            val a = SceneEvaluator.evaluate(s, f)
            val b = SceneEvaluator.evaluate(s, f)
            assertTrue(a.camera.viewProjection.m.contentEquals(b.camera.viewProjection.m))
            assertEquals(a.sunVisibility, b.sunVisibility)
        }
    }

    @Test fun seedsProduceDifferentShots() {
        val a = SceneEvaluator.evaluate(EarthCinematicSkill.build(SkillParams(seed = 1)), 100)
        val b = SceneEvaluator.evaluate(EarthCinematicSkill.build(SkillParams(seed = 2)), 100)
        assertNotEquals(a.camera.eye, b.camera.eye)
    }

    @Test fun planetStaysOnScreenAndCameraOutsideAtmosphere() {
        for (seed in 1L..20L) {
            val s = EarthCinematicSkill.build(SkillParams(seed = seed))
            for (f in 0 until s.config.durationInFrames step 5) {
                val fs = SceneEvaluator.evaluate(s, f)
                assertTrue("cámara dentro de la atmósfera (seed $seed, frame $f)", fs.camera.eye.length() > 1.5f)
                val c = fs.camera.viewProjection.transformPoint(Vec3.ZERO)
                assertTrue(c[3] > 0f)
                val x = c[0] / c[3]; val y = c[1] / c[3]
                assertTrue("planeta fuera de cuadro seed $seed frame $f: ($x,$y)", x in -1f..1f && y in -1f..1f)
            }
        }
    }

    @Test fun sunVisibilityAlwaysInRangeAndSunriseHappens() {
        var seedsWithSunrise = 0
        for (seed in 1L..20L) {
            val s = EarthCinematicSkill.build(SkillParams(seed = seed))
            var sawHidden = false
            var sawVisible = false
            for (f in 0 until s.config.durationInFrames) {
                val fs = SceneEvaluator.evaluate(s, f)
                assertTrue(fs.sunVisibility in 0f..1f)
                if (fs.sunVisibility > 0.5f && fs.sunNdcX in -1.2f..1.2f && fs.sunNdcY in -1.2f..1.2f) sawVisible = true
                if (fs.sunVisibility < 0.05f) sawHidden = true
            }
            if (sawHidden && sawVisible) seedsWithSunrise++
        }
        // El "amanecer sobre el limbo" es el momento cumbre: debe producirse en la gran mayoría de semillas.
        assertTrue("sólo $seedsWithSunrise/20 semillas con amanecer", seedsWithSunrise >= 15)
    }

    @Test fun titleAndRingTiming() {
        val s = EarthCinematicSkill.build(SkillParams(seed = 3, durationSeconds = 10))
        val first = SceneEvaluator.evaluate(s, 0)
        assertEquals(0f, first.rings.single().opacity)
        assertTrue(first.titles.all { it.opacity == 0f })
        val mid = SceneEvaluator.evaluate(s, 60)
        assertTrue(mid.titles.first().opacity > 0.9f)
        val late = SceneEvaluator.evaluate(s, 200)
        assertTrue(late.rings.single().opacity > 0.9f)
        for (f in 0 until 300) {
            val fs = SceneEvaluator.evaluate(s, f)
            fs.titles.forEach { assertTrue(it.opacity in 0f..1f) }
        }
    }

    @Test fun invalidParamsAreRejected() {
        assertTrue(SkillParams(durationSeconds = 2).validate().isNotEmpty())
        assertTrue(SkillParams(particleDensity = 2f).validate().isNotEmpty())
        val noTitle = EarthCinematicSkill.build(SkillParams(title = "", subtitle = ""))
        assertTrue(noTitle.elements.none { it is SceneElement.Title })
    }

    @Test fun exampleSceneInRepositoryIsValid() {
        val f = File("../skills/viral-studio-3d/examples/earth-cinematic.json")
        assertTrue("falta ${f.absolutePath}", f.exists())
        val scene = Scene3D.fromJson(f.readText())
        assertEquals(emptyList<String>(), scene.validate())
    }
}
