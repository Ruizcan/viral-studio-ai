package com.viralstudio.ai.factory

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.viralstudio.ai.export.ExportController
import com.viralstudio.ai.export.ExportService
import com.viralstudio.ai.generator.LlmStats
import com.viralstudio.ai.generator.ScriptGenerator
import com.viralstudio.ai.generator.ScriptPrompts
import com.viralstudio.ai.generator.TextModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FactoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun reset() {
        ExportController.acknowledge(); ExportController.resetCancel(); FactoryController.clear()
    }

    @Test fun requestValidation() {
        val ok = FactoryRequest(kind = "narrativo", ideas = listOf("x"), count = 3)
        assertEquals(emptyList<String>(), ok.validate())
        assertTrue(ok.copy(count = 11).validate().isNotEmpty())
        assertTrue(ok.copy(seconds = 45).validate().isNotEmpty())
        assertTrue(ok.copy(ideas = emptyList()).validate().any { "idea" in it })
        assertEquals(emptyList<String>(), ok.copy(ideas = emptyList(), autoIdeas = true).validate())
    }

    @Test fun batchDistributesIdeasPersistsAndResetsFailures() {
        val b = FactoryBatch.create("t", 1L, FactoryRequest(kind = "narrativo", ideas = listOf("a", " ", "b"), count = 5))
        assertEquals(listOf("a", "b", "a", "b", "a"), b.items.map { it.idea })
        val f = File(context.filesDir, "factory-test.json")
        b.items[0].status = BatchItem.DONE
        b.items[1].status = BatchItem.ERROR; b.items[1].error = "x"
        b.items[2].status = BatchItem.ERROR; b.items[2].projectPath = f.absolutePath // guion conservado
        b.save(f)
        val back = FactoryBatch.load(f)!!
        assertEquals(1, back.done); assertEquals(2, back.failed)
        back.resetFailed()
        assertEquals(BatchItem.PENDING, back.items[1].status)
        assertEquals(BatchItem.SCRIPTED, back.items[2].status) // no se repite la IA
        assertNull(back.items[1].error)
        assertEquals(BatchItem.DONE, back.items[0].status)
    }

    @Test fun etaUsesMeasuredData() {
        assertNull(FactoryController.eta(emptyList(), 3, 0, 0f, 0, null)) // sin datos: no se inventa
        assertEquals(10_000L, FactoryController.eta(emptyList(), 1, 300, 30f, 0, null))
        assertEquals(5_000L + 60_000L, FactoryController.eta(listOf(60_000L), 2, 150, 30f, 0, null))
    }

    private class FixedModel(val answer: String) : TextModel {
        override val label = "prueba"
        override val lastStats = LlmStats(1.0, decodeTokens = 10, decodeTokensPerSecond = 10.0)
        override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int) = answer
    }

    @Test fun ideasAreParsedFromModelOutputWithoutDuplicates() {
        val m = FixedModel("Aquí tienes:\nIDEA: ¿Y si los gatos hablaran?\n2. IDEA: El ascensor que no baja\n- IDEA: ¿Y si los gatos hablaran?\n")
        assertEquals(listOf("¿Y si los gatos hablaran?", "El ascensor que no baja"), ScriptGenerator.ideas(m, "auto", 3, 1))
        assertTrue(Regex(ScriptPrompts.ideasRegex(3)).matches("IDEA: una idea larga\nIDEA: otra idea\n"))
        assertTrue(ScriptPrompts.narrative("x", "terror", 30, avoid = listOf("Título previo"), angle = ScriptPrompts.ANGLES[0]).user.contains("Título previo"))
        assertTrue(m.lastStats.summary().contains("10.0 tok/s"))
    }

    /** Sin modelo instalado: el lote no simula nada; marca cada video con el error real y termina. */
    @Test fun batchWithoutModelFailsHonestlyAndFinishes() {
        val f = File(context.filesDir, "factory/batch.json").apply { parentFile!!.mkdirs() }
        FactoryBatch.create("sinmodelo", 1L, FactoryRequest(kind = "narrativo", ideas = listOf("Una idea"), count = 2)).save(f)
        val c = Robolectric.buildService(ExportService::class.java,
            Intent(context, ExportService::class.java).putExtra(ExportService.EXTRA_FACTORY_FILE, f.absolutePath)).create()
        c.startCommand(0, 1)
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end && FactoryController.state.value?.running != false) Thread.sleep(20)
        val p = FactoryController.state.value
        assertNotNull(p); assertFalse(p!!.running)
        assertEquals(2, p.failed); assertEquals(0, p.completed)
        val b = FactoryBatch.load(f)!!
        assertTrue(b.finished)
        assertTrue(b.items.all { it.status == BatchItem.ERROR && it.error!!.contains("No hay modelo") })
        val report = Diagnostics.report(context, b)
        assertTrue(report.contains("No hay modelo") && report.contains("Dispositivo:") && report.contains("Memoria:"))
    }
}
