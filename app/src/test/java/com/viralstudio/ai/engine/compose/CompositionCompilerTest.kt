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

    private fun demoFile(name: String) = listOf(File("../skills/viral-studio-3d/compositions/$name.json"), File("skills/viral-studio-3d/compositions/$name.json")).first { it.exists() }

    private fun demo(name: String = "trafico-mapa"): Composition {
        val f = demoFile(name)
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

    @Test fun timesAreCoherent() {
        val c = demo()
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val lt = c.lineTimes!!
        // Duración total = fin de la última frase + cierre declarado; los planos la cubren sin huecos.
        assertEquals(lt.last()[1] + c.tail, out.report.totalSeconds, 1e-3f)
        assertEquals(0f, out.report.shots.first().start, 1e-4f)
        out.report.shots.zipWithNext { a, b -> assertEquals(a.end, b.start, 1e-4f) }
        assertEquals(out.report.totalSeconds, out.report.shots.last().end, 1e-3f)
        // La línea de tiempo real (con las transiciones superpuestas) dura lo mismo que la narración.
        assertEquals(out.report.totalSeconds, com.viralstudio.ai.engine.project.ProjectTimeline(out.project).naturalDuration, 1e-3f)
        // Cada palabra medida cae dentro de su frase.
        c.wordTimes!!.forEachIndexed { i, w -> w.forEach { t -> assertTrue("palabra fuera de la frase $i", t >= lt[i][0] - 0.05f && t <= lt[i][1]) } }
        assertTrue("cierre demasiado largo: ${c.tail}", c.tail <= 2.5f)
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

    private fun compositionNames(): List<String> {
        val dir = listOf(File("../skills/viral-studio-3d/compositions"), File("skills/viral-studio-3d/compositions")).first { it.exists() }
        return dir.listFiles()!!.filter { it.extension == "json" }.map { it.nameWithoutExtension }.sorted()
    }

    /** -Dcomposition.export=1 escribe el VideoProject compilado de cada composición para el arnés. */
    @Test fun exportCompiledDemo() {
        if (System.getProperty("composition.export") == null) return
        File("build/preview-data").mkdirs()
        compositionNames().forEach { n ->
            val out = CompositionCompiler.compile(demo(n), TestAssets.library)
            File("build/preview-data/${out.project.id}.project.json").writeText(ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), out.project))
            println("REPORT ${out.project.id} ${out.report}")
        }
    }

    // ------------------------------------------------------------------ etapa B

    @Test fun bundledCompositionsMatchTheSkillSourcesAndHaveNarration() {
        val assets = listOf(File("src/main/assets/compositions"), File("app/src/main/assets/compositions")).first { it.exists() }
        val jsons = assets.listFiles()!!.filter { it.extension == "json" }
        assertTrue(jsons.isNotEmpty())
        jsons.forEach { f ->
            assertEquals("${f.name} desincronizado con skills/", demoFile(f.nameWithoutExtension).readText(), f.readText())
            val c = demo(f.nameWithoutExtension)
            val wav = File(assets, c.narration ?: "${c.id}.wav")
            assertTrue("${f.name}: falta la narración ${wav.name}", wav.exists())
            // Duración del WAV (cabecera PCM 16 bits) = fin de la última frase + cierre.
            val b = wav.readBytes()
            fun le(i: Int, n: Int) = (0 until n).fold(0L) { acc, k -> acc or ((b[i + k].toLong() and 0xff) shl (8 * k)) }
            val rate = le(24, 4); val ch = le(22, 2); var p = 12; var dataLen = 0L
            while (p + 8 <= b.size) { val id = String(b, p, 4); val len = le(p + 4, 4); if (id == "data") { dataLen = len; break }; p += 8 + len.toInt() }
            val secs = dataLen / (2f * ch * rate)
            assertEquals("${f.name}: narración vs video", c.lineTimes!!.last()[1] + c.tail, secs, 0.05f)
        }
    }

    @Test fun everyCompositionCompilesValidatesAndHasCoherentTimes() {
        compositionNames().forEach { n ->
            val c = demo(n)
            val out = CompositionCompiler.compile(c, TestAssets.library)
            val res = com.viralstudio.ai.engine.project.ProjectResolver.resolve(out.project, TestAssets.library)
            val errs = res.errors + ProjectValidator.validate(res.project)
            assertTrue("$n: " + errs.joinToString("\n"), errs.isEmpty())
            assertTrue("$n: cierre ${c.tail}", c.tail <= 2.5f)
            // Con transiciones superpuestas, cada plano sigue empezando con su frase y el video
            // dura lo mismo que la narración (antes un fundido lo acortaba 0,4 s).
            val tl = com.viralstudio.ai.engine.project.ProjectTimeline(out.project)
            assertEquals(n, out.report.totalSeconds, tl.naturalDuration, 1e-3f)
            out.report.shots.forEachIndexed { i, s -> assertEquals("$n plano $i", s.start, tl.sceneStarts[i], 1e-3f) }
        }
    }

    /** Fotograma (30 fps) en el que cae el instante absoluto [t] y escena que lo contiene. */
    private fun ops(ev: ProjectEvaluator, t: Float) = ev.evaluate((t * 30f).toInt()).primary.overlay

    @Test fun speedCounterFallsExactlyWhenTheCarBrakes() {
        val c = demo("trafico-mapa-b")
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val cue = out.project.scenes.flatMap { it.graphics }.first { it.type == "velocimetro" }
        // Antes de "pasan" el coche va a 8,3 m/s ≈ 30 km/h; tras la frenada, a 1,4 m/s ≈ 5 km/h.
        val values = cue.items.map { it.value }
        assertEquals(30f, values.first(), 1.01f)
        assertTrue("debe acabar cerca de 5 km/h: $values", values.last() in 4f..6f)
        // El descenso empieza cuando la voz dice "pasan" (+ el escalonado de c6), no antes.
        val lt = c.lineTimes!!; val words = c.wordTimes!![2]
        val pasan = words[c.lines[2].split(" ").indexOfFirst { it.startsWith("pasan") }]
        val scene = out.project.scenes.first { it.graphics.any { g -> g === cue } }
        val sceneStart = out.report.shots[out.project.scenes.indexOf(scene)].start
        val cueStart = sceneStart + cue.from - cue.t0
        cue.items.forEach { k ->
            val abs = cueStart + k.at
            if (abs < pasan + 0.44f - 0.05f) assertEquals("a $abs s aún no frena", 30f, k.value, 1.01f)
        }
        assertTrue(lt[2][0] < pasan)
    }

    @Test fun wordSubtitlesUseMeasuredTimesShortGroupsAndSafeZone() {
        val c = demo("trafico-mapa-b")
        val out = CompositionCompiler.compile(c, TestAssets.library)
        assertEquals("medida", out.report.captionSync)
        val (words, est) = CompositionCompiler.captionWords(c)
        assertTrue(!est)
        assertEquals(c.lines.sumOf { it.split(" ").size }, words.size)
        words.groupBy { it.g }.values.forEach { g ->
            assertTrue("grupo largo: ${g.map { it.w }}", g.size <= 4)
            assertTrue("grupo largo: ${g.map { it.w }}", g.size == 1 || g.sumOf { it.w.length + 1 } <= 23)
            g.zipWithNext { a, b -> assertTrue(a.t <= b.t) }
        }
        // Las palabras clave y las cifras se marcan.
        assertTrue(words.first { it.w.startsWith("atasco") }.key)
        // En pantalla: subtítulo dentro de la zona segura y palabra activa con el color de acento.
        val ev = ProjectEvaluator(out.project, TestAssets.library, TestAssets.models, QualityLevel.of("bajo"))
        val w = words.first { it.w == "anónima," }
        val frame = ops(ev, (w.t + w.e) / 2f)
        val sub = frame.last { it.op == 3 && it.runs?.any { r -> r.t == "anónima," } == true }
        assertTrue(sub.y in 0.08f * 1920f..0.86f * 1920f)
        val accent = com.viralstudio.ai.engine.project.MotionGraphics.argb("#ffd23f")
        // Palabra clave mientras se oye: resaltador de acento detrás (las demás, texto de acento).
        val run = sub.runs!!.first { it.t == "anónima," }
        assertTrue(run.c == accent || run.bg == accent)
    }

    @Test fun withoutWordTimesSubtitleSyncIsReportedAsEstimated() {
        val c = demo("trafico-mapa-b").copy(wordTimes = null)
        val out = CompositionCompiler.compile(c, TestAssets.library)
        assertEquals("estimada", out.report.captionSync)
        assertTrue(out.report.warnings.any { it.contains("ESTIMADA") })
        assertEquals("palabras (sincronía estimada)", out.project.meta["subtitulos"])
    }

    @Test fun graphicsCrossingShotsKeepTheirLocalTime() {
        val out = CompositionCompiler.compile(demo("trafico-mapa-b"), TestAssets.library)
        val parts = out.project.scenes.mapIndexedNotNull { i, s -> s.graphics.firstOrNull { it.type == "velocimetro" }?.let { i to it } }
        assertTrue("el velocímetro debe cruzar planos", parts.size >= 2)
        parts.zipWithNext { (i, a), (j, b) ->
            val endA = a.t0 + ((a.to ?: out.project.scenes[i].durationSeconds) - a.from)
            assertEquals(endA, b.t0, 1e-3f)
            assertEquals(a.life!!, b.life!!, 1e-4f)
        }
    }

    @Test fun groupsExpandIntoSequentialAndSimultaneousEvents() {
        val base = mini()
        val seq = base.copy(groups = listOf(EventGroup(Anchor(t = 1f), "secuencia", gap = 0.5f, steps = listOf(
            GroupStep("a", "detener", duration = 1f), GroupStep("a", "acelerar", value = 5f, duration = 2f, delay = 0.2f),
        ))))
        val ex = CompositionCompiler.withGroups(seq).events
        assertEquals(1f, ex[0].at.t!! + ex[0].at.offset, 1e-4f)
        assertEquals(1f + 1f + 0.5f + 0.2f, ex[1].at.t!! + ex[1].at.offset, 1e-4f)
        val sim = base.copy(groups = listOf(EventGroup(Anchor(t = 1f), "simultaneo", steps = listOf(GroupStep("a", "detener", delay = 0.3f), GroupStep("a", "brillar")))))
        val ex2 = CompositionCompiler.withGroups(sim).events
        assertEquals(listOf(1.3f, 1f), ex2.map { it.at.t!! + it.at.offset })
        val bad = base.copy(groups = listOf(EventGroup(Anchor(t = 1f), "a_la_vez", steps = listOf(GroupStep("zzz", "volar")))))
        val errs = CompositionCompiler.validate(bad, TestAssets.library)
        assertTrue(errs.toString(), errs.any { it.contains("groups[0].mode") } && errs.any { it.contains("'zzz'") } && errs.any { it.contains("volar") })
    }

    @Test fun graphicCuesAreValidated() {
        val bad = mini().copy(graphics = listOf(
            GraphicCue(Anchor(t = 0f), graphic = com.viralstudio.ai.engine.project.GraphicSpec(type = "holograma")),
            GraphicCue(Anchor(line = 0, phrase = "no existe"), graphic = com.viralstudio.ai.engine.project.GraphicSpec(type = "etiqueta", text = "x", follow = "fantasma")),
            GraphicCue(Anchor(t = 0f), speedOf = "a", graphic = com.viralstudio.ai.engine.project.GraphicSpec(type = "barras")),
            GraphicCue(Anchor(t = 0f), routes = listOf(RouteCue("nada")), graphic = com.viralstudio.ai.engine.project.GraphicSpec(type = "minimapa")),
        ))
        val errs = CompositionCompiler.validate(bad, TestAssets.library).joinToString("\n")
        listOf("holograma", "no se encuentra la frase", "'fantasma'", "speedOf", "'nada'").forEach { assertTrue("falta '$it' en:\n$errs", errs.contains(it)) }
    }

    // ------------------------------------------------------------------ QC de movimiento

    private fun qc(c: Composition): com.viralstudio.ai.engine.project.MotionQc.Report {
        val out = CompositionCompiler.compile(c, TestAssets.library)
        val ev = ProjectEvaluator(out.project, TestAssets.library, TestAssets.models, QualityLevel.of("bajo"))
        val subjects = out.project.meta["sujetos"]!!.split(',').mapIndexedNotNull { i, s -> s.takeIf { it.isNotBlank() }?.let { i to it } }.toMap()
        return com.viralstudio.ai.engine.project.MotionQc.analyze(ev, 0.25f, c.entities.map { it.id }.toSet(), subjects)
    }

    @Test fun cameraMovementAloneIsNotADynamicScene() {
        // Un coche aparcado y una cámara orbitando: todo es "sólo cámara".
        val c = Composition(
            id = "orbita", title = "órbita", lines = listOf("Una frase cualquiera para que dure unos segundos de video."),
            entities = listOf(EntitySpec("a", "proc:auto")),
            shots = listOf(ShotSpec(Anchor(t = 0f), "orbital", subject = "a")), captions = false, tail = 1f,
        )
        val r = qc(c)
        assertTrue(r.summary(), r.actionShare < 0.05f)
        assertTrue(r.summary(), r.cameraOnlyShare > 0.9f)
        assertTrue(r.issues.toString(), r.issues.any { it.kind == "sin_accion" })
    }

    @Test fun stopEventIsSeenAsObjectMotionAndThenStillness() {
        val c = mini(EventSpec(Anchor(t = 1.5f), "a", "detener", duration = 0.3f), shots = listOf(ShotSpec(Anchor(t = 0f), "general", subject = "a", distance = 40f)))
            .copy(captions = false)
        val r = qc(c)
        assertTrue(r.samples.filter { it.t < 1.4f }.all { it.movingObjects > 0 })
        assertTrue(r.samples.filter { it.t > 2.2f }.all { it.movingObjects == 0 })
    }

    @Test fun stageBDemosHaveRealActionMostOfTheTime() {
        compositionNames().filter { it != "trafico-mapa" }.forEach { n ->
            val r = qc(demo(n))
            println("QC $n: ${r.summary()} ${r.issues.take(6)}")
            assertTrue("$n: ${r.summary()}", r.actionShare >= 0.6f)
            assertTrue("$n: ${r.summary()}", r.longestStaticSeconds <= 2.5f)
            assertTrue("$n: ${r.issues}", r.issues.none { it.kind == "texto_recortado" || it.kind == "sujeto_fuera" })
        }
    }

    /** Auditoría de coste: draw calls, instancias, mallas y materiales distintos y tiempo de evaluación (CPU de la JVM). */
    @Test fun renderCostAudit() {
        compositionNames().forEach { n ->
            val out = CompositionCompiler.compile(demo(n), TestAssets.library)
            val ev = ProjectEvaluator(out.project, TestAssets.library, TestAssets.models, QualityLevel.of("medio"))
            var maxDraws = 0; var maxInst = 0; val meshes = HashSet<String>(); val mats = HashSet<String>()
            var f = 0; var evalNs = 0L; var count = 0
            while (f < ev.timeline.durationInFrames) {
                val t0 = System.nanoTime(); val fr = ev.evaluate(f).primary; evalNs += System.nanoTime() - t0; count++
                maxDraws = maxOf(maxDraws, fr.draws.size)
                maxInst = maxOf(maxInst, fr.draws.sumOf { (it.instances?.size ?: 16) / 16 })
                fr.draws.forEach { d -> meshes += d.mesh; mats += d.material.color.contentToString() + d.material.emissive.contentToString() + d.material.roughness }
                f += 15
            }
            println("COSTE $n: draw calls máx %d · objetos dibujados máx %d · mallas distintas %d · materiales distintos %d · evaluación %.2f ms/fotograma".format(
                maxDraws, maxInst, meshes.size, mats.size, evalNs / 1e6 / count))
            assertTrue("$n: demasiados draw calls ($maxDraws)", maxDraws <= 1500)
        }
    }
}
