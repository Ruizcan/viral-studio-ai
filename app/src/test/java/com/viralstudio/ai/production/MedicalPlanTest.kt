package com.viralstudio.ai.production

import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectTimeline
import com.viralstudio.ai.engine.project.ProjectValidator
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.narrative.Narration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicalPlanTest {
    private val medical = listOf("cicatriza-herida", "foliculo-inflamado", "nervio-regeneracion")
    private fun silence(seconds: Float) = Pcm(22050, FloatArray((seconds * 22050).toInt()) { if (it % 50 < 25) 0.3f else -0.3f })

    @Test fun medicalDemosHaveNarrationSourcesAndUseAnatomyAssets() {
        for (id in medical) {
            val p = TestAssets.project(id)
            assertEquals("medico", p.style)
            assertTrue("$id: fuentes", p.meta["fuentes"].orEmpty().length > 20)
            assertTrue("$id: separa educativo de hipótesis", p.meta.containsKey("hipotesis") && p.meta["tipo"] == "educativo")
            assertTrue("$id: todas las escenas narradas", p.scenes.all { it.narration.isNotBlank() })
            val json = TestAssets.root.resolve("projects/$id.json").readText()
            assertTrue("$id: usa la biblioteca de histología", json.contains("histologia."))
            val ev = ProjectEvaluator(p, TestAssets.library, TestAssets.models)
            assertTrue(ev.project.scenes.size >= 6)
        }
    }

    @Test fun narrationLengthensScenesAndStretchesCamera() {
        val p = TestAssets.project("cicatriza-herida")
        // Escena 1 con una voz larga (12 s): debe alargarse y escalar la cámara.
        val spoken = p.scenes.mapIndexed { i, _ -> if (i == 1) SpokenScene(silence(12f), null) else null }
        val plan = MedicalPlan.plan(p, spoken)
        val s1 = plan.project.scenes[1]
        val extra = p.scenes[2].transition?.duration ?: 0f
        assertEquals(0.25f + 12f + 0.45f + extra, s1.durationSeconds, 0.05f)
        val k = s1.durationSeconds / p.scenes[1].durationSeconds
        assertEquals(p.scenes[1].camera.keyframes.last().t * k, s1.camera.keyframes.last().t, 0.01f)
        // Las escenas sin voz conservan al menos su duración y reciben tiempos estimados.
        assertTrue(plan.project.scenes[0].durationSeconds >= p.scenes[0].durationSeconds)
        assertEquals(Narration.words(p.scenes[1].narration).size, plan.timings[1].words.size)
        // Subtítulos: la escena 1 empieza donde dice la línea de tiempo y es visible durante la voz.
        val tl = ProjectTimeline(plan.project)
        assertEquals(tl.sceneStarts[1], plan.captions.starts[1], 1e-4f)
        assertTrue(plan.captions.visibleAt(tl.sceneStarts[1] + 3f))
        assertEquals("medico", plan.captions.style)
        val errs = ProjectValidator.validate(com.viralstudio.ai.engine.project.ProjectResolver.resolve(plan.project, TestAssets.library).project)
        assertTrue(errs.toString(), errs.isEmpty())
        // Audio: dura lo mismo que el video.
        val mix = MedicalPlan.mix(plan, spoken, music = true)
        assertEquals(tl.durationSeconds, mix.seconds, 0.2f)
    }
}
