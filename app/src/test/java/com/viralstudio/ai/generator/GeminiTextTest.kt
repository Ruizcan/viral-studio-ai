package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.narrative.story.SkillLibrary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Cliente de texto de Gemini con un transporte falso: comprueba el formato de las peticiones,
 * la lectura de respuestas, el límite diario y el flujo del guion. NO llama a la red; la calidad
 * real de Gemini sólo se puede valorar con la comparación en la app (ver docs/HIBRIDO.md).
 */
class GeminiTextTest {

    private class Budget(override val limit: Int) : QuotaBudget {
        var n = 0
        override fun used() = n
        override fun tryAcquire(): Boolean = if (n < limit) { n++; true } else false
    }

    private class Fake(val answer: (path: String, body: JsonObject) -> String) : GeminiTransport {
        val posts = ArrayList<Pair<String, JsonObject>>()
        override fun post(path: String, body: String, timeoutMs: Int): String {
            val o = Json.parseToJsonElement(body).jsonObject
            posts += path to o
            return answer(path, o)
        }
        override fun get(path: String, timeoutMs: Int) = "{}"
    }

    private fun reply(text: String) = buildJsonObject {
        put("candidates", buildJsonArray {
            add(buildJsonObject {
                put("content", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", text) }) }) })
                put("finishReason", "STOP")
            })
        })
        put("usageMetadata", buildJsonObject { put("promptTokenCount", 900); put("candidatesTokenCount", 300) })
    }.toString()

    private val library = SkillLibrary.load { p -> File(TestAssets.root, p).takeIf { it.isFile }?.readText() }

    @Test fun requestBodyUsesSchemaWithoutSearchAndSearchWithoutSchema() {
        val schema = GeminiStory.schema(humor = false)
        val a = Json.parseToJsonElement(GeminiText.requestBody("s", "u", 0.9, 2048, 7, schema)).jsonObject
        val cfg = a["generationConfig"]!!.jsonObject
        assertEquals("application/json", cfg["responseMimeType"]!!.jsonPrimitive.content)
        assertEquals(7, cfg["seed"]!!.jsonPrimitive.content.toInt())
        assertNull(a["tools"])
        val b = Json.parseToJsonElement(GeminiText.requestBody("s", "u", 0.9, 2048, 7, schema, grounding = true)).jsonObject
        assertNull(b["generationConfig"]!!.jsonObject["responseSchema"])
        assertNotNull((b["tools"] as JsonArray)[0].jsonObject["google_search"])
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", GeminiText.path("gemini-3.5-flash-lite"))
    }

    @Test fun parseSkipsThoughtsAndReadsGrounding() {
        val r = GeminiText.parse("""{"candidates":[{"content":{"parts":[{"text":"pensando","thought":true},{"text":"{\"a\":1}"}]},"finishReason":"STOP",
            "groundingMetadata":{"groundingChunks":[{"web":{"uri":"https://ejemplo.org","title":"Ejemplo"}}],
            "groundingSupports":[{"segment":{"text":"dato"},"groundingChunkIndices":[0]}]}}],
            "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"thoughtsTokenCount":3}}""")
        assertEquals("{\"a\":1}", r.text)
        assertEquals(3, r.thoughtTokens)
        assertEquals("https://ejemplo.org", r.grounding.single().second.single().uri)
        assertEquals(1, GeminiText.extractJson("```json\n{\"x\":1}\n```")!!["x"]!!.jsonPrimitive.content.toInt())
        val models = GeminiText.parseModels("""{"models":[{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},{"name":"models/text-embedding","supportedGenerationMethods":["embedContent"]}]}""")
        assertEquals(listOf("gemini-3.5-flash-lite"), models.map { it.first })
    }

    @Test fun dailyLimitStopsBeforeCallingAndNeverSwitchesProvider() {
        val fake = Fake { _, _ -> reply("hola") }
        val m = GeminiTextModel(fake, "gemini-3.5-flash-lite", Budget(1))
        assertEquals("hola", m.generate("s", "u", null, 1, 100, 0.5))
        val e = runCatching { m.generate("s", "u", null, 1, 100, 0.5) }.exceptionOrNull() as RemoteModelException
        assertEquals(RemoteModelException.Kind.QUOTA, e.kind)
        assertEquals(1, fake.posts.size) // la segunda no llegó a la red
    }

    @Test fun storyWithSupportedFactNeedsOneRequestAndKeepsDirections() {
        val fake = Fake { _, body ->
            val user = body["contents"].toString()
            val n = Regex("exactamente (\\d+) líneas").find(user)?.groupValues?.get(1)?.toInt()
                ?: return@Fake reply("{\"lineas\":[]}") // corrección de calidad: aquí no cambia nada
            val lines = buildJsonArray {
                for (i in 0 until n) add(buildJsonObject {
                    if (i == 1) { put("texto", "El cielo es azul porque la atmósfera dispersa más la luz azul que la roja, en todas direcciones."); put("tipo", "hecho"); put("hecho", "cielo-01") }
                    else { put("texto", "Imagina que miras hacia arriba una tarde cualquiera y algo cambia en la escena número ${i + 1} de tu vida."); put("tipo", "ninguna") }
                    put("lugar", "parque"); put("personaje", "nina"); put("accion", "mirar"); put("cara", "curioso")
                })
            }
            reply(buildJsonObject { put("titulo", "El cielo"); put("lineas", lines); put("autoevaluacion", "ok") }.toString())
        }
        val m = GeminiTextModel(fake, "gemini-3.5-flash-lite", Budget(10))
        val audit = ScriptAudit("narrativo 2D/2.5D", "Por qué el cielo es azul")
        val st = GeminiScriptProvider(m, library).story(audit, "Por qué el cielo es azul", "curiosidad", 30, emptyList(), 3, emptyList(), emptyList(), emptyList())
        assertNotNull(st)
        assertFalse(st!!.claims!!.summary(), st.claims!!.blocked)
        assertEquals("El cielo", st.title)
        assertEquals("parque", st.directions!![1]!!["lugar"])
        // la skill se eligió y sólo se enviaron hechos relacionados, no toda la biblioteca
        assertTrue(st.skill!!.startsWith("curiosidad/"))
        val sent = fake.posts.first().second.toString()
        assertTrue(sent.contains("cielo-01"))
        assertFalse(sent.contains("sueno-04"))
        assertTrue(fake.posts.size <= 2) // guion + como mucho una corrección de calidad
    }

    @Test fun inventedMedicalClaimIsBlockedWhenRepairKeepsIt() {
        val invented = "Beber agua con limón en ayunas elimina el 90 por ciento de las toxinas del hígado en tres días."
        val fake = Fake { _, body ->
            val user = body["contents"].toString()
            if ("exactamente" in user) {
                val n = Regex("exactamente (\\d+) líneas").find(user)!!.groupValues[1].toInt()
                val lines = buildJsonArray {
                    for (i in 0 until n) add(buildJsonObject {
                        if (i == 1) { put("texto", invented); put("tipo", "opinion") } // intenta esquivar el control
                        else { put("texto", "Esta es una frase de prueba sin datos para la escena número ${i + 1} del video."); put("tipo", "ninguna") }
                        put("lugar", "cocina"); put("personaje", "nina"); put("accion", "hablar")
                    })
                }
                reply(buildJsonObject { put("titulo", "Limón"); put("lineas", lines) }.toString())
            } else reply(buildJsonObject { put("lineas", buildJsonArray { add(buildJsonObject { put("n", 2); put("texto", invented); put("tipo", "hecho") }) }) }.toString())
        }
        val m = GeminiTextModel(fake, "gemini-3.5-flash-lite", Budget(10), oneRequest = false)
        val audit = ScriptAudit("narrativo 2D/2.5D", "El limón y el hígado")
        val st = GeminiScriptProvider(m, library).story(audit, "El limón y el hígado", "medico", 30, emptyList(), 5, emptyList(), emptyList(), emptyList())!!
        assertEquals(2, fake.posts.size) // guion + corrección de la línea marcada (ahorro desactivado)
        val stillThere = st.lines.any { "90" in it }
        if (stillThere) assertTrue("una cifra médica inventada no puede quedar aprobada", st.claims!!.blocked)
        assertTrue(audit.text().contains("Afirmaciones"))
    }

    /** Ahorro de solicitudes (por defecto): sin idea, UNA solicitud trae idea + guion + dirección; sin corrección aparte. */
    @Test fun oneRequestBringsIdeaScriptAndStoryboardTogether() {
        val invented = "Beber agua con limón en ayunas elimina el 90 por ciento de las toxinas del hígado en tres días."
        val fake = Fake { _, body ->
            val user = body["contents"].toString()
            val n = Regex("exactamente (\\d+) líneas").find(user)!!.groupValues[1].toInt()
            assertTrue("el encargo pide proponer la idea", "propón TÚ una idea" in user)
            val required = body["generationConfig"]!!.toString()
            assertTrue("el esquema exige la idea", "\"idea\"" in required)
            val lines = buildJsonArray {
                for (i in 0 until n) add(buildJsonObject {
                    if (i == 1) { put("texto", invented); put("tipo", "hecho") }
                    else { put("texto", "Esta es una frase de prueba sin datos para la escena número ${i + 1} del video."); put("tipo", "ninguna") }
                    put("lugar", "cocina"); put("personaje", "nina"); put("accion", "hablar")
                })
            }
            reply(buildJsonObject { put("idea", "El mito del limón en ayunas"); put("titulo", "Limón"); put("lineas", lines) }.toString())
        }
        val m = GeminiTextModel(fake, "gemini-3.5-flash-lite", Budget(10))
        val audit = ScriptAudit("narrativo 2D/2.5D", "")
        val st = GeminiScriptProvider(m, library).story(audit, "", "medico", 30, emptyList(), 5, emptyList(), emptyList(), emptyList())!!
        assertEquals(1, fake.posts.size)
        assertEquals("El mito del limón en ayunas", st.idea)
        assertEquals("El mito del limón en ayunas", audit.inventedIdea)
        assertTrue(st.directions!!.isNotEmpty())
        assertTrue(audit.text().contains("Ahorro de solicitudes"))
        if (st.lines.any { "90" in it }) assertTrue(st.claims!!.blocked)
    }
}
