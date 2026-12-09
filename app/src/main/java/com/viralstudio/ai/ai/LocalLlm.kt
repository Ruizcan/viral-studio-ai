package com.viralstudio.ai.ai

import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.viralstudio.ai.generator.LlmStats
import com.viralstudio.ai.generator.TextModel
import java.io.File

/**
 * Modelo de lenguaje local con LiteRT-LM (Apache-2.0), en CPU y sin red. El archivo
 * `.litertlm` lo importa el usuario ([ModelStore]); la app no descarga nada.
 *
 * Memoria: el motor ocupa aproximadamente el tamaño del modelo en RAM. Se crea para escribir
 * los guiones de un lote y se cierra con [close] ANTES de la voz y del render, de modo que
 * nunca coinciden en memoria IA, TTS y gráficos.
 *
 * Estado: compilado y empaquetado; su rendimiento y la calidad de los guiones se miden en el
 * teléfono (diagnóstico), no están verificados de antemano (ver docs/LOCAL_LLM.md).
 */
@OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
class LocalLlm private constructor(
    private val engine: Engine,
    val loadSeconds: Double,
    val modelName: String,
    /** Hilos de CPU pedidos al motor (null = los que elige LiteRT-LM). */
    val threads: Int?,
    private val conditions: (() -> String)?,
) : TextModel, AutoCloseable {

    override val label: String = "IA local ($modelName)"
    override var lastStats: LlmStats? = null
        private set

    /**
     * Genera una respuesta. La app NO pasa [regex]: con el Qwen2.5 `.litertlm` comprobado, la
     * decodificación restringida de LiteRT-LM detiene la salida tras «TITULO:» (no admite el
     * espacio literal). Si se pasa una regex y la respuesta sale vacía o casi vacía, se repite
     * sin restricción. La plantilla de chat y los tokens especiales los aplica LiteRT-LM a
     * partir de los metadatos del propio archivo `.litertlm` (plantilla Qwen «<|im_start|>»).
     */
    override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double): String {
        fun run(constrained: Boolean): String {
            val config = ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = temperature, seed = seed),
                enableResponseFormat = constrained,
                maxOutputToken = maxTokens,
            )
            val t0 = SystemClock.elapsedRealtime()
            engine.createConversation(config).use { conv ->
                val format = if (constrained && regex != null) ResponseFormat.regex(regex) else null
                val msg = conv.sendMessage(user, emptyMap(), null, null, null, null, null, format)
                val text = msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                val b = runCatching { conv.getBenchmarkInfo() }.getOrNull()
                lastStats = LlmStats(
                    seconds = secs,
                    prefillTokens = b?.lastPrefillTokenCount?.takeIf { it > 0 },
                    decodeTokens = b?.lastDecodeTokenCount?.takeIf { it > 0 },
                    prefillTokensPerSecond = b?.lastPrefillTokensPerSecond?.takeIf { it > 0 },
                    decodeTokensPerSecond = b?.lastDecodeTokensPerSecond?.takeIf { it > 0 },
                    outputChars = text.length,
                    constrained = constrained && regex != null,
                    device = "hilos de CPU: ${threads ?: "los del motor"}" + (conditions?.let { c -> runCatching { " · " + c() }.getOrDefault("") } ?: ""),
                )
                return text
            }
        }
        if (regex == null) return run(false)
        val constrained = runCatching { run(true) }.getOrNull()
        return if (constrained == null || constrained.trim().length < 20) run(false) else constrained
    }

    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)
    override fun close() { if (closed.compareAndSet(false, true)) { try { engine.close() } finally { OPEN.decrementAndGet() } } }

    companion object {
        /** Modelos Qwen cargados ahora en este proceso (Chatterbox no se carga mientras haya alguno). */
        val OPEN = java.util.concurrent.atomic.AtomicInteger(0)

        /** Carga el modelo (puede tardar decenas de segundos). Lanza excepción si no es válido. */
        fun load(model: File, cacheDir: File, maxTokens: Int = 4096, threads: Int? = null, conditions: (() -> String)? = null): LocalLlm {
            require(model.isFile) { "No se encontró el modelo ${model.name}" }
            val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull()
            require(abi == "arm64-v8a") { "La IA local necesita un teléfono de 64 bits (arm64); este usa $abi." }
            var engine: Engine? = null
            val t0 = SystemClock.elapsedRealtime()
            // Métricas reales (tokens/s) y decodificación restringida en conversaciones:
            // opciones experimentales de LiteRT-LM; si fallan, el resto funciona igual.
            runCatching {
                com.google.ai.edge.litertlm.ExperimentalFlags.enableBenchmark = true
                com.google.ai.edge.litertlm.ExperimentalFlags.enableConversationConstrainedDecoding = true
            }
            try {
                engine = Engine(EngineConfig(model.absolutePath, Backend.CPU(threads?.takeIf { it > 0 }), null, null, maxTokens, null, cacheDir.absolutePath))
                engine.initialize()
                OPEN.incrementAndGet()
                return LocalLlm(engine, (SystemClock.elapsedRealtime() - t0) / 1000.0, model.name, threads?.takeIf { it > 0 }, conditions)
            } catch (e: Throwable) { // incluye UnsatisfiedLinkError / falta de memoria
                runCatching { engine?.close() }
                throw IllegalStateException("No se pudo cargar ${model.name}: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }
    }
}
