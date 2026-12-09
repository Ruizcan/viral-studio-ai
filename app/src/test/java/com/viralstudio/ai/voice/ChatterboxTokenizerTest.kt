package com.viralstudio.ai.voice

import com.viralstudio.ai.voice.chatterbox.CbManifest
import com.viralstudio.ai.voice.chatterbox.CbPackage
import com.viralstudio.ai.voice.chatterbox.CbSampler
import com.viralstudio.ai.voice.chatterbox.CbTables
import com.viralstudio.ai.voice.chatterbox.CbText
import com.viralstudio.ai.voice.chatterbox.CbTokenizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El tokenizador en Kotlin debe dar los MISMOS ids que `tokenizers` (Python) con el archivo original. */
class ChatterboxTokenizerTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource("chatterbox/$name")!!.readText(Charsets.UTF_8)

    @Test
    fun sameIdsAsOriginalTokenizer() {
        val tok = CbTokenizer(res("tokenizer.json"))
        val cases = Json.parseToJsonElement(res("tokenizer-fixture.json")).jsonArray
        assertTrue(cases.size >= 7)
        for (c in cases) {
            val o = c.jsonObject
            val text = o["text"]!!.jsonPrimitive.content
            assertEquals(o["normalized"]!!.jsonPrimitive.content, CbText.normalize(text))
            val expected = o["ids"]!!.jsonArray.map { it.jsonPrimitive.int }
            assertEquals("ids de «$text»", expected, tok.encode(text, "es").toList())
        }
        // La autocomprobación que se ejecuta en el teléfono debe pasar con el archivo original.
        assertEquals(null, tok.selfTest())
    }

    @Test
    fun noRegexFlagsUnsupportedOnAndroid() {
        // Android no admite Pattern.UNICODE_CHARACTER_CLASS (fallo real en el 2303ERA42L): el motor
        // Chatterbox no debe usar expresiones regulares con flags de la JVM.
        val dir = java.io.File("src/main/java/com/viralstudio/ai/voice/chatterbox")
        val src = dir.listFiles()!!.filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue(src.isNotEmpty())
        assertTrue("UNICODE_CHARACTER_CLASS" !in src.replace("`Pattern.UNICODE_CHARACTER_CLASS`", ""))
        assertTrue("Pattern.compile" !in src)
    }

    @Test
    fun samplerHonoursCfgMinPAndRepetition() {
        val v = 6
        // cond favorece el token 2; uncond favorece el 3: la CFG debe empujar aún más hacia el 2.
        val logits = floatArrayOf(0f, 0f, 5f, 4f, 0f, 0f, 0f, 0f, 3f, 5f, 0f, 0f)
        val s = CbSampler(cfgWeight = 0.5f, temperature = 0.8f, minP = 0.05f, topP = 0.95f, repetitionPenalty = 1.2f, seed = 7)
        val picks = (0 until 200).map { s.next(logits, v, setOf()) }
        assertTrue(picks.all { it == 2 || it == 3 })
        assertTrue(picks.count { it == 2 } > picks.count { it == 3 })
        // Con penalización fuerte sobre el 2 deja de ser el favorito.
        val s2 = CbSampler(0f, 1f, 0f, 1f, 100f, 1)
        val picks2 = (0 until 200).map { s2.next(logits, v, setOf(2)) }
        assertTrue(picks2.count { it == 3 } > picks2.count { it == 2 })
    }

    @Test
    fun halfFloatAndManifest() {
        assertEquals(1f, CbTables.halfToFloat(0x3c00.toShort()))
        assertEquals(-2f, CbTables.halfToFloat(0xc000.toShort()))
        assertEquals(0.5f, CbTables.halfToFloat(0x3800.toShort()))
        assertEquals(6.1035156e-5f, CbTables.halfToFloat(0x0400.toShort()))
        assertEquals(5.9604645e-8f, CbTables.halfToFloat(0x0001.toShort()))
        val m: CbManifest = CbPackage.parse("""{"format":1,"id":"x","model":"m","voices":[{"id":"a","label":"A"}],"files":{"tables.f16":{"sha256":"00","bytes":4}},"extra":1}""")
        assertEquals("a", m.voices.single().id)
        assertEquals(4L, m.files.getValue("tables.f16").bytes)
    }
}
