package com.viralstudio.ai.generator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Respuestas fijas de prueba (no es un modelo): comprueban el flujo director → IA → crítico. */
class ProductionGeneratorTest {
    private class Replies(vararg val r: String) : TextModel {
        override val label = "respuestas de prueba"
        var calls = 0
        val prompts = ArrayList<String>()
        override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double): String { prompts += user; return r[minOf(calls++, r.lastIndex)] }
    }

    private val good = "[mysterious, lowering voice] Lo que ven aquí... es un ejemplar raro: el oficinista que llega temprano. [whispers] Entra a la oficina... y todavía no hay nadie. " +
        "[building suspense] Se sienta en su escritorio y abre la laptop. [shocked] Nadie lo ha visto llegar. Nadie lo va a creer. [very dramatic] Entonces mira el reloj... y faltan dos horas. " +
        "[dramatic pause] [deadpan, slow and serious] Los científicos lo siguen estudiando... con mucho sueño. [warm] Sígueme para más especies raras."

    @Test fun pastedScriptNeedsNoAI() {
        val o = ProductionGenerator.fromScript(null, good)
        assertTrue(o.report(), o.production != null)
        assertEquals("falso_documental", o.brief.skill.id)
        assertTrue(o.attempts.single().stage == "guion del usuario")
    }

    @Test fun localModelWritesOnlyTheScriptAndGetsOneCorrection() {
        // 1.º: copia el ejemplo del formato → rechazado; 2.º: guion propio
        val copy = com.viralstudio.ai.narrative.comp.ProductionSkills.of("falso_documental")!!.examples.first()
        val m = Replies(copy, good)
        val o = ProductionGenerator.fromScript(m, "Un falso documental sobre el oficinista que llega temprano")
        assertEquals(2, m.calls)
        assertTrue(m.prompts[1].contains("copia el ejemplo"))
        assertTrue(o.report(), o.approved)
    }

    @Test fun unreadableStoryboardIsNeverApproved() {
        val m = Replies("no es JSON", "{\"concept\": {\"title\": \"x\"")
        val o = ProductionGenerator.generate(m, "¿Qué pasaría si la luna desapareciera?")
        assertFalse(o.approved)
        assertEquals(null, o.production)
        assertEquals(2, o.attempts.size)
    }
}
