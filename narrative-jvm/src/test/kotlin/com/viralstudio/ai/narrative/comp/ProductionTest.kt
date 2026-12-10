package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.AwtGfx
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeRenderer
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.VoiceSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class ProductionTest {
    private val file = File("src/main/assets/productions/humano-sin-telefono.json")
    private fun prod() = CompCatalog.parse(file.readText())

    @Test fun actingTagsAreSeparatedFromSpokenText() {
        val s = ActingScript.parse(prod().script)
        assertTrue(s.unknownTags.isEmpty())
        assertTrue("no se leen etiquetas", s.lines.none { '[' in it.text || "whispers" in it.text || "deadpan" in it.text })
        assertTrue(s.spoken.startsWith("Esto que estás viendo..."))
        // pausa dramática real antes del remate y pausa cómica tras «tres minutos...»
        val remate = s.lines.first { it.text.startsWith("Los científicos") }
        assertTrue(remate.pauseBefore >= 0.8f)
        assertTrue(ActingTag.DEADPAN in remate.tags && ActingTag.SLOW_SERIOUS in remate.tags)
        val minutos = s.lines.first { it.text.startsWith("Lleva tres minutos") }
        assertEquals(ActingScript.ELLIPSIS_PAUSE, minutos.pauseAfter, 0.001f)
        val cierre = s.lines.last()
        assertTrue(ActingTag.CHUCKLES in cierre.tags && ActingTag.WARM in cierre.tags)
        assertTrue(ActingDirection.of(cierre).limitations.any { "no verbal" in it || "Gemini" in it })
    }

    @Test fun singleRepeatedWordIsRejectedAsAnchor() {
        val p = prod()
        val bad = p.copy(shots = p.shots.mapIndexed { i, s -> if (s.id == "fila") s.copy(anchor = "En") else s })
        val err = CompCatalog.validate(bad)
        assertTrue(err.joinToString(), err.any { "«En» aparece" in it && "palabra suelta" in it })
    }

    @Test fun referenceProductionIsValidAndShotsStartWhereTheirNarrationStarts() {
        val p = prod()
        assertEquals(emptyList<String>(), CompCatalog.validate(p))
        val plan = ProductionPlan(p)
        assertEquals(7, p.shots.size)
        assertTrue(plan.narration(0).startsWith("Esto que estás viendo"))
        assertTrue(plan.narration(2).startsWith("En el bus"))
        assertTrue(plan.narration(3).startsWith("En la fila del banco") && plan.narration(3).endsWith("pensando."))
        assertTrue(plan.narration(4).startsWith("Y cuando alguien"))
        assertTrue(plan.narration(6) == "Sígueme para más especies raras.")
        // todas las líneas pertenecen a exactamente un plano y en orden
        assertEquals(plan.lines.indices.toList(), plan.shotLines.flatMap { it.toList() })
        val project = plan.toProject("humano", VoiceSpec(engine = "chatterbox"))
        assertEquals(emptyList<String>(), NarrativeCatalog.validate(project))
        // el JSON del proyecto con producción se puede guardar y volver a leer
        assertEquals(project, NarrativeCatalog.parse(NarrativeCatalog.encode(project)))
        File("build/preview-data").mkdirs()
        File("build/preview-data/humano-storyboard.md").writeText(StoryboardDoc.markdown(plan))
        File("build/preview-data/humano-lines.json").writeText(plan.lines.joinToString(",", "[", "]") { "\"" + it.text.replace("\"", "\\\"") + "\"" })
    }

    @Test fun keyFramesOfEveryShot() {
        val plan = ProductionPlan(prod())
        val project = plan.toProject("humano", VoiceSpec())
        val tl = NarrativeTimeline(project)
        val r = NarrativeRenderer(tl)
        val pr = ProductionRenderer(tl)
        val out = File("build/preview-frames/produccion").apply { mkdirs() }
        val w = 540; val h = 960
        for (s in plan.production.shots.indices) {
            for ((k, f) in listOf(0.15f, 0.55f, 0.9f).withIndex()) {
                val t = pr.times.starts[s] + pr.times.durations[s] * f
                val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                r.render(AwtGfx(img), (t * tl.fps).toInt())
                ImageIO.write(img, "png", File(out, "%d-%s-%d.png".format(s + 1, plan.production.shots[s].id, k)))
            }
        }
    }
}
