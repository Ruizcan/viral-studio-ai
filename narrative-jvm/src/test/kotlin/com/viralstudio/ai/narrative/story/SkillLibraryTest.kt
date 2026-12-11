package com.viralstudio.ai.narrative.story

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SkillLibraryTest {
    private val assets = File("src/main/assets")
    private val lib = SkillLibrary.load { p -> File(assets, p).takeIf { it.isFile }?.readText() }

    @Test fun cargaLasSeisSkillsYCienReferencias() {
        assertTrue(lib.problems.toString(), lib.problems.isEmpty())
        assertEquals(SkillLibrary.SKILL_IDS.toSet(), lib.skills.map { it.id }.toSet())
        assertEquals(100, lib.references.size)
        assertEquals(100, lib.references.map { it.id }.toSet().size)
        lib.skills.forEach { s ->
            assertTrue("${s.id} sin estructuras", s.structures.size >= 3)
            s.structures.forEach { st -> assertNotNull("${s.id}/${st.id}: formato ${st.format}", StoryFormat.of(st.format)) }
            s.structures.flatMap { it.hooks }.forEach { h -> assertNotNull("${s.id}: gancho $h", HookType.of(h)) }
            assertTrue(s.criteria.isNotEmpty() && s.avoid.isNotEmpty() && s.emotion.isNotEmpty() && s.visual.isNotEmpty())
        }
        // Cada referencia usa una estructura y un gancho de su skill.
        lib.references.forEach { r ->
            val s = lib.skills.first { it.id == r.skill }
            assertTrue("${r.id}: estructura ${r.structure}", s.structures.any { it.id == r.structure })
            assertNotNull("${r.id}: gancho ${r.hook}", HookType.of(r.hook))
            assertTrue("${r.id}: ${r.lines.size} líneas", r.lines.size in 4..7)
            r.lines.forEach { l -> assertNotNull("${r.id}: tipo ${l.c}", ClaimKind.of(l.c)) }
        }
    }

    @Test fun variedadRealDeEstructurasYGanchos() {
        val byCount = mapOf("hipotetico" to 20, "curiosidad" to 18, "terror" to 16, "humor" to 18, "medico" to 12, "educativo" to 16)
        byCount.forEach { (s, n) -> assertEquals(s, n, lib.references.count { it.skill == s }) }
        val hyp = lib.references.filter { it.skill == "hipotetico" }
        assertTrue("hipotéticos con ≥ 6 estructuras", hyp.map { it.structure }.toSet().size >= 6)
        assertTrue("no todos los hipotéticos empiezan con pregunta", hyp.count { it.hook == "pregunta" } <= hyp.size / 3)
        assertTrue("primeras líneas con pregunta ≤ 1/3", hyp.count { it.lines.first().t.trim().endsWith("?") } <= hyp.size / 3)
    }

    @Test fun todoHechoDeLaBibliotecaEstaRespaldado() {
        val bad = ArrayList<String>()
        lib.references.forEach { r -> r.lines.filter { it.c == "hecho" }.forEach { l ->
            val f = lib.fact(l.f)
            if (f == null) bad += "${r.id}: hecho ${l.f} inexistente"
            else { val (ok, why) = ClaimGuard.support(l.t, lib.facts, f); if (ok == null) bad += "${r.id}: «${l.t}» → $why" }
        } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun lasReglasNoBloqueanLaFiccionDeLaBiblioteca() {
        // Con las etiquetas del propio guion (como haría el modelo en línea), nada queda bloqueado.
        lib.references.forEach { r ->
            val rep = ClaimGuard.check(r.lines.map { it.t }, r.skill, lib.facts, lib::fact, r.lines.map { it.c }, r.lines.map { it.f })
            assertFalse("${r.id}: ${rep.lines().filter { "SIN RESPALDO" in it }}", rep.blocked)
        }
        // Sólo con reglas (modelo local): la ficción de terror y humor no se bloquea.
        lib.references.filter { it.skill in setOf("terror", "humor") }.forEach { r ->
            val rep = ClaimGuard.check(r.lines.map { it.t }, r.skill, lib.facts)
            assertFalse("${r.id}: ${rep.lines().filter { "SIN RESPALDO" in it }}", rep.blocked)
        }
    }

    @Test fun bloqueaAfirmacionesMedicasInventadas() {
        val lines = listOf(
            "La cicatrización tiene cuatro fases que se solapan: hemostasia, inflamación, proliferación y remodelación.",
            "La fístula nasal produce el bostezo para enfriar el cerebro en 3 segundos.",
            "Una cicatriz madura recupera el 100 % de la resistencia de la piel original.",
        )
        val rep = ClaimGuard.check(lines, "medico", lib.facts)
        assertTrue(rep.claims[0].supported)
        assertFalse(rep.claims[1].supported)
        assertFalse("cifra distinta del hecho verificado", rep.claims[2].supported)
        assertTrue(rep.claims[2].problem!!.contains("100"))
        assertTrue(rep.blocked)
        // En ficción, una cifra científica inventada también se detecta.
        val fic = ClaimGuard.check(listOf("Imagina que despiertas flotando.", "Los científicos demostraron que el 90 % del cerebro no se usa."), "hipotetico", lib.facts)
        assertEquals(ClaimKind.HECHO, fic.claims[1].kind)
        assertTrue(fic.blocked)
        // El modelo no puede esquivar el control etiquetando un dato como opinión.
        val dodge = ClaimGuard.check(listOf("Tu corazón late 300 veces por minuto en reposo."), "curiosidad", lib.facts, lib::fact, listOf("opinion"))
        assertTrue(dodge.blocked)
    }

    @Test fun corrigeConUnHechoVerificadoCuandoTrataLoMismo() {
        val lines = listOf("¿Por qué el cielo es azul?", "El cielo es azul porque refleja el color del mar en la atmósfera.")
        val rep = ClaimGuard.check(lines, "curiosidad", lib.facts)
        assertTrue(rep.blocked)
        val (fixed, notes) = ClaimGuard.correctWithFacts(lines, rep, lib.facts)
        assertEquals(1, notes.size)
        assertFalse(ClaimGuard.check(fixed, "curiosidad", lib.facts).blocked)
    }

    @Test fun seleccionaSoloLoRelevanteYVaria() {
        val base = NarrativeDirector.plan("¿Qué pasaría si pudieras volar?", "hipotetico", 30, 1)
        val structures = (1..12).mapNotNull { s -> lib.select(base, "¿Qué pasaría si pudieras volar?", s, remote = false)?.structure?.id }.toSet()
        assertTrue("varias estructuras con semillas distintas: $structures", structures.size >= 3)
        val hooks = (1..12).mapNotNull { s -> lib.select(base, "¿Qué pasaría si pudieras volar?", s, remote = false)?.hook }.toSet()
        assertTrue("no siempre pregunta: $hooks", hooks.size >= 2)
        val sel = lib.select(NarrativeDirector.plan("Por qué el café quita el sueño", "curiosidad", 30, 3), "Por qué el café quita el sueño", 3, remote = true)!!
        assertEquals(2, sel.references.size)
        assertTrue("hechos de cafeína: ${sel.facts.map { it.id }}", sel.facts.any { it.id == "cafeina-01" })
        assertTrue(sel.facts.size <= 8)
        // La referencia no es del mismo tema que la idea (evita copias).
        assertTrue(sel.references.none { "cafe" in TextMatch.plain(it.title) })
        val ctx = lib.fullContext(sel, 3)
        assertTrue(ctx.length < 6000)
        assertFalse("no se envía la biblioteca entera", lib.references.filter { it !in sel.references }.any { it.title in ctx })
        // Modelo local: reglas compactas.
        val local = lib.select(base, "¿Qué pasaría si pudieras volar?", 2, remote = false)!!
        assertTrue(lib.compactRules(local).joinToString("\n").length < 900)
        assertEquals(local.references.first().title, local.plan.example.title)
    }

    @Test fun humorPrefiereRematesCortosCoherentesYSinExplicar() {
        val setup = listOf("Prometí no comprar más libros hasta terminar los que tengo.", "Compré un estante, porque los libros necesitan dónde esperar.",
            "Compré un libro sobre cómo leer más rápido.")
        val good = ComedyEngine.score(setup, "Seis meses después, ya no tengo dónde sentarme a leer.")
        val explained = ComedyEngine.score(setup, "Lo gracioso es que compré libros porque no podía dejar de comprar libros.")
        val generic = ComedyEngine.score(setup, "Y así aprendí la lección.")
        assertTrue(explained.explains); assertTrue(generic.generic)
        assertTrue("${good.summary()} vs ${explained.summary()}", good.total > explained.total)
        assertTrue("${good.summary()} vs ${generic.summary()}", good.total > generic.total)
        val r = ComedyEngine.choose(setup, "Y así aprendí la lección.", listOf("Seis meses después, ya no tengo dónde sentarme a leer."))
        assertTrue(r.replaced)
        assertEquals("Seis meses después, ya no tengo dónde sentarme a leer.", r.chosen.text)
        assertEquals(listOf("Uno corto aquí", "Otro remate distinto"), ComedyEngine.parseAlternatives("1. Uno corto aquí\n2) «Otro remate distinto»\nnada"))
    }
}
