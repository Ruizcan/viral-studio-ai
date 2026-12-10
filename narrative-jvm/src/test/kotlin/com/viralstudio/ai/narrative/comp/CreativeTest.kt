package com.viralstudio.ai.narrative.comp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CreativeTest {
    private fun ref() = CompCatalog.parse(File("src/main/assets/productions/humano-sin-telefono.json").readText())

    @Test fun directorPicksFormatFromTheIdea() {
        assertEquals("falso_documental", CreativeDirector.direct("Documental de naturaleza sobre el humano sin teléfono, una especie en peligro").skill.id)
        val q = CreativeDirector.direct("qué pasaría si dejaras de dormir una semana")
        assertEquals("¿Qué pasaría si dejaras de dormir una semana?", q.questionFirst)
        assertTrue(q.skill.id in setOf("situacion_hipotetica", "supervivencia_hipotetica", "simulacion_anatomica", "progresion_temporal", "transformacion_corporal"))
        for (s in ProductionSkills.ALL) assertTrue(s.id, s.examples.isNotEmpty() && s.quality.isNotEmpty() && s.avoid.isNotEmpty() && s.hooks.isNotEmpty())
        assertEquals(15, ProductionSkills.ALL.size)
        val (sys, user) = CreativeDirector.prompts(q)
        assertTrue(sys.contains("JSON")); assertTrue("prompt de ${user.length + sys.length} caracteres", user.length + sys.length < 5000); assertTrue(user.contains(q.questionFirst!!)); assertTrue(user.contains("bus_interior"))
    }

    @Test fun criticApprovesTheReferenceAndExplainsRejections() {
        val r = CreativeCritic.review(ref())
        assertTrue(r.summary(), r.approved)
        // la misma producción con todos los planos iguales (persona hablando en el estudio) se rechaza
        val p = ref()
        val flat = p.copy(shots = p.shots.map { s -> s.copy(camera = "medio", comp = ShotComp("estudio", elements = listOf(Element(id = "humano", kind = "actor", ref = "humano", action = "hablar")), camera = listOf(CamKey(type = "medio")))) })
        val bad = CreativeCritic.review(flat)
        assertFalse(bad.approved)
        assertTrue(bad.summary(), bad.issues.any { "hablando" in it.text } && bad.issues.any { "variedad" in it.text })
        // la idea hipotética exige que el guion empiece con la pregunta
        assertTrue(CreativeCritic.review(ref(), idea = "¿Qué pasaría si no existieran los relojes?").issues.any { "pregunta" in it.text })
    }

    @Test fun composerBuildsValidShotsFromAStoryboardDraft() {
        val draft = """
        Esto es texto que el modelo añadió antes. {"concept":{"title":"La planta que quería ser gato","format":"objetos_personificados","genre":"humor","narrator":"Narrador íntimo y tierno, como de cuento","humor":"una planta imita a un gato con total seriedad"},
         "script":"[warm] En esta casa vive una planta con un sueño imposible. [whispers] Todas las noches... observa al gato. [building suspense] Un día decide intentarlo: se estira al sol, junto a la ventana. [shocked] Y entonces el gato la mira. [dramatic pause] [deadpan] Desde ese día, la planta exige su comida a las seis.",
         "cast":{"dueno":{"preset":"mujer_adulta","name":"la dueña de la casa"}},"protagonist":"dueno","music":"humor",
         "shots":[
          {"id":"casa","anchor":"En esta casa vive","intent":"presentar","setting":"sala de estar","characters":["dueno"],"objects":["maceta"],"action":"lee sentada en el sofá","camera":"general","label":"Una planta normal"},
          {"id":"noche","anchor":"Todas las noches","intent":"obsesión","setting":"sala de noche","characters":["dueno"],"objects":["maceta","lámpara"],"action":"duerme","camera":"escondida","cameraMove":"acercar"},
          {"id":"intento","anchor":"Un día decide intentarlo","intent":"el intento","setting":"sala","characters":["dueno"],"objects":["maceta"],"action":"mira sorprendida","camera":"detalle","beat":{"word":"junto a la ventana","camera":"lenta"}},
          {"id":"gato","anchor":"Y entonces el gato","intent":"tensión","setting":"pasillo","characters":["dueno"],"objects":[],"action":"se asusta","camera":"primer_plano"},
          {"id":"remate","anchor":"Desde ese día","intent":"remate","setting":"cocina","characters":["dueno"],"objects":["taza de café","reloj"],"action":"bebe café","camera":"comparacion","label":"Comida: 6:00","sfx":[{"id":"golpe_comico","word":"a las seis"}]}
         ]}
        """
        val p0 = CreativeDirector.parseDraft(draft)
        val c = ShotComposer.compose(p0)
        assertEquals(c.notes.joinToString(), 0, c.notes.size)
        val p = c.production
        assertEquals(listOf("sala", "dormitorio", "sala", "pasillo", "cocina"), p.shots.map { it.comp.stage })
        assertEquals("noche", p.shots[1].comp.time)
        assertTrue(p.shots[4].comp.elements.first().wear.contains("reloj_pulsera"))
        assertEquals("cafe", p.shots[4].comp.elements.first().hold)
        assertEquals(listOf<String>(), CompCatalog.validate(p))
        // la historia habla de un gato que el motor no sabe dibujar y de una planta que no siempre
        // está en cuadro: NO se aprueba aunque el JSON sea válido
        val r = CreativeCritic.review(p)
        assertFalse(r.summary(), r.approved)
        assertTrue(r.summary(), r.issues.any { "«gato»" in it.text })
        // la IA nombra un objeto inexistente → se informa, no se inventa
        val miss = ShotComposer.compose(p0.copy(shots = p0.shots.mapIndexed { i, s -> if (i == 0) s.copy(objects = listOf("dragón de cristal")) else s }))
        assertTrue(miss.notes.any { "dragón de cristal" in it })
    }

    @Test fun storyboardFromAPastedScriptWithoutAI() {
        val script = ref().script
        assertTrue(CreativeDirector.isScript(script))
        val brief = CreativeDirector.direct(ActingScript.parse(script).spoken)
        val d = StoryboardDrafter.draft(script, brief, "El humano sin teléfono (automático)")
        val c = ShotComposer.compose(d)
        assertEquals(listOf<String>(), CompCatalog.validate(c.production))
        assertTrue(ProductionPlan(c.production).errors.isEmpty())
        val types = c.production.shots.map { it.comp.camera.first().type }
        assertTrue(types.zipWithNext().none { (a, b) -> a == b })
        File("build/preview-data").mkdirs()
        File("build/preview-data/auto-humano.json").writeText(CompCatalog.encode(c.production))
        File("build/preview-data/auto-humano.critica.txt").writeText(CreativeCritic.review(c.production, null, c.notes).summary())
    }
}
