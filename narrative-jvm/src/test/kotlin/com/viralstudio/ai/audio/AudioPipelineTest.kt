package com.viralstudio.ai.audio

import com.viralstudio.ai.narrative.Narration
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeTimeline
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Pruebas de la parte pura del audio. La voz real (TextToSpeech) y el AAC (MediaCodec) sólo
 * pueden comprobarse en un teléfono; aquí se usa un tono sintético como "voz".
 */
class AudioPipelineTest {
    private fun tone(seconds: Float, rate: Int = 22050, hz: Float = 220f, amp: Float = 0.5f) =
        Pcm(rate, FloatArray((seconds * rate).toInt()) { amp * sin(2 * PI * hz * it / rate).toFloat() })

    private fun rms(d: FloatArray, from: Int, to: Int): Double {
        var a = 0.0; for (i in from until to) a += d[i] * d[i]; return Math.sqrt(a / (to - from))
    }

    @Test fun wavRoundTripKeepsRateAndSamples() {
        val p = tone(0.5f)
        val f = File.createTempFile("vsaudio", ".wav")
        Pcm.writeWav(p, f)
        val back = Pcm.readWav(f)
        f.delete()
        assertEquals(p.rate, back.rate)
        assertEquals(p.data.size, back.data.size)
        for (i in p.data.indices step 97) assertEquals(p.data[i], back.data[i], 1.5e-4f)
    }

    @Test fun trimRemovesSilenceAndEnvelopeFollowsSpeech() {
        val rate = 22050
        val d = FloatArray(rate * 2)
        val t = tone(1f, rate).data
        System.arraycopy(t, 0, d, rate / 2, t.size) // 0.5 s silencio, 1 s tono, 0.5 s silencio
        val p = Pcm(rate, d)
        assertEquals(1.08f, p.trim().seconds, 0.02f) // 1 s de voz + 40 ms de margen a cada lado
        val env = p.envelope(30, 0f, 60)
        assertEquals(0f, env[5], 0f)            // silencio → boca cerrada
        assertTrue(env[30] > 0.5f)              // voz → boca abierta
        assertEquals(0f, env[58], 0f)
    }

    @Test fun soundtrackIsDeterministicAndBounded() {
        for (style in Soundtrack.BEDS.filter { it != "ninguno" }) {
            val a = Soundtrack.bed(style, 3f, 42); val b = Soundtrack.bed(style, 3f, 42)
            assertArrayEquals("cama $style determinista", a.data, b.data, 0f)
            assertTrue("cama $style no vacía", rms(a.data, 0, a.data.size) > 0.01)
            assertTrue("cama $style sin saturar", a.data.all { abs(it) <= 1f })
        }
        for (fx in Soundtrack.SFX) assertTrue("efecto $fx", Soundtrack.sfx(fx, 1).data.any { abs(it) > 0.05f })
    }

    @Test fun mixerDucksMusicUnderVoiceAndLimits() {
        val m = Mixer(4f)
        m.setMusic(Pcm(Soundtrack.RATE, FloatArray(Soundtrack.RATE * 4) { 0.4f * sin(2 * PI * 110 * it / Soundtrack.RATE).toFloat() }), 1f)
        m.addVoice(tone(1f, Soundtrack.RATE, 600f, 0.9f), 2f)
        val out = m.mix().data
        val r = Soundtrack.RATE
        assertTrue(out.all { abs(it) <= 1f })
        // Durante la voz la música baja: comparamos sólo música (antes) con el total (durante) restando la voz.
        val voiceOnly = Mixer(4f).also { it.addVoice(tone(1f, r, 600f, 0.9f), 2f) }.mix().data
        val musicBefore = rms(out, r / 2, r * 3 / 2)
        val residual = FloatArray(out.size) { out[it] - voiceOnly[it] }
        val musicDuring = rms(residual, (2.3f * r).toInt(), (2.9f * r).toInt())
        assertTrue("ducking: antes $musicBefore, durante $musicDuring", musicDuring < musicBefore * 0.6)
    }

    private fun demo(name: String) = NarrativeCatalog.parse(File("src/main/assets/narrative/$name.json").readText())

    @Test fun narrationSetsSceneDurationWithExactOrDistributedWords() {
        val p = demo("sin-dormir-nunca")
        val s0 = p.scenes[0]
        val n = Narration.words(s0.narration).size
        val speech = 4f
        val exactStarts = List(n) { it * (speech - 0.3f) / n }
        val spoken = p.scenes.mapIndexed { i, _ -> if (i == 0) SpokenScene(tone(speech), exactStarts) else if (i == 1) SpokenScene(tone(2f), listOf(0f)) else null }
        val t = NarrativeAudio.timings(p, spoken)
        assertEquals(maxOf(s0.duration ?: 0f, NarrativeAudio.LEAD + speech + NarrativeAudio.TAIL), t[0].duration, 0.01f)
        assertTrue(t[0].measured); assertTrue(t[0].wordTimesExact)
        assertEquals(NarrativeAudio.LEAD + exactStarts[3], t[0].words[3].start, 1e-4f)
        assertTrue(t[1].measured); assertFalse("conteo de palabras distinto → reparto aproximado", t[1].wordTimesExact)
        assertEquals(n, t[0].words.size)
        assertTrue(t[1].words.last().end <= NarrativeAudio.LEAD + 2f + 0.01f)
        val tl = NarrativeTimeline(p, t)
        val mix = NarrativeAudio.mix(p, tl, spoken)
        assertEquals(tl.totalSeconds + 0.1f, mix.seconds, 0.05f)
        val again = NarrativeAudio.mix(p, tl, spoken)
        assertArrayEquals(mix.data, again.data, 0f)
    }
}

class CaptionTrackTest {
    @Test fun medicalCaptionsFollowSceneStartsAndRender() {
        val w0 = com.viralstudio.ai.narrative.Narration.distribute("Las plaquetas forman un *coágulo* que frena la sangre.", 0.25f, 3f)
        val w1 = com.viralstudio.ai.narrative.Narration.distribute("Después llega la inflamación.", 0.25f, 2f)
        val track = com.viralstudio.ai.narrative.CaptionTrack(listOf(0f, 4f), listOf(w0, w1), "medico", 0.70f)
        assertTrue(track.visibleAt(1f)); assertEquals(0, track.sceneAt(1f))
        assertEquals(1, track.sceneAt(4.5f)); assertTrue(track.visibleAt(4.5f))
        assertFalse("tras la voz, sin texto", track.visibleAt(7.5f))
        // Muestra visual: subtítulo médico (transparente) para componer sobre un render 3D.
        val img = java.awt.image.BufferedImage(540, 960, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g = com.viralstudio.ai.narrative.AwtGfx(img)
        track.draw(g, 1.6f)
        g.dispose()
        val out = File("build/narrative-preview").also { it.mkdirs() }
        javax.imageio.ImageIO.write(img, "png", File(out, "subtitulo-medico.png"))
        var opaque = 0
        for (y in 560 until 800) for (x in 0 until 540) if ((img.getRGB(x, y) ushr 24) > 200) opaque++
        assertTrue("el subtítulo se dibuja en la zona inferior central", opaque > 2000)
    }
}
