package com.viralstudio.ai.narrative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class NarrativeEngineTest {
    private val demoDir = File("src/main/assets/narrative")
    private fun demos() = demoDir.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }

    private fun render(r: NarrativeRenderer, frame: Int, w: Int = 540, h: Int = 960): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = AwtGfx(img)
        r.render(g, frame)
        g.dispose()
        return img
    }

    @Test
    fun demosAreValidAndUseOnlyCatalogResources() {
        assertTrue("faltan demos narrativas", demos().size >= 3)
        for (f in demos()) {
            val p = NarrativeCatalog.parse(f.readText())
            assertEquals("${f.name}: ${NarrativeCatalog.validate(p)}", emptyList<String>(), NarrativeCatalog.validate(p))
        }
    }

    @Test
    fun renderingIsDeterministicAndNotBlank() {
        val p = NarrativeCatalog.parse(File(demoDir, "la-puerta-del-pasillo.json").readText())
        val r = NarrativeRenderer(NarrativeTimeline(p))
        val frame = r.timeline.totalFrames / 3
        val a = render(r, frame, 216, 384)
        val b = render(NarrativeRenderer(NarrativeTimeline(p)), frame, 216, 384)
        var distinct = HashSet<Int>()
        for (y in 0 until a.height) for (x in 0 until a.width) {
            assertEquals("pixel $x,$y", a.getRGB(x, y), b.getRGB(x, y))
            if (distinct.size < 50) distinct += a.getRGB(x, y)
        }
        assertTrue("frame casi vacío", distinct.size >= 20)
    }

    @Test
    fun narrationEstimateAndSubtitleChunks() {
        val t = Narration.estimate("Hola, esto es una *prueba* de 3 palabras clave.")
        assertTrue(t.duration > 1.5f)
        assertTrue(t.words.first { it.text == "prueba" }.key)
        assertTrue(t.words.first { it.text == "3" }.key)
        assertEquals("prueba de", Narration.speakable("*prueba* de"))
        val chunks = Subtitles.chunks(t.words, 4)
        assertTrue(chunks.all { it.words.size <= 4 })
        for (i in 1 until t.words.size) assertTrue(t.words[i].start >= t.words[i - 1].end)
    }

    @Test
    fun validatorRejectsUnknownResources() {
        val p = NarrativeCatalog.parse(File(demoDir, "bostezo-contagioso.json").readText())
        val bad = p.copy(scenes = p.scenes.mapIndexed { i, s ->
            if (i == 0) s.copy(set = "castillo", fx = listOf("dragones"), actors = s.actors.map { it.copy(action = "volar") }) else s
        })
        val e = NarrativeCatalog.validate(bad)
        assertTrue(e.joinToString(), e.any { "castillo" in it })
        assertTrue(e.any { "dragones" in it })
        assertTrue(e.any { "volar" in it })
    }

    /** Hojas de contacto para revisión visual (app/build/narrative-preview). */
    @Test
    fun exportPreviewFrames() {
        val out = File("build/narrative-preview").apply { mkdirs() }
        for (f in demos()) {
            val p = NarrativeCatalog.parse(f.readText())
            val r = NarrativeRenderer(NarrativeTimeline(p))
            val n = 12
            val tw = 270; val th = 480
            val sheet = BufferedImage(tw * 6, th * 2, BufferedImage.TYPE_INT_RGB)
            val sg = sheet.createGraphics()
            for (k in 0 until n) {
                val frame = ((k + 0.5f) / n * r.timeline.totalFrames).toInt()
                val img = render(r, frame)
                if (System.getenv("NARRATIVE_FULL") != null) ImageIO.write(img, "png", File(out, "${p.id}_$frame.png"))
                sg.drawImage(img, (k % 6) * tw, (k / 6) * th, tw, th, null)
            }
            sg.dispose()
            ImageIO.write(sheet, "png", File(out, "${p.id}-hoja.png"))
        }
    }
}
