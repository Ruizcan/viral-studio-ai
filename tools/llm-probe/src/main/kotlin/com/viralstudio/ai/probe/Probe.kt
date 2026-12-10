package com.viralstudio.ai.probe

import com.google.ai.edge.litertlm.*
import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.generator.LlmStats
import com.viralstudio.ai.generator.MedicalKnowledge
import com.viralstudio.ai.generator.ScriptGenerator
import com.viralstudio.ai.generator.TextModel
import java.io.File

/** Mismo uso de LiteRT-LM que ai/LocalLlm.kt de la app, en la JVM. */
@OptIn(ExperimentalApi::class)
class JvmLlm(private val engine: Engine) : TextModel {
    override val label = "IA local (Qwen2.5-1.5B q8, sonda JVM)"
    override var lastStats: LlmStats? = null
    override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double): String {
        val conv = engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = temperature, seed = seed), enableResponseFormat = false, maxOutputToken = maxTokens))
        val t0 = System.currentTimeMillis()
        conv.use {
            val text = it.sendMessage(user, emptyMap(), null, null, null, null, null, null).contents.contents.filterIsInstance<Content.Text>().joinToString("") { c -> c.text }
            val b = runCatching { it.getBenchmarkInfo() }.getOrNull()
            lastStats = LlmStats((System.currentTimeMillis() - t0) / 1000.0, b?.lastPrefillTokenCount, b?.lastDecodeTokenCount,
                b?.lastPrefillTokensPerSecond, b?.lastDecodeTokensPerSecond, text.length, false)
            return text
        }
    }
}

fun peakRss(): String = File("/proc/self/status").readLines().filter { it.startsWith("VmHWM") || it.startsWith("VmRSS") }.joinToString(" · ")

@OptIn(ExperimentalApi::class)
fun main(args: Array<String>) {
    val model = args[0]
    if (args.getOrNull(1) == "catalog") { printCatalog(); return }
    ExperimentalFlags.enableBenchmark = true
    ExperimentalFlags.enableConversationConstrainedDecoding = true
    println("Memoria antes de cargar: ${peakRss()}")
    val t0 = System.currentTimeMillis()
    val threads = System.getenv("THREADS")?.toIntOrNull()
    val engine = Engine(EngineConfig(model, if (threads == null) Backend.CPU() else Backend.CPU(threads), null, null, 4096, null, "/tmp"))
    println("Hilos: ${threads ?: "predeterminado"} · núcleos ${Runtime.getRuntime().availableProcessors()}")
    engine.initialize()
    println("Carga: ${(System.currentTimeMillis() - t0) / 1000.0} s · ${peakRss()}")
    if (args.getOrNull(1) == "regex") { regexProbe(engine); engine.close(); return }
    if (args.getOrNull(1) == "speed") {
        val l = JvmLlm(engine)
        repeat(2) { l.generate("Eres un narrador.", "Cuenta en 6 frases la historia de un gato que aprende a hablar.", null, 3, 120, 0.7) }
        println("VELOCIDAD hilos=${threads ?: "pred"}: ${l.lastStats}")
        engine.close(); return
    }
    if (args.getOrNull(1) == "raw") {
        // Prompts libres: cada archivo *.prompt = 1.ª línea sistema, resto usuario. Escribe *.out.
        val l = JvmLlm(engine)
        val dir = File(args[2])
        val seeds = (System.getenv("SEEDS") ?: "1").split(',').map { it.trim().toInt() }
        dir.listFiles { f -> f.extension == "prompt" }!!.sortedBy { it.name }.forEach { f ->
            val (sys, user) = f.readText().let { it.substringBefore('\n') to it.substringAfter('\n') }
            val sb = StringBuilder()
            for (sd in seeds) {
                val txt = l.generate(sys, user, null, sd, (System.getenv("MAXTOK") ?: "400").toInt(), (System.getenv("LLM_TEMP") ?: "0.8").toDouble())
                sb.append("##### semilla $sd · ${l.lastStats?.summary()}\n$txt\n\n")
            }
            File(dir, f.nameWithoutExtension + ".out").writeText(sb.toString())
            println("${f.name}: ${l.lastStats?.summary()}")
        }
        engine.close(); return
    }
    if (args.getOrNull(1) == "produccion2") {
        // Dos etapas: Qwen escribe SÓLO el guion actuado; el storyboard lo arma StoryboardDrafter.
        val l = JvmLlm(engine)
        val dir = File(args[2]).apply { mkdirs() }
        val ideas = File(args[3]).readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        ideas.forEachIndexed { i, idea ->
            val o = com.viralstudio.ai.generator.ProductionGenerator.fromScript(l, idea, seed = 31 + i)
            File(dir, "q$i.report.txt").writeText("«$idea»\n" + o.report() + "\n\n" + o.attempts.joinToString("\n\n") { "##### ${it.stage}\n${it.reply}" })
            o.production?.let { File(dir, "q$i.json").writeText(com.viralstudio.ai.narrative.comp.CompCatalog.encode(it)) }
            println("=== $i «$idea» → ${o.brief.skill.id} · aprobado=${o.approved} · ${o.review?.score} · ${peakRss()}")
        }
        engine.close(); return
    }
    if (args.getOrNull(1) == "produccion") {
        // Producción completa: idea → director creativo → storyboard (Qwen) → composición → crítica.
        val l = JvmLlm(engine)
        val dir = File(args[2]).apply { mkdirs() }
        val ideas = File(args[3]).readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        ideas.forEachIndexed { i, idea ->
            val o = com.viralstudio.ai.generator.ProductionGenerator.generate(l, idea, seed = 21 + i, maxTokens = (System.getenv("MAXTOK") ?: "3000").toInt())
            File(dir, "p$i.report.txt").writeText("«$idea»\n" + o.report() + "\n\n" + o.attempts.joinToString("\n\n") { "##### ${it.stage}\n${it.reply}" })
            o.production?.let { File(dir, "p$i.json").writeText(com.viralstudio.ai.narrative.comp.CompCatalog.encode(it)) }
            println("=== $i «$idea» → ${o.brief.skill.id} · aprobado=${o.approved} · ${o.review?.score} · ${peakRss()}")
        }
        engine.close(); return
    }
    val llm = JvmLlm(engine)
    val out = File(args.getOrElse(2) { "/tmp/probe-out" }).apply { mkdirs() }
    val kind = args.getOrElse(1) { "narrativo" }
    // @archivo: una idea por línea en UTF-8 (los argumentos de la JVM pierden las tildes con locale POSIX).
    val ideas = args.drop(3).flatMap { a -> if (a.startsWith("@")) File(a.drop(1)).readLines(Charsets.UTF_8).filter { it.isNotBlank() } else listOf(a.replace('_', ' ')) }.ifEmpty { listOf("¿Qué pasaría si nunca pudieras dormir?") }
    val root = File("src/main/assets")
    val secs = System.getenv("SECONDS_TARGET")?.toIntOrNull() ?: 30
    ideas.forEachIndexed { i, raw ->
        // «genero::idea» fija la categoría (para comparar la misma idea en varias categorías).
        val genre = if ("::" in raw) raw.substringBefore("::") else "auto"
        val idea = raw.substringAfter("::")
        val o = if (kind == "medico") {
            val lib = AssetLibrary.parse(File(root, "library").listFiles { f -> f.extension == "json" }!!.associate { it.name to it.readText() })
            val k = MedicalKnowledge.parse(File(root, "knowledge/medico.json").readText())
            ScriptGenerator.medical(llm, idea, k, lib, 30, "sonda-$i", seed = 11 + i)
        } else ScriptGenerator.narrative(llm, idea, genre, secs, "sonda-$i", seed = 11 + i)
        val text = o.audit.text()
        File(out, "$kind-$i.txt").writeText(text + "\n\nErrores: ${o.errors}\nAvisos: ${o.warnings}\nMemoria: ${peakRss()}\n")
        println("=== $kind $i «$idea» → ${o.audit.result} · llamadas ${o.audit.calls.size} · " +
            o.audit.calls.joinToString(" | ") { "${it.stats?.prefillTokens}→${it.stats?.decodeTokens} tok ${"%.1f".format(it.stats?.seconds ?: 0.0)} s" } + " · ${peakRss()}")
        when (o) {
            is ScriptGenerator.Narrative -> o.project?.let { p ->
                File(out, "$kind-$i.json").writeText(com.viralstudio.ai.narrative.NarrativeCatalog.encode(p))
                File(out, "$kind-$i.guion.txt").writeText(buildString {
                    appendLine("«$idea» · categoría pedida: $genre · ${p.genre} · ${p.story?.format} · gancho ${p.story?.hook}")
                    appendLine("TITULO: ${p.title}")
                    p.scenes.forEachIndexed { k, sc -> val v = sc.voice
                        appendLine("${k + 1}. [${sc.role} · ${v?.intent} ${v?.intensity} ${v?.pace} antes ${v?.pauseBefore} después ${v?.pauseAfter} énfasis ${v?.emphasis}] ${sc.narration}")
                        appendLine("   visual: ${sc.set} · ${sc.camera.shot}/${sc.camera.move} · ${sc.actors.joinToString { a -> "${a.action}/${a.expression}" + a.beats.joinToString("") { b -> " →${b.at} ${b.expression ?: b.action}" } }} · trans ${sc.transition}" +
                            (sc.caption?.let { c -> " · rótulo «${c.text}»" } ?: "") + sc.props.joinToString("") { pr -> " · ${pr.id}@${pr.appear}" })
                    }
                    appendLine(); appendLine("Control de calidad:"); o.audit.quality.forEach { appendLine(it) }
                })
            }
            is ScriptGenerator.Medical -> o.project?.let { p -> File(out, "$kind-$i.json").writeText(com.viralstudio.ai.engine.project.ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), p)) }
        }
    }
    engine.close()
}
