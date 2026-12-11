package com.viralstudio.ai.engine.project

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectEngineTest {

    private fun evaluator(p: VideoProject) = ProjectEvaluator(p, TestAssets.library, TestAssets.models)

    private fun miniProject(nodes: List<NodeSpec>, texts: List<TextSpec> = emptyList(), duration: Float = 4f) = VideoProject(
        id = "prueba", title = "Prueba",
        scenes = listOf(SceneSpec("s1", durationSeconds = duration, nodes = nodes, texts = texts)),
    )

    @Test fun libraryHasAllCategoriesAndEveryItemRenders() {
        val lib = TestAssets.library
        assertEquals(AssetLibrary.CATEGORY_ORDER, lib.categories.map { it.category })
        assertTrue("Biblioteca con ${lib.size} assets", lib.size >= 50)
        for (item in lib.items) {
            assertTrue(item.license.isNotBlank())
            val p = miniProject(listOf(NodeSpec(id = "x", component = item.id)))
            val ev = evaluator(p)
            val f = ev.evaluate(15)
            assertTrue("${item.id} no dibuja nada", f.primary.draws.isNotEmpty() || f.primary.particles.isNotEmpty())
            // Todas las mallas referenciadas se pueden construir
            f.primary.draws.filter { MeshFactory.isGeometryKey(it.mesh) }.forEach { assertTrue(MeshFactory.build(it.mesh).vertexCount > 0) }
        }
    }

    @Test fun demoProjectsAreValidMultiSceneAnd3D() {
        val files = TestAssets.projectFiles()
        assertTrue("Se necesitan al menos 4 proyectos demo", files.size >= 4)
        for (f in files) {
            val p = ProjectJson.decodeFromString(VideoProject.serializer(), f.readText())
            val ev = evaluator(p)
            assertTrue("${p.id}: debe tener varias escenas", ev.project.scenes.size >= 4)
            val tl = ev.timeline
            var maxDraws = 0
            var sawSkinned = false
            var sawTransition = false
            for (frame in 0 until tl.durationInFrames step 10) {
                val fs = ev.evaluate(frame)
                maxDraws = maxOf(maxDraws, fs.primary.draws.size)
                sawSkinned = sawSkinned || fs.primary.draws.any { it.skinned }
                sawTransition = sawTransition || fs.secondary != null
                assertTrue("${p.id} frame $frame sin contenido 3D", fs.primary.draws.isNotEmpty() || fs.primary.particles.isNotEmpty())
            }
            assertTrue("${p.id}: no es sólo texto sobre fondo", maxDraws >= 2)
            assertTrue("${p.id}: sin transiciones", sawTransition)
            if (p.id == "robot-amanecer" || p.id == "cuerpo-sin-dormir") assertTrue("${p.id}: personajes con esqueleto", sawSkinned)
        }
        assertEquals(60f, TestAssets.project("viaje-sistema-solar").let { ProjectTimeline(it).durationSeconds }, 0.05f)
    }

    @Test fun durationRetimingTo15_30_60_90() {
        val p = TestAssets.project("tierra-deja-de-girar")
        for (target in listOf(15f, 30f, 60f, 90f)) {
            val ev = evaluator(p.copy(targetDurationSeconds = target))
            assertEquals(target, ev.timeline.durationSeconds, 1f / 30)
            assertEquals((target * 30).toInt(), ev.timeline.durationInFrames)
            // El último frame pertenece a la última escena
            assertEquals(p.scenes.size - 1, ev.timeline.at(ev.timeline.durationInFrames - 1).scene)
        }
    }

    @Test fun evaluationIsDeterministic() {
        val p = TestAssets.project("robot-amanecer")
        val a = evaluator(p)
        val b = evaluator(p)
        for (frame in listOf(0, 37, 200, 400, 640)) {
            val fa = ProjectJson.encodeToString(FrameScene.serializer(), a.evaluate(frame))
            val fb = ProjectJson.encodeToString(FrameScene.serializer(), b.evaluate(frame))
            assertEquals(fa, fb)
        }
        // evaluar fuera de orden no cambia el resultado
        val again = ProjectJson.encodeToString(FrameScene.serializer(), a.evaluate(37))
        assertEquals(ProjectJson.encodeToString(FrameScene.serializer(), b.evaluate(37)), again)
    }

    @Test fun timelineOverlapsTransitions() {
        val p = VideoProject(
            id = "t", title = "t",
            scenes = listOf(
                SceneSpec("a", durationSeconds = 2f),
                SceneSpec("b", durationSeconds = 2f, transition = TransitionSpec("crossfade", 0.5f)),
                SceneSpec("c", durationSeconds = 2f, transition = TransitionSpec("none", 0.5f)),
            ),
        )
        val tl = ProjectTimeline(p)
        assertEquals(5.5f, tl.durationSeconds, 1e-4f)
        val mid = tl.at(30 * 1 + 26) // 1,8 s: dentro de la transición a→b
        assertEquals(0, mid.scene); assertEquals(1, mid.incoming)
        assertTrue(mid.progress in 0f..1f)
        assertEquals(2, tl.at((4.0f * 30).toInt()).scene)
        assertEquals(-1, tl.at(10).incoming)
    }

    @Test fun validatorReportsPathsInSpanish() {
        val bad = miniProject(
            listOf(
                NodeSpec(id = "a", geometry = GeometrySpec("esfera")),
                NodeSpec(material = MaterialSpec(color = "rojo"), geometry = GeometrySpec("box")),
                NodeSpec(component = "no.existe"),
                NodeSpec(geometry = GeometrySpec("sphere"), animations = listOf(AnimationSpec("rotation.w", listOf(KeyframeSpec(0f, JsonPrimitive(1)))))),
            ),
            texts = listOf(TextSpec("hola", follow = "nadie"), TextSpec("{n}", countFrom = 1f)),
        )
        val res = ProjectResolver.resolve(bad, TestAssets.library)
        val errors = res.errors + ProjectValidator.validate(res.project)
        val paths = errors.map { it.path }
        assertTrue(paths.toString(), "scenes[0].nodes[0].geometry.type" in paths)
        assertTrue(paths.toString(), "scenes[0].nodes[1].material.color" in paths)
        assertTrue(paths.toString(), "scenes[0].nodes[2].component" in paths)
        assertTrue(paths.toString(), "scenes[0].nodes[3].animations[0].property" in paths)
        assertTrue(paths.toString(), "scenes[0].texts[0].follow" in paths)
        assertTrue(paths.toString(), "scenes[0].texts[1]" in paths)
        assertTrue(errors.first { it.path.endsWith("geometry.type") }.message.contains("no válida"))
        // Y el evaluador se niega a renderizar un proyecto inválido
        assertTrue(runCatching { evaluator(bad) }.isFailure)
    }

    @Test fun strictJsonRejectsUnknownKeys() {
        val r = runCatching { ProjectJson.decodeFromString(VideoProject.serializer(), """{"id":"x","title":"y","scenes":[],"colour":"#fff"}""") }
        assertTrue(r.isFailure)
    }

    @Test fun componentParamsAreSubstituted() {
        val p = miniProject(listOf(NodeSpec(id = "t", component = "planetas.tierra", params = mapOf("radius" to JsonPrimitive(2.5f)))))
        val ev = evaluator(p)
        val d = ev.evaluate(0).primary.draws.first()
        assertTrue(d.mesh.contains("\"radius\":2.5"))
        assertEquals(1, ev.evaluate(0).primary.atmospheres.size)
    }

    @Test fun textAnimationsAndCounters() {
        assertEquals("1.670", ProjectEvaluator.formatNumber(1670f, 0))
        assertEquals("0,10", ProjectEvaluator.formatNumber(0.1f, 2))
        assertEquals("280.000", ProjectEvaluator.formatNumber(280000f, 0))
        val p = miniProject(
            listOf(NodeSpec(id = "bola", geometry = GeometrySpec("sphere"))),
            texts = listOf(
                TextSpec("{n} km/h", style = "number", countFrom = 0f, countTo = 100f, from = 0f),
                TextSpec("Hola mundo", enter = "typewriter", from = 0f, animDuration = 1f),
                TextSpec("Etiqueta", style = "label", follow = "bola", from = 0f),
            ),
        )
        val ev = evaluator(p)
        val early = ev.evaluate(3).primary.texts
        val late = ev.evaluate(100).primary.texts
        assertTrue(early[0].look.text != late[0].look.text)
        assertEquals("100 km/h", late[0].look.text)
        assertTrue(early[1].look.text.length < "HOLA MUNDO".length)
        assertEquals("HOLA MUNDO", late[1].look.text)
        assertEquals(0.5f, late[2].x, 0.01f) // la etiqueta sigue al nodo en el centro de la pantalla
    }

    @Test fun nestedSequencesUseLocalTime() {
        val child = NodeSpec(id = "hijo", geometry = GeometrySpec("box"), from = 1f, to = 2f)
        val parent = NodeSpec(id = "padre", from = 1f, children = listOf(child))
        val ev = evaluator(miniProject(listOf(parent)))
        // el hijo aparece en t = 2 s (1 s del padre + 1 s propio) y desaparece a los 3 s
        assertFalse(ev.evaluate(45).primary.draws.any { it.nodeId == "hijo" })
        assertTrue(ev.evaluate(70).primary.draws.any { it.nodeId == "hijo" })
        assertFalse(ev.evaluate(95).primary.draws.any { it.nodeId == "hijo" })
    }

    @Test fun shadowsAndQualityLevels() {
        val p = TestAssets.project("robot-amanecer")
        val low = ProjectEvaluator(p, TestAssets.library, TestAssets.models, QualityLevel.LOW)
        val high = ProjectEvaluator(p, TestAssets.library, TestAssets.models, QualityLevel.HIGH)
        val fl = low.evaluate(30).primary
        val fh = high.evaluate(30).primary
        assertNotNull(fl.shadow)
        assertTrue(fh.shadow!!.texelWorld < fl.shadow!!.texelWorld)
        assertTrue(fh.camera.aperture > 0f)
        assertEquals(0f, fl.camera.aperture) // sin DOF en calidad baja
        assertNull(TestAssets.project("tierra-deja-de-girar").let { evaluator(it).evaluate(10).primary.shadow })
    }
}
