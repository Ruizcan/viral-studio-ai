package com.viralstudio.ai.voice

import com.viralstudio.ai.audio.NarrationSplitter
import com.viralstudio.ai.audio.NarrativeAudio
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.audio.VoicePost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Pruebas JVM de la voz: director, tratamiento de audio, división, formato Gemini y caché. */
class VoicePipelineTest {

    private fun tone(seconds: Float, amp: Float, rate: Int = 24_000) = FloatArray((seconds * rate).toInt()) { i -> amp * sin(2 * PI * 220 * i / rate).toFloat() }
    private fun silence(seconds: Float, rate: Int = 24_000) = FloatArray((seconds * rate).toInt())
    private fun cat(vararg parts: FloatArray) = parts.fold(FloatArray(0)) { a, b -> a + b }

    // ---------------------------------------------------------------- director

    @Test fun styleFromKindAndGenre() {
        assertEquals(NarrationDirector.Style.MEDICO, NarrationDirector.styleFor("medico", null))
        assertEquals(NarrationDirector.Style.TERROR, NarrationDirector.styleFor("narrativo", "terror"))
        assertEquals(NarrationDirector.Style.HUMOR, NarrationDirector.styleFor("narrativo", "humor"))
        assertEquals(NarrationDirector.Style.HISTORIA, NarrationDirector.styleFor("narrativo", "historia"))
        assertEquals(NarrationDirector.Style.CURIOSIDAD, NarrationDirector.styleFor("narrativo", "curiosidad"))
    }

    @Test fun directionRolesAndModerateSettings() {
        val d = NarrationDirector.direct(listOf("¿Sabías esto?", "Dato uno.", "Dato dos.", "Y entonces... todo cambió.", "Así termina."), NarrationDirector.Style.TERROR)
        assertEquals(listOf("gancho", "desarrollo", "desarrollo", "giro", "cierre"), d.map { it.role })
        d.forEach {
            assertTrue("ritmo moderado ${it.rate}", it.rate in 0.85f..1.1f)
            assertTrue("tono moderado ${it.pitch}", it.pitch in 0.9f..1.1f)
            assertTrue(it.exaggeration in 0.25f..1f)
            // El estilo para Gemini es CORTO (la guía oficial advierte contra bloques largos)
            assertTrue("estilo corto: ${it.shortStyle}", it.shortStyle.length < 120)
        }
        assertTrue("terror: pausa dramática en el giro", d[3].pauseAfter > d[1].pauseAfter)
        assertTrue(d[0].shortStyle.contains("hooking"))
    }

    @Test fun geminiTextNeverContainsInstructions() {
        val t = NarrationDirector.geminiText("La puerta se abrió sola... y *nadie* estaba ahí.", NarrationDirector.Style.TERROR)
        assertEquals("La puerta se abrió sola... <short pause> y NADIE estaba ahí.", t)
        val c = NarrationDirector.geminiText("Tu cerebro usa *20 %* de tu energía.", NarrationDirector.Style.CURIOSIDAD)
        assertEquals("Tu cerebro usa 20 % de tu energía.", c)
        val d = NarrationDirector.direct(listOf(c), NarrationDirector.Style.CURIOSIDAD)[0]
        assertFalse("el texto no lleva el estilo", c.contains(d.shortStyle))
    }

    // ---------------------------------------------------------------- tratamiento

    @Test fun postNormalizesLimitsAndTrimsLongSilence() {
        val rate = 24_000
        val raw = cat(silence(0.5f), tone(1f, 0.05f), silence(2.0f), tone(1f, 0.05f), silence(0.3f))
        val sp = SpokenScene(Pcm(rate, raw), listOf(0.5f, 3.5f))
        val r = VoicePost.process(sp)
        val out = r.scene.pcm
        assertTrue("silencio excesivo recortado (${r.removedSilence} s)", r.removedSilence in 1.2f..1.4f)
        assertTrue("duración ${out.seconds}", out.seconds < 3.2f)
        val db = VoicePost.speechDb(out)
        assertTrue("nivel normalizado $db", abs(db - VoicePost.DEFAULT_TARGET_DB) < 1.5f)
        assertTrue(out.data.maxOf { abs(it) } <= VoicePost.CEILING + 1e-4f)
        // Los tiempos por palabra se desplazan con los recortes
        val w = r.scene.wordStarts!!
        assertTrue("primera palabra ${w[0]}", w[0] in 0f..0.1f)
        assertTrue("segunda palabra ${w[1]}", w[1] in 1.6f..1.9f)
        // fundidos: sin clic al principio ni al final
        assertTrue(abs(out.data.first()) < 1e-3f && abs(out.data.last()) < 1e-3f)
    }

    @Test fun limiterPreventsClipping() {
        val loud = tone(0.5f, 1.6f)
        VoicePost.limit(loud, 0.89f, 24_000)
        assertTrue(loud.maxOf { abs(it) } <= 0.89f + 1e-4f)
    }

    @Test fun pauseAfterExtendsSceneNotSpeech() {
        val sp = SpokenScene(Pcm(24_000, tone(2f, 0.2f)), null, pauseAfter = 0.4f)
        val t = NarrativeAudio.timings(listOf("Una frase de prueba."), listOf(null), 30, listOf(sp))[0]
        assertEquals(NarrativeAudio.LEAD + 2f + NarrativeAudio.TAIL + 0.4f, t.duration, 0.01f)
        assertTrue("las palabras quedan dentro de la voz real", t.words.last().end <= NarrativeAudio.LEAD + 2f + 0.01f)
    }

    // ---------------------------------------------------------------- narración importada

    @Test fun splitterSnapsToRealPauses() {
        val rate = 24_000
        // 3 frases de duración distinta separadas por pausas de 0,5 s
        val audio = cat(tone(2f, 0.2f), silence(0.5f), tone(1f, 0.2f), silence(0.5f), tone(3f, 0.2f))
        val texts = listOf("Esta es una frase bastante larga para empezar.", "Frase corta.", "Y esta última es la más larga de todas, con muchas palabras.")
        val s = NarrationSplitter.split(Pcm(rate, audio), texts)
        assertEquals(3, s.scenes.size)
        assertEquals(2, s.snapped)
        assertEquals(2.25f, s.scenes[0].seconds, 0.15f)
        assertEquals(1.5f, s.scenes[1].seconds, 0.15f)
        assertEquals(3.25f, s.scenes[2].seconds, 0.15f)
    }

    /** Narración completa de una sola solicitud: pausas de coma dentro de las frases y ritmo irregular. */
    @Test fun splitterPrefersSentencePausesOverCommas() {
        val rate = 24_000
        // frase 1 (rápida, con coma) · frase 2 (lenta) · frase 3 (con dos comas) · frase 4 corta
        val audio = cat(tone(1.1f, 0.2f), silence(0.16f), tone(0.9f, 0.2f), silence(0.42f),
            tone(2.6f, 0.2f), silence(0.38f),
            tone(0.8f, 0.2f), silence(0.14f), tone(0.7f, 0.2f), silence(0.15f), tone(0.9f, 0.2f), silence(0.5f),
            tone(0.9f, 0.2f))
        val texts = listOf("Al principio, todo parece normal.", "Pero tu cuerpo empieza a fallar.", "El cansancio, la niebla, el silencio.", "Y entonces despiertas.")
        val s = NarrationSplitter.split(Pcm(rate, audio), texts, listOf(1.15f, 0.8f, 1f, 1f))
        assertEquals(3, s.snapped)
        val truth = listOf(1.1f + 0.16f + 0.9f + 0.21f, 1.1f + 0.16f + 0.9f + 0.42f + 2.6f + 0.19f, 1.1f + 0.16f + 0.9f + 0.42f + 2.6f + 0.38f + 0.8f + 0.14f + 0.7f + 0.15f + 0.9f + 0.25f)
        s.cutsSeconds.zip(truth).forEach { (c, t) -> assertEquals(t, c, 0.06f) }
    }

    @Test fun splitterKeepsBlankScenesEmpty() {
        val s = NarrationSplitter.split(Pcm(24_000, cat(tone(1f, 0.2f), silence(0.4f), tone(1f, 0.2f))), listOf("Uno dos tres.", "", "Cuatro cinco seis."))
        assertEquals(0, s.scenes[1].data.size)
        assertTrue(s.scenes[0].seconds > 0.8f && s.scenes[2].seconds > 0.8f)
    }

    // ---------------------------------------------------------------- Gemini (formato oficial)

    @Test fun geminiRequestSeparatesTextAndStyle() {
        val body = GeminiApi.requestBody("gemini-3.8-flash-tts", "Hola mundo.", "warm and enthusiastic", "Kore")
        val j = kotlinx.serialization.json.Json.parseToJsonElement(body).toString()
        assertTrue(j.contains("\"model\":\"gemini-3.8-flash-tts\""))
        assertTrue(j.contains("\"text\":\"Hola mundo.\""))
        assertTrue(j.contains("\"type\":\"speech_metadata\",\"style\":\"warm and enthusiastic\""))
        assertTrue(j.contains("\"response_format\":{\"type\":\"audio\"}"))
        assertTrue(j.contains("\"speech_config\":[{\"voice\":\"Kore\"}]"))
        assertFalse("sin estilo no hay anotación", GeminiApi.requestBody("m", "t", null, "v").contains("annotations"))
    }

    @Test fun geminiAudioExtractionAndErrors() {
        val wav = ByteArrayOutputStream().also { bos ->
            val f = File.createTempFile("gem", ".wav"); Pcm.writeWav(Pcm(24_000, tone(0.5f, 0.3f)), f); bos.write(f.readBytes()); f.delete()
        }.toByteArray()
        val b64 = Base64.getEncoder().encodeToString(wav)
        val resp = """{"id":"x","steps":[{"type":"user_input"},{"type":"model_output","content":[{"type":"audio","mime_type":"audio/wav","data":"$b64"}]}]}"""
        val bytes = GeminiApi.audioBytes(resp)
        assertNotNull(bytes)
        assertEquals(0.5f, Pcm.readWav(bytes!!).seconds, 0.01f)
        assertNull(GeminiApi.audioBytes("""{"steps":[]}"""))

        val q = GeminiApi.error(429, """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded"}}""")
        assertEquals(VoiceException.Kind.QUOTA, q.kind)
        // Sin QuotaFailure ni RetryInfo: límite desconocido, sin hora inventada.
        assertTrue(q.message!!, q.message!!.contains("sin indicar qué cuota"))
        assertFalse(q.message!!.contains("minuto") && q.message!!.contains("esperar"))
        assertNull(q.quota!!.recovery(0).atMs)
        assertEquals(VoiceException.Kind.AUTH, GeminiApi.error(400, """{"error":{"status":"INVALID_ARGUMENT","message":"API key not valid"}}""").kind)
        assertEquals(VoiceException.Kind.NETWORK, GeminiApi.error(503, "").kind)
        // Una clave que apareciera en un mensaje de error se oculta
        val leak = GeminiApi.error(400, """{"error":{"message":"bad key AIzaSyA1234567890abcdefghij"}}""")
        assertFalse(leak.message!!.contains("AIzaSy"))
    }

    @Test fun geminiVoiceLibraryParsing() {
        val v = GeminiApi.parseVoices("""{"voices":[{"id":"es-mx-voz1","display_name":"Lucía","language_code":"es-MX","accent":"Mexican","gender":"female","description":"Cálida"}],"next_page_token":""}""")
        assertEquals(1, v.size)
        assertEquals("es-mx-voz1", v[0].id)
        assertTrue(v[0].label.contains("es-MX"))
        assertEquals(30, GeminiApi.PREBUILT.size)
    }

    // ---------------------------------------------------------------- caché

    @Test fun cacheReusesNarrations() {
        val dir = kotlin.io.path.createTempDirectory("voz").toFile()
        try {
            val c = VoiceCache(dir)
            val k = c.key("gemini", "gemini-3.8-flash-tts", "Kore", "Hola.", "warm")
            assertEquals(k, c.key("gemini", "gemini-3.8-flash-tts", "Kore", "Hola.", "warm"))
            assertFalse(k == c.key("gemini", "gemini-3.8-flash-tts", "Puck", "Hola.", "warm"))
            assertNull(c.get(k))
            c.put(k, SpokenScene(Pcm(24_000, tone(0.3f, 0.2f)), listOf(0f, 0.1f)))
            val got = c.get(k)!!
            assertEquals(0.3f, got.pcm.seconds, 0.01f)
            assertEquals(listOf(0f, 0.1f), got.wordStarts)
            assertEquals(1, c.count())
        } finally { dir.deleteRecursively() }
    }

    @Suppress("unused") private fun le(v: Short) = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array()
}
