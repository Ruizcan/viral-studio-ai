package com.viralstudio.ai.engine.project

import com.viralstudio.ai.generator.AgentPrompt
import com.viralstudio.ai.generator.GenerationRequest
import com.viralstudio.ai.generator.Generators
import com.viralstudio.ai.generator.LibraryPreview
import com.viralstudio.ai.generator.LocalLlmGenerator
import com.viralstudio.ai.generator.TemplateGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeneratorAndLoaderTest {
    private val lib = TestAssets.library
    private val models = TestAssets.models

    @Test fun templateDraftIsValidPlayableAndHonest() {
        val req = GenerationRequest("¿Qué le pasa a tu corazón y a tu cerebro si no duermes?", "documental", 30)
        val res = TemplateGenerator.generate(req, lib)
        val ids = TemplateGenerator.match(req.idea, lib).map { it.id }
        assertTrue("Debe encontrar corazón y cerebro: $ids", "anatomia.corazon" in ids && "anatomia.cerebro" in ids)
        val loaded = ProjectLoader.validate(res.project, lib, models)
        assertTrue(loaded.errors.joinToString("\n"), loaded.ok)
        // Se declara como plantilla, no como IA, y los textos de relleno están marcados.
        assertFalse(TemplateGenerator.usesLanguageModel)
        assertTrue(res.notes.first().contains("NO es inteligencia artificial"))
        assertTrue(res.project.scenes.flatMap { it.texts }.any { it.text.startsWith("✏️") })
        // Se puede reproducir y respeta la duración pedida en cada formato.
        for (secs in listOf(15, 30, 60, 90)) {
            val p = TemplateGenerator.generate(req.copy(durationSeconds = secs), lib).project
            val ev = ProjectEvaluator(p, lib, models)
            assertEquals(secs * 30, ev.timeline.durationInFrames)
            for (f in 0 until ev.timeline.durationInFrames step 37) assertTrue(ev.evaluate(f).primary.draws.isNotEmpty())
        }
    }

    @Test fun templateWithoutMatchesFallsBackAndSaysSo() {
        val res = TemplateGenerator.generate(GenerationRequest("xyzzy qwerty"), lib)
        assertTrue(res.notes.any { it.contains("Ninguna palabra coincide") })
        assertTrue(ProjectLoader.validate(res.project, lib, models).ok)
    }

    @Test fun localLlmIsDeclaredUnavailable() {
        assertFalse(LocalLlmGenerator.available)
        assertTrue(LocalLlmGenerator.unavailableReason!!.isNotBlank())
        assertTrue(Generators.all.filter { it.available }.none { it.usesLanguageModel })
    }

    @Test fun agentPromptListsEveryLibraryItem() {
        val text = AgentPrompt.build(GenerationRequest("Viaje al centro de la Tierra", "cinematico", 60), lib)
        lib.items.forEach { assertTrue("Falta ${it.id}", text.contains(it.id)) }
        assertTrue(text.contains("\"targetDurationSeconds\": 60"))
    }

    @Test fun libraryAndModelPreviewsAreValid() {
        for (item in lib.items) {
            val r = ProjectLoader.validate(LibraryPreview.item(item), lib, models)
            assertTrue("${item.id}: ${r.errors}", r.ok)
        }
        val m = models.model("library/models/robot.glb")!!
        val p = LibraryPreview.model("library:robot", m.boundsRadius, m.clipNames.first())
        val ev = ProjectEvaluator(p, lib, models)
        assertTrue(ev.evaluate(30).primary.draws.any { it.skinned })
    }

    @Test fun loaderReportsSyntaxAndSchemaErrorsWithPaths() {
        val bad = ProjectLoader.load("{ \"id\": ", lib, models)
        assertFalse(bad.ok); assertTrue(bad.errors.first().message.startsWith("JSON no válido"))
        val unknown = ProjectLoader.load("""{"id":"x","title":"t","scenes":[],"campoRaro":1}""", lib, models)
        assertFalse(unknown.ok)
        val wrongRef = ProjectLoader.load(
            """{"id":"x","title":"t","scenes":[{"id":"a","durationSeconds":3,"nodes":[{"component":"planetas.plutonx"}]}]}""", lib, models,
        )
        assertFalse(wrongRef.ok)
        assertTrue(wrongRef.errors.joinToString { it.path }, wrongRef.errors.any { it.path.contains("scenes[0].nodes[0]") })
        TestAssets.projectFiles().forEach { f -> assertTrue(f.name, ProjectLoader.load(f.readText(), lib, models).ok) }
    }

    @Test fun shaderPreprocessorMatchesValidationScript() {
        val dir = File(TestAssets.root, "shaders/v2")
        val read = { n: String -> File(dir, n).readText() }
        val skinned = ShaderSource.preprocess("std.vert", read, listOf("SKINNED")).lines()
        assertTrue(skinned[0].startsWith("#version 300 es"))
        assertEquals("#define SKINNED", skinned[1])
        dir.listFiles { f -> f.extension == "frag" || f.extension == "vert" }!!.forEach { f ->
            val out = ShaderSource.preprocess(f.name, read)
            assertFalse("${f.name} conserva #include", out.lines().any { it.trimStart().startsWith("#include") })
        }
        // El include se sustituye literalmente por el archivo común.
        assertTrue(ShaderSource.preprocess("std.frag", read).contains(read("common.glsl")))
    }

    @Test fun skillExamplesMatchAppDemos() {
        val skillDir = listOf(File("../skills"), File("skills")).first { it.isDirectory }.resolve("viral-studio-3d/examples/projects")
        val demos = TestAssets.projectFiles()
        assertEquals(demos.map { it.name }, skillDir.listFiles()!!.map { it.name }.sorted())
        demos.forEach { assertEquals("Copia desactualizada: ${it.name}", it.readText(), File(skillDir, it.name).readText()) }
    }
}
