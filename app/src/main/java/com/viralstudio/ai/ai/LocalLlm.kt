package com.viralstudio.ai.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.viralstudio.ai.generator.TextModel
import java.io.File

/**
 * Modelo de lenguaje local con LiteRT-LM (Apache-2.0), en CPU y sin red. El archivo
 * `.litertlm` lo importa el usuario ([ModelStore]); la app no descarga nada.
 *
 * Memoria: el motor ocupa aproximadamente el tamaño del modelo en RAM. Se crea para escribir
 * los guiones de un pedido y se cierra con [close] ANTES de la voz y del render, de modo que
 * nunca coinciden en memoria IA, TTS y gráficos.
 *
 * Estado: compilado y empaquetado, pero su rendimiento y la calidad de los guiones NO están
 * verificados en un teléfono real (ver docs/LOCAL_LLM.md).
 */
class LocalLlm private constructor(private val engine: Engine) : TextModel, AutoCloseable {

    override val label: String = "IA local (LiteRT-LM)"

    /**
     * Genera una respuesta. Con [regex], la salida se restringe al formato de líneas del
     * guion compacto (decodificación restringida); si el modelo no admite la restricción,
     * se reintenta sin ella y el compilador valida el resultado igualmente.
     */
    override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int): String {
        fun run(constrained: Boolean): String {
            val config = ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.7, seed = seed),
                enableResponseFormat = constrained,
                maxOutputToken = maxTokens,
            )
            engine.createConversation(config).use { conv ->
                val format = if (constrained && regex != null) ResponseFormat.regex(regex) else null
                val msg = conv.sendMessage(user, emptyMap(), null, null, null, null, null, format)
                return msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            }
        }
        return if (regex == null) run(false) else try {
            run(true)
        } catch (e: Exception) {
            run(false)
        }
    }

    override fun close() = engine.close()

    companion object {
        /** Carga el modelo (puede tardar decenas de segundos). Lanza excepción si no es válido. */
        fun load(model: File, cacheDir: File, maxTokens: Int = 4096): LocalLlm {
            require(model.isFile) { "No se encontró el modelo ${model.name}" }
            val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull()
            require(abi == "arm64-v8a") { "La IA local necesita un teléfono de 64 bits (arm64); este usa $abi." }
            var engine: Engine? = null
            try {
                engine = Engine(EngineConfig(model.absolutePath, Backend.CPU(), null, null, maxTokens, null, cacheDir.absolutePath))
                engine.initialize()
                return LocalLlm(engine)
            } catch (e: Throwable) { // incluye UnsatisfiedLinkError / falta de memoria
                runCatching { engine?.close() }
                throw IllegalStateException("No se pudo cargar ${model.name}: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }
    }
}
