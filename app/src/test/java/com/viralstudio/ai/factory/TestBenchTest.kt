package com.viralstudio.ai.factory

import androidx.test.core.app.ApplicationProvider
import com.viralstudio.ai.audio.AudioStats
import com.viralstudio.ai.audio.Pcm
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El asistente de pruebas usa el código real de producción. Aquí se ejecutan las pruebas que no
 * necesitan GPU, codificador ni modelos (en el teléfono se ejecutan todas).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TestBenchTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun compositionsCompileAndMixIsMeasured() = runBlocking {
        val b = TestBench(context).apply { clear() }
        val c = b.run("composicion") {}
        assertEquals(c.summary + c.details, "OK", c.status)
        assertTrue(c.details.any { it.startsWith("trafico-v2.json") })
        val m = b.run("mezcla") {}
        assertTrue(m.summary + m.details, m.status in setOf("OK", "AVISO"))
        assertTrue(m.details.first().contains("dBFS"))
        assertTrue(m.artifact!!.endsWith(".wav"))
        // Resultados guardados y en el informe, sin nada de las pruebas no ejecutadas inventado.
        assertEquals(setOf("composicion", "mezcla"), b.results().map { it.id }.toSet())
        val r = b.report()
        assertTrue(r.contains("[Motor de composición] OK"))
        assertTrue(r.contains("[Exportación MP4 completa] SIN EJECUTAR"))
    }

    /** Sin modelo, sin paquete de voz y sin clave: OMITIDA con el motivo, nunca descarga ni simula. */
    @Test fun missingModelsAreSkippedNotDownloaded() = runBlocking {
        val b = TestBench(context).apply { clear() }
        for (id in listOf("qwen", "chatterbox", "gemini_guion", "gemini_tts")) {
            val r = b.run(id) {}
            assertEquals("$id: ${r.summary} ${r.error}", "OMITIDA", r.status)
            assertTrue(r.summary.isNotBlank())
        }
    }

    @Test fun audioStatsMeasureSilenceAndPeaks() {
        val rate = 1000
        // 1 s de tono a media escala, 0,5 s de silencio al final.
        val d = FloatArray(1500) { i -> if (i < 1000) (0.5 * kotlin.math.sin(i * 0.3)).toFloat() else 0f }
        val s = AudioStats.of(Pcm(rate, d))
        assertEquals(1.5f, s.seconds, 1e-3f)
        assertEquals(0.5f, s.trailingSilence, 0.06f)
        assertEquals(0f, s.leadingSilence, 0.06f)
        assertEquals(-6f, s.peakDb, 0.2f)
        assertEquals(0, s.clipped)
        assertEquals(-120f, AudioStats.of(Pcm(rate, FloatArray(100))).peakDb, 0.1f)
    }
}
