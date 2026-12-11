package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.AwtGfx
import com.viralstudio.ai.narrative.NarrativeRenderer
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.VoiceSpec
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Hoja de planos de producciones (p. ej. las escritas por Qwen en la sonda): compone cada
 * borrador con [ShotComposer], lo evalúa con [CreativeCritic] y dibuja 2 fotogramas por plano.
 * Sólo con -PproduccionesDir=<carpeta con *.json>.
 */
class DraftRenderTest {
    @Test fun sheets() {
        val dir = System.getProperty("producciones.dir")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        // guiones pegados (*.guion.txt): storyboard automático sin IA
        for (g in dir!!.listFiles { x -> x.name.endsWith(".guion.txt") }!!) {
            val script = g.readText().trim()
            val d = StoryboardDrafter.draft(script, CreativeDirector.direct(ActingScript.parse(script).spoken))
            File(dir, g.name.removeSuffix(".guion.txt") + ".json").writeText(CompCatalog.encode(d))
        }
        for (f in dir.listFiles { x -> x.extension == "json" && x.name.count { it == '.' } == 1 }!!.sortedBy { it.name }) {
            val c = ShotComposer.compose(CreativeDirector.parseDraft(f.readText()))
            val p = c.production
            val review = CreativeCritic.review(p, null, c.notes)
            val plan = ProductionPlan(p)
            File(dir, f.nameWithoutExtension + ".critica.txt").writeText(review.summary() + "\n\n" + StoryboardDoc.markdown(plan))
            if (plan.errors.isNotEmpty()) continue
            File(dir, f.nameWithoutExtension + ".compuesto.json").writeText(CompCatalog.encode(p))
            File(dir, f.nameWithoutExtension + ".lines.json").writeText(plan.lines.joinToString(",", "[", "]") { "\"" + it.text.replace("\"", "\\\"") + "\"" })
            val tl = NarrativeTimeline(plan.toProject(f.nameWithoutExtension, VoiceSpec()))
            val r = NarrativeRenderer(tl); val pr = ProductionRenderer(tl)
            val w = 270; val h = 480; val n = p.shots.size
            val sheet = BufferedImage(w * n, h * 2, BufferedImage.TYPE_INT_ARGB)
            val g2 = sheet.createGraphics()
            for (s in 0 until n) for ((k, fr) in listOf(0.25f, 0.8f).withIndex()) {
                val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                r.render(AwtGfx(img), ((pr.times.starts[s] + pr.times.durations[s] * fr) * tl.fps).toInt())
                g2.drawImage(img, s * w, k * h, null)
            }
            g2.dispose()
            ImageIO.write(sheet, "png", File(dir, f.nameWithoutExtension + ".png"))
        }
    }
}
