package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.QualityLevel
import com.viralstudio.ai.engine.project.TestAssets
import com.viralstudio.ai.engine.project.ProjectValidator
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class CompositionCompilerTest {

    private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

    private fun demo(): Composition {
        val f = listOf(File("../skills/viral-studio-3d/compositions/trafico-mapa.json"), File("skills/viral-studio-3d/compositions/trafico-mapa.json")).first { it.exists() }
        return json.decodeFromString(Composition.serializer(), f.readText())
    }

    private fun mini(vararg events: EventSpec, shots: List<ShotSpec> = listOf(ShotSpec(Anchor(t = 0f), "general", subject = "a"))) = Composition(
        id = "mini", title = "mini",
        lines = listOf("Primera frase de prueba con un coche.", "El coche se detiene de golpe aquí."),
        entities = listOf(EntitySpec("a", "proc:auto", follow = FollowSpec("p", speed = 10f))),
        paths = mapOf("p" to PathSpec(listOf(listOf(0f, 0f, 0f), listOf(0f, 0f, 500f)))),
        events = events.toList(), shots = shots,
    )

    @Test fun demoCompilesToValidProject() {
        val out = CompositionCompiler.compile(demo(), TestAssets.library)
        val res = com.viralstudio.ai.engine.project.ProjectResolver.resolve(out.project, TestAssets.library)
        val errs = res.errors + ProjectValidator.validate(res.project)
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
        assertEquals(9, out.project.scenes.size)
        // La demo lleva tiempos medidos en la narración real (Chatterbox + alineación Whisper).
        assertTrue(!out.report.timingEstimated)
        assertEquals(0, out.report.estimatedAnchors)
        assertEquals("medidos", out.project.meta["tiempos"])
        // Ningún plano dura más de 6 s en la demo.
        assertTrue(out.report.warnings.toString(), out.report.warnings.none { it.contains("más de 6 s") })
        // Evaluable de principio a fin.
        val ev = ProjectEvaluator(out.project, TestAssets.library, TestAssets.models, QualityLevel.of("bajo"))
        var f = 0
        while (f < ev.timeline.durationInFrames) { assertTrue(ev.evaluate(f).primary.draws.isNotEmpty()); f += 30 }
    }

    @Test fun compilationIsDeterministic() {
        val a = ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), CompositionCompiler.compile(demo(), TestAssets.library).project)
        val b = ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), CompositionCompiler.compile(demo(), TestAssets.library).project)
        assertEquals(a, b)
    }

    @Test fun stopEventReallyStopsTheCarAndPositionIsContinuousAcrossShots() {
        val c = mini(
            EventSpec(Anchor(line = 1, phrase = "se detiene"), "a", "detener", duration = 1f),
            shots = listOf(ShotSpec(Anchor(t = 0f), "general", subject = "a"), ShotSpec(Anchor(line = 1), "seguimiento", subject = "a")),
        )
        val p = CompositionCompiler.compile(c, TestAssets.library).project
        val root = ProjectJson.decodeFromJsonElement(com.viralstudio.ai.engine.project.NodeSpec.serializer(), p.components.getValue("entidad.a").nodes.single())
        val pos = root.animations.first { it.property == "position" }.keyframes
        val zs = pos.map { it.t to (it.v as kotlinx.serialization.json.JsonArray)[2].toString().toFloat() }
        assertTrue("al final debe estar parado: $zs", abs(zs.last().second - zs[zs.size - 2].second) < 1e-3f)
        assertTrue("antes de frenar avanza a ~10 m/s: $zs", abs((zs[1].second - zs[0].second) / (zs[1].first - zs[0].first) - 10f) < 0.2f)
        assertTrue("la recta a velocidad constante se simplifica: ${zs.size} keyframes", zs.size < 20)
        // Ambos planos referencian la misma entidad; el segundo con desfase = inicio del plano.
        val n2 = p.scenes[1].nodes.first { it.component == "entidad.a" }
        assertEquals(p.scenes[0].durationSeconds, n2.timeOffset, 1e-4f)
    }

    @Test fun validationRejectsUnknownReferencesAndCycles() {
        val bad = mini(
            EventSpec(Anchor(line = 1, phrase = "no existe esta frase"), "a", "detener"),
            EventSpec(Anchor(t = 1f), "fantasma", "aparecer"),
            EventSpec(Anchor(t = 1f), "a", "teletransportar"),
        ).let { c ->
            c.copy(entities = c.entities + listOf(
                EntitySpec("x", "lib:no.existe"), EntitySpec("y", "proc:nave"),
                EntitySpec("p1", "forma:box", parent = "p2"), EntitySpec("p2", "forma:box", parent = "p1"),
            ), shots = c.shots + ShotSpec(Anchor(t = 2f), "plano_imposible"))
        }
        val errs = CompositionCompiler.validate(bad, TestAssets.library)
        listOf("no existe esta frase", "fantasma", "teletransportar", "no.existe", "nave", "ciclo", "plano_imposible").forEach { k ->
            assertTrue("falta error de '$k' en $errs", errs.any { it.contains(k) })
        }
    }

    @Test fun withoutAudioTimesAreEstimatedAndSaidSo() {
        val out = CompositionCompiler.compile(demo().copy(lineTimes = null, wordTimes = null), TestAssets.library)
        assertTrue(out.report.timingEstimated)
        assertEquals("estimados", out.project.meta["tiempos"])
        assertTrue(out.report.warnings.any { it.contains("ESTIMADOS") })
    }

    @Test fun measuredTimesAreUsedAndNotMarkedEstimated() {
        val c = mini().copy(lineTimes = listOf(listOf(0.4f, 2.9f), listOf(3.3f, 5.6f)))
        val out = CompositionCompiler.compile(c, TestAssets.library)
        assertTrue(!out.report.timingEstimated)
        assertEquals(5.6f + c.tail, out.report.totalSeconds, 1e-4f)
    }

    @Test fun cameraAvoidsBuildingBetweenItAndTheSubject() {
        // Edificio justo en el lado desde el que se pidió mirar (ángulo 0 = desde +Z).
        val c = Composition(
            id = "oc", title = "oc", lines = listOf("Una frase corta para probar."),
            entities = listOf(
                EntitySpec("coche", "proc:auto"),
                EntitySpec("muro", "proc:edificio", at = listOf(0f, 0f, 8f), size = listOf(20f, 30f, 4f)),
            ),
            shots = listOf(ShotSpec(Anchor(t = 0f), "medio", subject = "coche")),
        )
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val cam = out.project.scenes[0].camera.keyframes
        val wall = floatArrayOf(-10f, 0f, 6f, 10f, 30f, 10f)
        cam.forEach { k ->
            assertTrue("la cámara sigue tapada en ${k.position}", !CompositionCompiler.segmentHitsBox(k.position.toFloatArray(), floatArrayOf(0f, 0.8f, 0f), 2.3f, wall))
        }
        assertTrue(out.report.warnings.toString(), out.report.warnings.any { it.contains("cambiaron de ángulo") })
    }

    /** -Dcomposition.export=1 escribe el VideoProject compilado para el arnés de render. */
    @Test fun exportCompiledDemo() {
        if (System.getProperty("composition.export") == null) return
        val out = CompositionCompiler.compile(demo(), TestAssets.library)
        File("build/preview-data").mkdirs()
        File("build/preview-data/${out.project.id}.project.json").writeText(ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), out.project))
        println("REPORT ${out.report}")
    }
}
