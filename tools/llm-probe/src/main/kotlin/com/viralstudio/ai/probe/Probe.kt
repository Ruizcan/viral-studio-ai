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
    val llm = JvmLlm(engine)
    val out = File(args.getOrElse(2) { "/tmp/probe-out" }).apply { mkdirs() }
    val kind = args.getOrElse(1) { "narrativo" }
    val ideas = args.drop(3).map { it.replace('_', ' ') }.ifEmpty { listOf("¿Qué pasaría si nunca pudieras dormir?") }
    val root = File("src/main/assets")
    ideas.forEachIndexed { i, idea ->
        val o = if (kind == "medico") {
            val lib = AssetLibrary.parse(File(root, "library").listFiles { f -> f.extension == "json" }!!.associate { it.name to it.readText() })
            val k = MedicalKnowledge.parse(File(root, "knowledge/medico.json").readText())
            ScriptGenerator.medical(llm, idea, k, lib, 30, "sonda-$i", seed = 11 + i)
        } else ScriptGenerator.narrative(llm, idea, "auto", 30, "sonda-$i", seed = 11 + i)
        val text = o.audit.text()
        File(out, "$kind-$i.txt").writeText(text + "\n\nErrores: ${o.errors}\nAvisos: ${o.warnings}\nMemoria: ${peakRss()}\n")
        println("=== $kind $i «$idea» → ${o.audit.result} · llamadas ${o.audit.calls.size} · " +
            o.audit.calls.joinToString(" | ") { "${it.stats?.prefillTokens}→${it.stats?.decodeTokens} tok ${"%.1f".format(it.stats?.seconds ?: 0.0)} s" } + " · ${peakRss()}")
        when (o) {
            is ScriptGenerator.Narrative -> o.project?.let { p -> File(out, "$kind-$i.json").writeText(com.viralstudio.ai.narrative.NarrativeCatalog.encode(p)) }
            is ScriptGenerator.Medical -> o.project?.let { p -> File(out, "$kind-$i.json").writeText(com.viralstudio.ai.engine.project.ProjectJson.encodeToString(com.viralstudio.ai.engine.project.VideoProject.serializer(), p)) }
        }
    }
    engine.close()
}
