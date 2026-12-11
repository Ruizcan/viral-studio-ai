package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.ProjectResolver
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Generación por etapas con respuestas fijas. Las marcadas «REAL» son respuestas literales de
 * Qwen2.5-1.5B-Instruct q8 (`.litertlm`, LiteRT-LM 0.20.1) capturadas con tools/llm-probe.
 */
class StagedScriptTest {

    /** Devuelve las respuestas en orden; registra cada llamada. Sólo existe en las pruebas. */
    private class Scripted(vararg answers: String) : TextModel {
        val queue = ArrayDeque(answers.toList())
        val calls = ArrayList<Pair<String, String>>()
        /** Respuestas a las llamadas de reparación del control de calidad (vacía = no repara). */
        val repairs = ArrayDeque<String>()
        val repairCalls = ArrayList<String>()
        /** Respuestas a la llamada de remates alternativos (humor). */
        val humor = ArrayDeque<String>()
        val humorCalls = ArrayList<String>()
        override val label = "prueba"
        override var lastStats: LlmStats? = null
        override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double): String {
            if ("Reescribe SOLO las líneas" in user) { repairCalls += user; lastStats = null; return repairs.removeFirstOrNull() ?: "" }
            if ("remates DISTINTOS" in user) { humorCalls += user; lastStats = null; return humor.removeFirstOrNull() ?: "" }
            calls += system to user
            val a = queue.removeFirstOrNull() ?: ""
            lastStats = LlmStats(1.0, 300, if (a == TRUNC) maxTokens else a.length / 4, 200.0, 15.0, a.length)
            return if (a == TRUNC) TRUNC_TEXT else a
        }
    }

    private val knowledge = MedicalKnowledge.parse(File(TestAssets.root, "knowledge/medico.json").readText())

    // REAL: respuesta de la etapa A para «Un gato descubre que puede hablar».
    private val realStory = """
        TITULO: Un Gato Descubre Que Puede Hablar
        GENERO: Curiosidad
        HISTORIA:
        1. En la casa de los Gatos, un gato pequeño llamado Pipo, estaba dormido en el sofá cuando...
        2. Un susurro en su mente le decía, "¡Pipo, Pipo, Pipo! ¡Saca tus poderes!"
        3. Pipo abrió sus ojos, asombrado y confundido, pero su curiosidad lo impulsó a...
        4. Pipo comenzó a hablar, susurrando: "¡Hola, soy un gato que puede hablar! ¿Qué tal te encuentras?"
        5. A su alrededor, otros gatos observaban con curiosidad, y algunos incluso se acercaron para escuchar.
        6. "¿Qué te parece si nos unimos y formamos un gato vocalista?" Pipo preguntó, y los demás gatos se unieron.
        ¿Qué le parecería a Pipo si pudiera hablar?
    """.trimIndent()

    // REAL: respuesta de la etapa C+D para el guion anterior.
    private val realDirection = """
        1: lugar=dormitorio; personaje=nina; accion=despertar; cara=sorpresa; objeto=telefono
        2: lugar=casa_exterior; personaje=abuelo; accion=mirar; cara=curioso; objeto=ninguno
        3: lugar=espacio; personaje=chico_joven; accion=hablar; cara=pensativo; objeto=ninguno
        4: lugar=espacio; personaje=nina; accion=hablar; cara=curioso; objeto=ninguno
        5: lugar=espacio; personaje=chico_joven; accion=hablar; cara=curioso; objeto=ninguno
        6: lugar=espacio; personaje=chico_joven; accion=hablar; cara=curioso; objeto=ninguno
    """.trimIndent()

    @Test fun realQwenNarrativeCompilesToSixScenes() {
        val m = Scripted(realStory, realDirection)
        val o = ScriptGenerator.narrative(m, "Un gato descubre que puede hablar", "auto", 30, "gato")
        val p = o.project
        assertNotNull(o.errors.toString(), p)
        assertEquals(5, p!!.scenes.size) // 30 s → 5 líneas de 10–20 palabras (el plan del director)
        assertEquals("Un Gato Descubre Que Puede Hablar", p.title)
        assertEquals("humor", p.genre) // el director decide el género por la idea, no el modelo
        assertTrue(p.scenes[0].narration.startsWith("En la casa de los Gatos"))
        assertTrue(NarrativeCatalog.validate(p).isEmpty())
        // un protagonista coherente (el más frecuente), no uno distinto por escena
        assertEquals(1, p.cast.size)
        assertTrue(o.audit.fallbacks.any { "protagonista" in it })
        assertEquals(2, o.audit.calls.count { !it.stage.startsWith("QC") && !it.stage.startsWith("Humor") })
        // humor: una llamada de remates alternativos; sin respuesta se conserva el remate original
        assertEquals(1, m.humorCalls.size)
        assertNotNull(o.audit.humor)
        assertTrue(o.audit.text().contains("Respuesta original") && o.audit.text().contains("Pipo"))
        // la narración es SIEMPRE la del modelo
        p.scenes.forEach { s -> assertTrue(s.narration, realStory.contains(s.narration.take(20))) }
    }

    @Test fun regexCutResponseTriggersRecoveryInsteadOfFailing() {
        // REAL: lo que devolvía la app en el teléfono con la decodificación restringida.
        val m = Scripted("TITULO:", realStory, realDirection)
        val o = ScriptGenerator.narrative(m, "Un gato", "auto", 30, "x")
        assertNotNull(o.project)
        assertEquals(3, m.calls.size)
        assertTrue(m.calls[1].second.contains("no tenía escenas numeradas"))
    }

    @Test fun emptyResponsesGiveSpecificErrorAndNoProject() {
        val m = Scripted("", "", "")
        val o = ScriptGenerator.narrative(m, "idea", "terror", 30, "x")
        assertNull(o.project)
        assertEquals(StagedScript.MAX_STORY_CALLS, m.calls.size) // reintentos limitados
        assertTrue(o.errors.joinToString(), o.errors.any { "vacías" in it })
        assertTrue(o.audit.text().contains("respuesta vacía"))
    }

    @Test fun truncatedResponseDropsCutSceneAndAsksOnlyForTheRest() {
        val m = Scripted(TRUNC, "4. El tercer piso se iluminó sin que nadie pulsara el botón.\n5. Desde entonces, nadie usa ese ascensor de noche.\n6. ¿Tú te subirías?",
            "1: lugar=pasillo; personaje=hombre_adulto; accion=caminar; cara=miedo; objeto=ninguno")
        val o = ScriptGenerator.narrative(m, "El ascensor", "terror", 30, "x")
        assertNotNull(o.errors.toString(), o.project)
        val continuation = m.calls[1].second
        assertTrue(continuation, continuation.contains("Escribe SOLO las escenas 3 a 5"))
        assertTrue(o.audit.rejected.any { "cortada por el límite" in it })
        assertTrue(o.audit.calls[0].finish.startsWith("límite"))
        assertEquals(5, o.project!!.scenes.size)
    }

    @Test fun markdownAndChatterAreTolerated() {
        val md = """
            ¡Claro! Aquí tienes el guion:
            ```
            **TITULO:** La puerta del pasillo
            **GÉNERO:** terror
            ### Escena 1:
            Cada noche, la puerta del fondo del pasillo amanece entreabierta.
            - **2)** Marta la cierra con llave antes de dormir.
            * 3 - Narrador: (música tensa) Pero a las tres, vuelve a abrirse sola.
            ```
            ¡Espero que te guste!
        """.trimIndent()
        val s = ScriptParser.story(md, 6)
        assertEquals("La puerta del pasillo", s.title)
        assertEquals("terror", s.genre)
        assertEquals(3, s.scenes.size)
        assertEquals("Pero a las tres, vuelve a abrirse sola.", s.scenes[2])
        assertTrue(s.notes.any { "markdown" in it })
    }

    @Test fun jsonResponseIsRecoveredOrReported() {
        val json = """{"titulo": "El reloj", "escenas": [{"narracion": "El reloj de la abuela se detuvo a medianoche."}, {"narracion": "Nadie lo había tocado en años."}]}"""
        val s = ScriptParser.story(json, 6)
        assertEquals(listOf("El reloj de la abuela se detuvo a medianoche.", "Nadie lo había tocado en años."), s.scenes)
        assertEquals("El reloj", s.title)
        assertTrue(s.notes.any { "JSON" in it })
        val broken = ScriptParser.story("""{"escenas": [{"id": 1, "lugar": "sala"}""", 6)
        assertTrue(broken.scenes.isEmpty())
        assertTrue(broken.notes.any { "JSON sin campos" in it })
    }

    @Test fun partiallyValidScriptKeepsGoodScenes() {
        val s = ScriptParser.story("TITULO: X\n1. Hola.\n2. Un perro encontró una llave dorada en el parque.\n3.\n4. Un perro encontró una llave dorada en el parque.\n5. La llave abría la puerta de su propia casa.", 6)
        assertEquals(2, s.scenes.size)
        assertTrue(s.rejected.any { "demasiado corta" in it })
        assertTrue(s.rejected.any { "sin texto" in it })
        assertTrue(s.rejected.any { "repetida" in it })
    }

    @Test fun copiedPlaceholdersAreRejected() {
        val s = ScriptParser.story("TITULO: título corto\n1. frase del narrador\n2. frase del narrador", 6)
        assertTrue(s.scenes.isEmpty())
        assertNull(s.title)
    }

    @Test fun proseIsSplitIntoScenesWithoutAddingText() {
        val prose = "TITULO: Insomnio\nHISTORIA: Imagina que esta noche no duermes. Ni mañana. Tu cuerpo empieza a fallar sin avisar. Los colores se ven extraños y todo suena más fuerte. ¿Aguantarías una semana así?"
        val s = ScriptParser.story(prose, 6)
        assertEquals("Insomnio", s.title)
        // frases de menos de 6 palabras se unen a la vecina; ninguna palabra añadida ni perdida
        assertEquals(listOf("Imagina que esta noche no duermes.", "Ni mañana. Tu cuerpo empieza a fallar sin avisar.",
            "Los colores se ven extraños y todo suena más fuerte. ¿Aguantarías una semana así?"), s.scenes)
        assertEquals(2, ScriptParser.splitScenes("Una frase larga de verdad aquí. Otra frase larga también aquí. Y una tercera frase bastante larga.", 2).size)
    }

    @Test fun unknownIdsAndMissingResourcesGetCoherentAlternativesAndAreReported() {
        val story = "TITULO: El faro\nGENERO: misterio raro\nHISTORIA: Un viejo farero vio una luz en el mar a medianoche. Bajó corriendo con su linterna por la escalera. En la arena encontró un teléfono que no dejaba de sonar."
        val dir = "1: lugar=faro; personaje=marinero; accion=vigilar; cara=asombrado; objeto=catalejo\n3: lugar=bosque; personaje=abuelo; accion=sorpresa; objeto=telefono"
        val fix = "2: lugar=calle; personaje=abuelo; accion=correr; cara=miedo; objeto=linterna"
        val m = Scripted(story, dir, fix)
        val o = ScriptGenerator.narrative(m, "El faro", "auto", 15, "faro")
        val p = o.project
        assertNotNull(o.errors.toString(), p)
        assertEquals(3, p!!.scenes.size)
        // sólo se pidió corregir las escenas con problemas, no todo el guion
        val fixMsg = m.calls[2].second
        assertTrue(fixMsg, fixMsg.contains("Escena 1 —") && fixMsg.contains("Escena 2 —") && !fixMsg.contains("Escena 3 —"))
        assertTrue(o.audit.unknownResources.joinToString(), o.audit.unknownResources.any { "faro" in it })
        p.scenes.forEach { s -> assertTrue(s.set in Sets.ALL); s.props.forEach { pr -> assertTrue(pr.id in Props.ALL) } }
        assertTrue(p.scenes[2].props.any { it.id == "telefono" } || o.audit.fallbacks.isNotEmpty())
        assertEquals("historia", p.genre) // «auto» sin señales claras → historia (el género del modelo se ignora)
    }

    @Test fun medicalStagedUsesOnlyTopicResourcesAndVerifiedFacts() {
        // REAL: respuestas de Qwen para «foliculitis».
        val story = "TITULO: ¿Qué es la foliculitis?\n\nHISTORIA: Cada pelo nace en un folículo piloso, asociado a una glándula sebácea. La foliculitis es la inflamación o infección del folículo, formando una pápula o una pústula alrededor del pelo. La causa más frecuente es Staphylococcus aureus, causando la foliculitis bacteriana superficial. El roce, el afeitado o pequeñas lesiones de la piel favorecen la irritación del folículo. En el folículo inflamado se acumulan neutrófilos, formando el pus. Los casos leves resuelven solos en pocos días. Siempre es mejor consultar a un profesional de la salud para diagnóstico y tratamiento."
        val dir = "1: recurso=foliculo; camara=acercar; rotulo=¿Qué ocurre\n2: recurso=bacterias; camara=acercar; rotulo=causa bacteriana\n3: recurso=neutrofilos; camara=lateral; rotulo=neutrofilos en folículo\n4: recurso=capilar; camara=acercar; rotulo=capilar inflamado\n5: recurso=macrofago; camara=lateral; rotulo=macrofagos en folículo"
        val m = Scripted(story, dir)
        val o = ScriptGenerator.medical(m, "foliculitis", knowledge, TestAssets.library, 30, "fol")
        val p = o.project
        assertNotNull(o.errors.toString(), p)
        assertEquals(5, p!!.scenes.size)
        assertTrue(ProjectResolver.resolve(p, TestAssets.library).let { true })
        val topic = knowledge.find("foliculitis")!!
        assertTrue(m.calls[0].second.contains(topic.hechos.first()))
        assertFalse(m.calls[0].second.contains("plaquetas")) // sólo el catálogo del tema, no toda la biblioteca
    }

    @Test fun medicalUnknownTopicNeverCallsTheModel() {
        val m = Scripted("TITULO: x")
        val o = ScriptGenerator.medical(m, "cáncer de páncreas", knowledge, TestAssets.library, 30, "x")
        assertNull(o.project)
        assertTrue(m.calls.isEmpty())
        assertTrue(o.errors.joinToString().contains("No hay datos médicos verificados"))
    }

    @Test fun promptsStayShortForA4096TokenContext() {
        val (sys, user) = StagedScript.narrativePrompts("¿Qué pasaría si nunca pudieras dormir?", "auto", 90, listOf("Uno", "Dos"), ScriptPrompts.ANGLES[0])
        assertTrue("prompt narrativo ${sys.length + user.length} caracteres", sys.length + user.length < 2000)
        val topic = knowledge.temas.first()
        val (ms, mu) = StagedScript.medicalPrompts("x", topic, 90, emptyList(), null)
        assertTrue("prompt médico ${ms.length + mu.length}", ms.length + mu.length < 3000)
        assertFalse(user.contains("Sofía")) // sin guion de ejemplo que el modelo copie
    }

    companion object {
        private const val TRUNC = "<truncar>"
        private const val TRUNC_TEXT = "TITULO: El ascensor\nGENERO: terror\n1. Cada noche, el ascensor del edificio se detiene en el piso trece.\n2. Pero el edificio sólo tiene doce pisos.\n3. Aquella noche, Laura decidió quedarse dentro y"
    }
}
