package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.ProjectResolver
import com.viralstudio.ai.engine.project.ProjectValidator
import com.viralstudio.ai.engine.project.TestAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El plan de estas pruebas está ESCRITO A MANO con el formato que se pide a Gemini/Qwen: en
 * este entorno no hay clave de Gemini ni modelo local. Lo que se prueba es la expansión
 * determinista, la validación de referencias y el diagnóstico de recursos que faltan.
 */
class DirectorPlanTest {
    private val planJson = """
        Aquí tienes el plan:
        ```json
        {"title": "Por qué frena el tráfico", "world": "ciudad_dia", "lighting": "sol",
         "lines": ["Basta un coche que frena para crear un atasco.", "Los de atrás frenan un poco más fuerte.", "Y la onda de frenado viaja hacia atrás."],
         "keywords": ["atasco", "onda"],
         "cast": [{"id": "coches", "kind": "auto", "count": 5, "moving": true}, {"id": "torres", "kind": "edificio", "count": 4},
                  {"id": "dragon", "kind": "dragon"}, {"id": "arboles", "kind": "arbol", "count": 2}],
         "beats": [
           {"line": 0, "shot": "general", "subject": "coches", "graphic": "titulo", "text": "La onda de frenado"},
           {"line": 0, "phrase": "frena", "action": "detener", "target": "coches1"},
           {"line": 1, "shot": "seguimiento", "subject": "coches2", "graphic": "velocimetro", "speedOf": "coches3"},
           {"line": 1, "phrase": "frenan", "action": "detener", "target": "coches"},
           {"line": 2, "shot": "cenital", "subject": "coches", "graphic": "flecha", "follow": "coches5", "text": "hacia atrás"},
           {"line": 2, "action": "volar", "target": "dragon"},
           {"line": 7, "shot": "general"},
           {"line": 2, "graphic": "holograma"}
         ]}
        ```
    """.trimIndent()

    @Test fun planExpandsToAValidCompositionWithoutCoordinatesFromTheModel() {
        val text = PlanExpander.extractJson(planJson)
        assertTrue(PlanExpander.isPlan(text))
        val plan = PlanExpander.json.decodeFromString(DirectorPlan.serializer(), text)
        val ex = PlanExpander.expand(plan, TestAssets.library)
        val c = ex.composition
        // Reparto expandido: 5 coches circulando por carriles alternos, 4 edificios, 2 árboles de biblioteca.
        assertEquals(5, c.entities.count { it.follow != null })
        assertEquals(setOf(2f, -2f), c.entities.mapNotNull { it.follow?.lane }.toSet())
        assertTrue(c.entities.any { it.asset == "lib:naturaleza.arbol" })
        // Diagnóstico honesto de lo que falta o no vale.
        val d = ex.diagnostics.joinToString("\n")
        listOf("'dragon'", "volar", "frase 7", "holograma").forEach { assertTrue("falta '$it' en:\n$d", d.contains(it)) }
        assertTrue(d, ex.diagnostics.none { it.startsWith("Error:") })
        // "detener coches" afecta a los 5, escalonado.
        assertEquals(1 + 5, c.events.count { it.op == "detener" })
        // Compila, valida y el velocímetro lleva la velocidad simulada de coches3.
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val res = ProjectResolver.resolve(out.project, TestAssets.library)
        val errs = res.errors + ProjectValidator.validate(res.project)
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
        val gauge = out.project.scenes.flatMap { it.graphics }.first { it.type == "velocimetro" }
        assertTrue(gauge.items.last().value < 2f)
        assertTrue(out.report.timingEstimated)
    }

    @Test fun promptListsTheClosedVocabulary() {
        val (_, user) = PlanExpander.prompt("Por qué se forman los atascos", 20, TestAssets.library)
        CompositionCompiler.SHOTS.forEach { assertTrue(user.contains(it)) }
        PlanExpander.GRAPHICS.forEach { assertTrue(user.contains(it)) }
        assertTrue(!user.contains("mover_a"))
    }

    @Test fun urbanPlansGetAProceduralCitySoundAndTheNewDataGraphics() {
        val plan = PlanExpander.json.decodeFromString(DirectorPlan.serializer(), """
            {"title": "La señal del GPS", "world": "ciudad_dia", "music": "documental",
             "lines": ["Cada coche envía su posición.", "Entre ellos quedan pocos metros.", "El mapa propone otra ruta."],
             "cast": [{"id": "bus", "kind": "autobus", "moving": true}, {"id": "furgo", "kind": "camioneta", "moving": true},
                      {"id": "mini", "kind": "compacto", "moving": true}],
             "beats": [
               {"line": 0, "shot": "seguimiento", "subject": "bus", "graphic": "ondas", "follow": "bus"},
               {"line": 1, "shot": "medio", "subject": "furgo", "graphic": "distancia", "follow": "furgo", "target": "mini"},
               {"line": 2, "shot": "cenital", "subject": "mini", "graphic": "ruta", "text": "Ruta nueva"},
               {"line": 2, "graphic": "ondas"}
             ]}
        """.trimIndent())
        val ex = PlanExpander.expand(plan, TestAssets.library)
        val c = ex.composition
        assertTrue(ex.diagnostics.joinToString("\n"), ex.diagnostics.none { it.startsWith("Error:") })
        assertTrue(ex.diagnostics.any { it.contains("ondas necesitan 'follow'") })
        assertEquals(listOf("proc:autobus", "proc:camioneta", "proc:compacto"), c.entities.map { it.asset })
        assertTrue(c.city != null)
        assertEquals("documental", c.sound!!.music); assertEquals("trafico", c.sound!!.ambience)
        assertEquals(listOf("ondas", "distancia", "ruta"), c.graphics.map { it.graphic.type })
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val res = ProjectResolver.resolve(out.project, TestAssets.library)
        val errs = res.errors + ProjectValidator.validate(res.project)
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
        assertTrue((out.project.meta["ciudad"] ?: "").isNotEmpty())
        assertTrue(out.sound!!.cues.any { it.id == "cierre" })
    }
}
