package com.viralstudio.ai.narrative.story

import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.script.NarrativeCompiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Director narrativo, control de calidad, director de voz y dirección visual (código puro). */
class StoryDirectionTest {

    private val idea = "Un hombre que no puede dejar de estornudar"

    @Test fun sameIdeaGetsDifferentStructurePerCategory() {
        val genres = listOf("humor", "terror", "curiosidad", "educativo", "hipotetico", "historia")
        val plans = genres.associateWith { NarrativeDirector.plan(idea, it, 45, seed = 3) }
        plans.forEach { (g, p) -> assertEquals(g, p.genre); assertEquals(p.lines, p.roles.size); assertEquals(Roles.GANCHO, p.roles[0]) }
        // Formatos distintos entre categorías (no una sola plantilla).
        assertTrue(plans.values.map { it.format }.toSet().toString(), plans.values.map { it.format }.toSet().size >= 4)
        assertTrue(plans.getValue("humor").roles.contains(Roles.REMATE) || plans.getValue("humor").format == StoryFormat.COMPARACION)
        assertTrue(plans.getValue("terror").format in setOf(StoryFormat.MISTERIO_REVELACION, StoryFormat.GIRO_INESPERADO, StoryFormat.PROGRESION_TEMPORAL, StoryFormat.DESCUBRIMIENTO_PROGRESIVO))
        // Intenciones de voz distintas por categoría para el mismo texto.
        val lines = List(8) { "Línea número $it del guion con algo concreto que pasa ahora." }
        val intents = genres.associateWith { g -> plans.getValue(g).let { p -> VoiceDirector.cues(lines.take(p.lines), p.roles, g, p.hook).map { it.intent } } }
        assertTrue(intents.values.toSet().size >= 5)
        assertTrue(intents.getValue("terror").any { it in setOf("suspenso", "miedo") })
        assertTrue(intents.getValue("humor").any { it in setOf("humor", "ironia") })
        assertFalse(intents.getValue("humor").contains("miedo"))
        // Prompts distintos: el ejemplo y la estructura dependen del formato.
        val prompts = genres.map { NarrativeDirector.prompt(plans.getValue(it), idea).second }
        assertEquals(genres.size, prompts.toSet().size)
        prompts.forEach { assertTrue(it.length < 2000); assertTrue(it.contains("otro tema, no lo copies")) }
    }

    @Test fun hypotheticalIdeasUseQuestionHookOnceAndTimeOnlyWhenItFits() {
        val personal = NarrativeDirector.plan("¿Qué pasaría si nunca pudieras dormir?", "auto", 45, 1)
        assertEquals("hipotetico", personal.genre)
        assertEquals(StoryFormat.ESCENARIO_HIPOTETICO, personal.format)
        assertEquals(HookType.PREGUNTA, personal.hook)
        assertEquals(1, personal.maxQuestions)
        assertTrue(personal.temporal)
        assertEquals(null, personal.timeLabels[0]) // la línea 1 es la pregunta, sin etiqueta
        val l = personal.timeLabels.filterNotNull()
        assertEquals(l, l.sortedBy { NarrativeDirector.HYPOTHETICAL_TIMES.indexOf(it) }) // en orden
        // Global: cadena de consecuencias, sin forzar «Día uno».
        val global = NarrativeDirector.plan("¿Qué pasaría si la Luna desapareciera?", "auto", 45, 1)
        assertEquals(StoryFormat.ESCENARIO_HIPOTETICO, global.format)
        assertFalse(global.temporal)
        assertTrue(global.fiction)
        // El prompt pide una sola pregunta y prohíbe presentar ficción como ciencia.
        val u = NarrativeDirector.prompt(global, "¿Qué pasaría si la Luna desapareciera?").second
        assertTrue(u.contains("Como máximo una pregunta"))
        assertTrue(u.contains("Es ficción"))
    }

    @Test fun batchVariesFormatAndHook() {
        val recent = ArrayList<StoryFormat>(); val hooks = ArrayList<HookType>()
        repeat(4) { i ->
            val p = NarrativeDirector.plan("El vecino que siempre llega tarde", "humor", 30, i, recent, hooks)
            recent += p.format; hooks += p.hook
        }
        assertTrue(recent.toString(), recent.toSet().size >= 2)
        assertTrue(hooks.toString(), hooks.toSet().size >= 2)
    }

    // ------------------------------------------------------------------ control de calidad

    private fun plan(genre: String, n: Int = 6) =
        NarrativeDirector.fit(NarrativeDirector.plan("Una idea cualquiera sobre un faro", genre, n * 6, 2), n).copy(hook = HookType.AFIRMACION)

    @Test fun qcFlagsRepeatedQuestionsAndRepeatedLines() {
        val p = plan("curiosidad")
        val lines = listOf(
            "Tu cerebro decide qué recordar mientras duermes cada noche.",
            "¿Sabías que el cerebro ordena los recuerdos durante el sueño?",
            "¿Y qué pasa con los recuerdos que no ordena durante la noche?",
            "¿Te imaginas olvidar todo lo que aprendiste ayer por la tarde?",
            "Tu cerebro decide qué recordar mientras duermes cada noche.",
            "Por eso dormir bien ayuda a fijar lo que estudiaste durante el día.")
        val r = ScriptQuality.check(lines, p, 36)
        assertTrue(r.issues.toString(), r.issues.count { it.code == "pregunta" } >= 2)
        assertTrue(r.issues.toString(), r.issues.any { it.code == "repetida" && it.line == 4 })
        assertTrue(r.issues.toString(), r.issues.any { it.code == "cliche" && it.line == 1 })
        assertFalse(r.issues.toString(), 0 in r.flagged) // la primera línea está bien: no se toca
    }

    @Test fun qcGenreRulesAndLabelsAreFixedWithoutModel() {
        val terror = plan("terror")
        val t = listOf("Cada noche, la puerta del sótano amanece abierta.", "En realidad era solo el viento que la empujaba.",
            "Marta pone una silla contra la puerta antes de dormir.", "A las tres escucha pasos subiendo la escalera muy despacio.",
            "Por la mañana la silla está al otro lado del pasillo.", "Y en el polvo del suelo hay huellas que salen del sótano.")
        assertTrue(ScriptQuality.check(t, terror, 36).issues.any { it.code == "revelacion" && it.line == 1 })
        val humor = plan("humor")
        assertTrue(ScriptQuality.check(listOf("Fue muy gracioso cuando el perro aprendió a abrir la nevera de la cocina.") + t.drop(1), humor, 36)
            .issues.any { it.code == "humor" && it.line == 0 })
        val cur = plan("curiosidad")
        assertTrue(ScriptQuality.check(listOf("El 87 % de las personas sueña en colores todas las noches.") + t.drop(1), cur, 36).issues.any { it.code == "cifra" })
        // Etiquetas de tiempo: se corrigen sin modelo.
        val hyp = NarrativeDirector.plan("¿Qué pasaría si nunca pudieras dormir?", "auto", 45, 1)
        val raw = listOf("¿Qué pasaría si nunca pudieras dormir?") + List(hyp.lines - 1) { "Algo nuevo y concreto ocurre en tu cuerpo, paso número $it de la historia." }
        val fixed = ScriptQuality.fixLabels(raw, hyp)
        fixed.forEachIndexed { i, l -> hyp.timeLabels[i]?.let { assertTrue(l, l.startsWith("$it. ")) } }
        assertEquals(raw[0], fixed[0])
        // Marcas de tiempo sobrantes del modelo (medido con Qwen): una sola por línea.
        assertEquals("Te quedas despierto.", ScriptQuality.stripTimes("Día tres. Te quedas despierto."))
        assertEquals("¿Y si el mundo cambia?", ScriptQuality.stripTimes("Un año y medio después. ¿Y si el mundo cambia?"))
        assertEquals("En la cama no descansas.", ScriptQuality.stripTimes("Primero. En la cama no descansas."))
        assertEquals("Diez amigos te llaman.", ScriptQuality.stripTimes("Diez amigos te llaman."))
    }

    @Test fun repairReplacesOnlyFlaggedLinesAndOnlyIfBetter() {
        val p = plan("curiosidad")
        val lines = listOf(
            "Tu lengua tiene zonas que detectan sabores, pero no como te lo enseñaron.",
            "¿Por qué la lengua siente lo dulce y lo salado al mismo tiempo?",
            "¿Y por qué el picante no es un sabor de verdad?",
            "Las papilas gustativas están repartidas por toda la superficie de la lengua.",
            "El picante activa receptores de dolor y calor, no de sabor.",
            "La próxima vez que comas chile, tu lengua estará sintiendo calor, no sabor.")
        val r = ScriptQuality.check(lines, p, 36)
        assertTrue(r.flagged.toString(), 2 in r.flagged)
        val response = "1. Esta línea no se pidió y debe ignorarse por completo aunque sea buena.\n" +
            "3. Lo picante no es un sabor: la capsaicina engaña a los sensores de calor de la boca."
        val (out, notes) = ScriptQuality.applyRepair(lines, r, response, p, 36)
        assertEquals(lines[0], out[0]) // lo no marcado queda intacto
        assertTrue(notes.toString(), out[2].startsWith("Lo picante"))
        (lines.indices - r.flagged).forEach { assertEquals(lines[it], out[it]) }
        assertTrue(notes.any { "no pedidas" in it })
    }

    // ------------------------------------------------------------------ voz y dirección visual

    @Test fun cuesEmphasisComesFromTextAndIsNeverInstructions() {
        val p = NarrativeDirector.plan("Mi gato se come las plantas de la abuela", "humor", 36, 4)
        val lines = listOf(
            "Mi abuela compró una planta carísima y la puso en la ventana.",
            "Michi la miró durante tres días sin moverse ni un milímetro.",
            "La abuela le explicó al gato, muy seria, que esa planta no se toca.",
            "Michi asintió despacio, como si hubiera entendido cada palabra.",
            "Esa noche la abuela escuchó un crujido muy sospechoso en la cocina.",
            "Por la mañana la planta seguía ahí. La que faltaba era la ensalada.").take(p.lines)
        val p6 = NarrativeDirector.fit(p, lines.size)
        val cues = VoiceDirector.cues(lines, p6.roles, p6.genre, p6.hook)
        cues.forEachIndexed { i, c ->
            assertTrue(c.intent in VoiceIntent.IDS)
            assertTrue(c.intensity in 0f..1f)
            c.emphasis.forEach { w -> assertTrue("$w en ${lines[i]}", lines[i].contains(w)) }
        }
        // El remate tiene pausa antes (silencio cómico real en la mezcla).
        val remate = p6.roles.indexOf(Roles.REMATE)
        if (remate >= 0) assertTrue(cues[remate].pauseBefore > 0.3f)
        assertTrue(cues.map { it.intent }.toSet().size >= 2)
    }

    @Test fun visualBeatIsSyncedWithEmphasisWord() {
        val text = "Por la mañana la planta seguía ahí. La que faltaba era la ensalada."
        val cue = com.viralstudio.ai.narrative.VoiceCueSpec("humor", 0.8f, "normal", 0.45f, 0.5f, listOf("ensalada"))
        val s = VisualDirector.shot(5, 6, Roles.REMATE, cue, "humor", text, null, true, listOf("paneo_izq", "paneo_izq"))
        assertEquals("primer_plano", s.plano)
        assertEquals("corte", s.trans)
        val at = s.beat!!.substringBefore(' ').toFloat()
        assertTrue("$at", at > 0.75f) // «ensalada» está al final de la frase
        // Sin movimientos repetidos tres veces seguidas.
        val s2 = VisualDirector.shot(2, 6, Roles.DESARROLLO, cue.copy(intent = "ironia"), "humor", text, null, true, listOf("paneo_izq", "paneo_izq"))
        assertTrue(s2.mov != "paneo_izq")
        assertTrue(s.mov in NarrativeCatalog.MOVES && s2.mov in NarrativeCatalog.MOVES)
    }

    @Test fun compactScriptCarriesPlanRolesAndVoice() {
        val script = """
            TITULO: La ensalada
            GENERO: humor
            PLAN: formato=situacion_comica; gancho=situacion; ficcion=si; motivo=prueba
            REPARTO: p1=abuela
            ESCENA: lugar=cocina; plano=medio; rol=gancho
            ACCION: p1; hace=hablar
            NARRA: Mi abuela compró una planta carísima y la puso en la ventana.
            VOZ: intencion=ironia; intensidad=0.6; ritmo=normal; antes=0; despues=0.3; enfasis=carísima
            ESCENA: lugar=cocina; plano=primer_plano; rol=remate
            ACCION: p1; hace=sorpresa; luego=0.8 sorpresa
            NARRA: La que faltaba era la ensalada.
            VOZ: intencion=humor; intensidad=0.8; ritmo=lento; antes=0.45; despues=0.5; enfasis=ensalada
        """.trimIndent()
        val r = NarrativeCompiler.compile(script, NarrativeCompiler.Options(id = "t"))
        assertTrue(r.errors.toString(), r.ok)
        val p = r.project!!
        assertEquals("situacion_comica", p.story!!.format)
        assertEquals("remate", p.scenes[1].role)
        assertEquals(0.45f, p.scenes[1].voice!!.pauseBefore)
        assertEquals(listOf("ensalada"), p.scenes[1].voice!!.emphasis)
        assertTrue(NarrativeCatalog.validate(p).isEmpty())
        // La narración no contiene ninguna instrucción de voz.
        p.scenes.forEach { assertFalse(it.narration.contains("intencion") || it.narration.contains("VOZ")) }
        // Round-trip JSON.
        val back = NarrativeCatalog.parse(NarrativeCatalog.encode(p))
        assertEquals(p.scenes[1].voice, back.scenes[1].voice)
        assertNotNull(back.story)
    }
}
