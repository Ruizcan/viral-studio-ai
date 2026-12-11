package com.viralstudio.ai.narrative.script

import com.viralstudio.ai.narrative.AwtGfx
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeRenderer
import com.viralstudio.ai.narrative.NarrativeTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class NarrativeCompilerTest {
    /** Salida típica de un modelo pequeño: charla, markdown, sinónimos, erratas y recursos inexistentes. */
    private val script = """
        ¡Claro! Aquí tienes el guion:
        **TITULO:** El ascensor del piso 13
        GÉNERO: misterio
        REPARTO: marta=mujer; vecino=anciano; dragon=dragón
        ESCENA: lugar=edificio; hora=madrugada; animo=suspenso; plano=cara; mov=zoom; fx=niebla, oscuridad, fantasmas
        ACCION: marta; hace=celular; cara=intrigada
        TEXTO: hora | 3:13 AM
        NARRA: Marta volvía a casa a las *3:13* de la madrugada.
        ESCENA: lugar=pasillo; hora=noche; animo=terror; plano=medio; mov=paneo; trans=negro
        ACCION: marta; hace=andar; luego=0.6 quieto asustada
        ACCION: fantasma; hace=volar
        OBJETO: puerta
        NARRA: El pasillo estaba vacío… pero alguien había pulsado el botón del piso *13*.
        ESCENA: lugar=pasillo; hora=noche; animo=terror; plano=medio; mov=paneo; trans=flash
        ACCION: marta; hace=temblar; cara=asustado
        OBJETO: dragón
        NARRA: Y su edificio sólo tiene doce pisos.
        ESCENA: lugar=casa; hora=noche; animo=misterio; mov=alejar; trans=fundido
        ACCION: anciano; en=puerta; hace=senalar; cara=serio
        OBJETO: pregunta
        NARRA: ¿Quién pulsó el botón? Cuéntamelo en los comentarios.
    """.trimIndent()

    @Test
    fun compilesNoisyScriptIntoValidProjectWithWarnings() {
        val r = NarrativeCompiler.compile(script, NarrativeCompiler.Options(id = "ascensor", targetSeconds = 20))
        assertTrue(r.errors.joinToString(), r.ok)
        val p = r.project!!
        assertEquals(emptyList<String>(), NarrativeCatalog.validate(p))
        assertEquals("El ascensor del piso 13", p.title)
        assertEquals("terror", p.genre)
        assertEquals("mujer_adulta", p.cast.getValue("marta").preset)
        assertEquals("abuelo", p.cast.getValue("vecino").preset)
        assertEquals(4, p.scenes.size)
        val s0 = p.scenes[0]
        assertEquals("sala", s0.set) // "edificio" no existe → alternativa neutra
        assertEquals("noche", s0.time); assertEquals("misterio", s0.mood); assertEquals("primer_plano", s0.camera.shot)
        assertEquals(listOf("niebla", "vineta"), s0.fx)
        assertEquals("usar_telefono", s0.actors.single().action)
        assertEquals("curioso", s0.actors.single().expression)
        assertEquals("contador", s0.caption!!.style)
        // Escena 2: acción del fantasma descartada (no está en el reparto ni es un personaje real)
        val s1 = p.scenes[1]
        assertEquals(listOf("marta"), s1.actors.map { it.id })
        assertEquals("caminar", s1.actors[0].action)
        assertNotNull(s1.actors[0].to)
        assertEquals("miedo", s1.actors[0].beats.single().expression)
        // Escena 3 repetía lugar y cámara: se varía para no parecer diapositiva
        assertFalse(p.scenes[2].camera.shot == s1.camera.shot && p.scenes[2].camera.move == s1.camera.move)
        assertTrue(p.scenes[2].props.isEmpty()) // dragón no existe
        // Escena 4: el actor se nombra por su tipo y se asigna al personaje del reparto
        assertEquals("vecino", p.scenes[3].actors.single().id)
        assertEquals("puerta", p.scenes[3].actors.single().at)
        assertEquals("interrogacion", p.scenes[3].props.single().id)
        val w = p.meta.warnings.joinToString("\n")
        for (word in listOf("edificio", "fantasmas", "fantasma", "dragón", "dragon")) assertTrue("falta aviso de $word:\n$w", word in w)
        assertTrue(p.meta.warnings.any { "líneas" in it })
    }

    @Test
    fun compilationIsDeterministic() {
        val a = NarrativeCompiler.compile(script, NarrativeCompiler.Options(id = "x"))
        val b = NarrativeCompiler.compile(script, NarrativeCompiler.Options(id = "x"))
        assertEquals(NarrativeCatalog.encode(a.project!!), NarrativeCatalog.encode(b.project!!))
    }

    @Test
    fun emptyOrGarbageScriptIsRejectedHonestly() {
        val r = NarrativeCompiler.compile("Lo siento, no puedo ayudar con eso.", NarrativeCompiler.Options(id = "x"))
        assertNull(r.project)
        assertTrue(r.errors.isNotEmpty())
    }

    @Test
    fun resolverNeverInventsIds() {
        val ids = listOf("dormitorio", "sala", "bosque")
        assertEquals("bosque", Guion.resolve("Bósque", ids))
        assertEquals("bosque", Guion.resolve("bosqe", ids))
        assertEquals("dormitorio", Guion.resolve("habitación", ids, NarrativeCompiler.SET_SYN))
        assertNull(Guion.resolve("castillo", ids))
        assertNull(Guion.resolve("sal", ids)) // demasiado corto para corregir erratas
        assertTrue(Regex(Guion.RESPONSE_REGEX).matches("TITULO: a\nGENERO: b\nESCENA: lugar=sala\nNARRA: hola\n"))
    }

    @Test
    fun sampleScriptsCompileAndRender() {
        val dir = File("src/main/assets/guiones")
        val files = dir.listFiles { f -> f.extension == "txt" }!!.sortedBy { it.name }
        assertTrue("faltan guiones de ejemplo", files.isNotEmpty())
        val out = File("build/narrative-preview").apply { mkdirs() }
        for (f in files) {
            val r = NarrativeCompiler.compile(f.readText(), NarrativeCompiler.Options(id = f.nameWithoutExtension, generator = "plantilla"))
            assertTrue("${f.name}: ${r.errors}", r.ok)
            assertTrue("${f.name} no debería necesitar sustituciones: ${r.warnings}", r.warnings.none { "no existe" in it })
            val tl = NarrativeTimeline(r.project!!)
            val rr = NarrativeRenderer(tl)
            val tw = 216; val th = 384; val n = 8
            val sheet = BufferedImage(tw * n, th, BufferedImage.TYPE_INT_RGB)
            val sg = sheet.createGraphics()
            for (k in 0 until n) {
                val img = BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB)
                val g = AwtGfx(img); rr.render(g, ((k + 0.5f) / n * tl.totalFrames).toInt()); g.dispose()
                sg.drawImage(img, k * tw, 0, null)
            }
            sg.dispose()
            ImageIO.write(sheet, "png", File(out, "guion-${f.nameWithoutExtension}.png"))
        }
    }

    /**
     * Revisión visual de un proyecto generado fuera de las pruebas (p. ej. por la IA local con
     * tools/llm-probe): NARRATIVE_PREVIEW_FILE=/ruta/proyecto.json ./gradlew :narrative-jvm:test
     */
    @Test
    fun externalProjectContactSheet() {
        val path = System.getenv("NARRATIVE_PREVIEW_FILE") ?: return
        val p = com.viralstudio.ai.narrative.NarrativeCatalog.parse(File(path).readText())
        assertTrue(com.viralstudio.ai.narrative.NarrativeCatalog.validate(p).toString(), com.viralstudio.ai.narrative.NarrativeCatalog.validate(p).isEmpty())
        val tl = NarrativeTimeline(p)
        val rr = NarrativeRenderer(tl)
        val tw = 216; val th = 384; val n = p.scenes.size.coerceAtLeast(2) * 2
        val sheet = BufferedImage(tw * n, th, BufferedImage.TYPE_INT_RGB)
        val sg = sheet.createGraphics()
        for (k in 0 until n) {
            val img = BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB)
            val g = AwtGfx(img); rr.render(g, ((k + 0.5f) / n * tl.totalFrames).toInt()); g.dispose()
            sg.drawImage(img, k * tw, 0, null)
        }
        sg.dispose()
        ImageIO.write(sheet, "png", File("build/narrative-preview").apply { mkdirs() }.resolve("externo-${File(path).nameWithoutExtension}.png"))
    }
}
