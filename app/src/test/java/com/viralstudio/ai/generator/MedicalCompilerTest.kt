package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.ProjectResolver
import com.viralstudio.ai.engine.project.ProjectValidator
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.production.MedicalPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MedicalCompilerTest {
    private val knowledge = MedicalKnowledge.parse(File(TestAssets.root, "knowledge/medico.json").readText())
    private val library = TestAssets.library

    private val script = """
        Aquí está tu guion médico:
        TEMA: cicatrización
        TITULO: ¿Cómo cicatriza una herida?
        ESCENA: recurso=piel; camara=zoom; rotulo=Te cortas
        NARRA: Te haces un corte y tu cuerpo empieza a *repararlo*.
        ESCENA: recurso=histologia.coagulo; camara=girar; rotulo=Fase 1
        EXTRA: plaquetas, dragones
        NARRA: Las *plaquetas* y la fibrina forman un coágulo. Esto ocurre en 7 segundos exactos.
        ESCENA: recurso=unicornio; camara=lateral; rotulo=Fase 4
        NARRA: La cicatriz recupera cerca del *80 %* de la resistencia. El 99 % de la gente lo ignora.
        ESCENA: recurso=instrumental.aposito; camara=alejar
        NARRA: Si la herida es profunda o se infecta, consulta a un profesional.
    """.trimIndent()

    @Test
    fun knowledgeBaseResourcesExistAndHaveSources() {
        assertTrue(knowledge.temas.size >= 3)
        for (t in knowledge.temas) {
            assertTrue(t.id, t.fuentes.isNotEmpty() && t.hechos.isNotEmpty())
            t.recursos.forEach { assertNotNull("${t.id}: $it", library.item(it)) }
        }
        assertEquals("foliculitis", knowledge.find("¿Por qué se inflama un pelo encarnado?")?.id)
        assertEquals("regeneracion_nerviosa", knowledge.find("cómo se regenera un nervio")?.id)
        assertNull(knowledge.find("¿Cuántos huesos tiene un tiburón?"))
    }

    @Test
    fun compilesValidMedicalProjectAndRemovesUnverifiedNumbers() {
        val r = MedicalCompiler.compile(script, knowledge, library, MedicalCompiler.Options(id = "herida-ia"))
        assertTrue(r.errors.joinToString(), r.ok)
        val p = r.project!!
        assertEquals("medico", p.style)
        assertEquals("cicatrizacion", p.meta["tema"])
        assertTrue(p.meta.getValue("fuentes").contains("NBK470443"))
        val resolved = ProjectResolver.resolve(p, library)
        assertEquals(emptyList<Any>(), resolved.errors)
        assertEquals(emptyList<Any>(), ProjectValidator.validate(resolved.project))
        assertEquals("histologia.piel_corte", p.scenes[0].nodes[0].component)
        assertEquals(listOf("histologia.coagulo", "histologia.plaquetas"), p.scenes[1].nodes.mapNotNull { it.component })
        // "7 segundos" y "99 %" no están en los hechos verificados → frases eliminadas
        assertFalse(p.scenes[1].narration.contains("7"))
        assertTrue(p.scenes[1].narration.contains("plaquetas"))
        assertTrue(p.scenes[2].narration.contains("80"))
        assertFalse(p.scenes[2].narration.contains("99"))
        val w = r.warnings.joinToString("\n")
        assertTrue(w, "dragones" in w && "unicornio" in w && "cifras no verificadas" in w && "revísala" in w)
        File("build/preview-data").apply { mkdirs() }.resolve("medico-ia.json")
            .writeText(com.viralstudio.ai.engine.project.ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), p))
        // Encaja con el plan de narración médica (subtítulos y duraciones)
        val plan = MedicalPlan.plan(p, p.scenes.map { null })
        assertEquals(p.scenes.size, plan.project.scenes.size)
    }

    @Test
    fun refusesTopicsWithoutVerifiedData() {
        val r = MedicalCompiler.compile("TEMA: cancer\nESCENA: recurso=histologia.nervio\nNARRA: Hola.", knowledge, library, MedicalCompiler.Options(id = "x"))
        assertNull(r.project)
        assertTrue(r.errors.single().contains("No hay datos médicos verificados"))
    }

    @Test
    fun numericClaimsDetectDigitsAndWords() {
        assertEquals(setOf("80", "21", "1"), NumericClaims.numbers("80 %, día 21, 1 año"))
        assertEquals(setOf("3"), NumericClaims.numbers("Tres veces"))
        val (txt, removed) = NumericClaims.filter("Crece despacio. Unos cincuenta milímetros al día.", setOf("1", "3"))
        assertEquals("Crece despacio.", txt)
        assertEquals(listOf("50"), removed)
    }

    /** Modelo de prueba que responde guiones fijos: verifica el reintento con los errores. */
    private class ScriptedModel(vararg val answers: String) : TextModel {
        override val label = "prueba"
        val prompts = ArrayList<String>()
        override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int): String {
            prompts += user; return answers[(prompts.size - 1).coerceAtMost(answers.size - 1)]
        }
    }

    @Test
    fun generatorRetriesWithErrorsAndNeverCallsModelForUnknownTopic() {
        val m = ScriptedModel("No sé.", File(TestAssets.root, "guiones/la-llamada-perdida.txt").readText())
        val r = ScriptGenerator.narrative(m, "una historia de terror con un teléfono", "terror", 30, "t1")
        assertNotNull(r.errors.joinToString(), r.project)
        assertEquals(2, m.prompts.size)
        assertTrue(m.prompts[1].contains("no era válida"))

        val none = ScriptedModel(script)
        val med = ScriptGenerator.medical(none, "¿Por qué los gatos ronronean?", knowledge, library, 40, "m1")
        assertNull(med.project)
        assertTrue(none.prompts.isEmpty())

        val ok = ScriptGenerator.medical(ScriptedModel(script), "¿Cómo cicatriza una herida?", knowledge, library, 40, "m2")
        assertNotNull(ok.errors.joinToString(), ok.project)
        val prompt = ScriptPrompts.medical("x", knowledge.temas[0], library, 40)
        assertTrue(prompt.system.contains("HECHOS VERIFICADOS") && prompt.system.contains("80 %"))
    }
}
