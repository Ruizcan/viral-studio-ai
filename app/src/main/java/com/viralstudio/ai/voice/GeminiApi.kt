package com.viralstudio.ai.voice

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64
import com.viralstudio.ai.generator.AiModels
import com.viralstudio.ai.generator.QuotaError

/**
 * Formato de la API oficial de Gemini TTS (modelos 3.8, Interactions API), según
 * https://ai.google.dev/gemini-api/docs/speech-generation (consultada el 2026-12-09):
 *
 *  POST /v1beta/interactions
 *  { "model": "gemini-3.8-flash-tts",
 *    "input": [{ "type": "user_input", "content": [{ "type": "text", "text": "<transcripción>",
 *        "annotations": [{ "type": "speech_metadata", "style": "<estilo corto>" }] }] }],
 *    "response_format": { "type": "audio" },
 *    "generation_config": { "speech_config": [{ "voice": "Kore" }] } }
 *
 * El texto se lee literalmente y la interpretación va en `speech_metadata.style`: el narrador
 * nunca lee las instrucciones. La respuesta trae el audio en base64 en
 * `steps[].content[]` (type "audio"): WAV de 24 kHz, mono, 16 bits.
 *
 * Puro (sin Android): se prueba en la JVM.
 */
object GeminiApi {
    const val OFFICIAL_BASE = "https://generativelanguage.googleapis.com"
    val MODELS get() = AiModels.GEMINI_VOICE

    /** Voces prediseñadas de la documentación (nombre → carácter). */
    val PREBUILT = listOf(
        "Zephyr" to "Brillante", "Puck" to "Animada", "Charon" to "Informativa", "Kore" to "Firme",
        "Fenrir" to "Entusiasta", "Leda" to "Juvenil", "Orus" to "Firme", "Aoede" to "Ligera",
        "Callirrhoe" to "Relajada", "Autonoe" to "Brillante", "Enceladus" to "Susurrante", "Iapetus" to "Clara",
        "Umbriel" to "Relajada", "Algieba" to "Suave", "Despina" to "Suave", "Erinome" to "Clara",
        "Algenib" to "Grave", "Rasalgethi" to "Informativa", "Laomedeia" to "Animada", "Achernar" to "Suave",
        "Alnilam" to "Firme", "Schedar" to "Equilibrada", "Gacrux" to "Madura", "Pulcherrima" to "Directa",
        "Achird" to "Amigable", "Zubenelgenubi" to "Casual", "Vindemiatrix" to "Gentil", "Sadachbia" to "Vivaz",
        "Sadaltager" to "Experta", "Sulafat" to "Cálida",
    )

    /** Códigos de idioma latinoamericanos para filtrar la biblioteca ampliada de voces. */
    val LATAM_CODES = listOf("es-US", "es-MX", "es-419", "es-CO", "es-AR", "es-CL", "es-PE")

    private val json = Json { ignoreUnknownKeys = true }

    fun requestBody(model: String, text: String, style: String?, voice: String): String = buildJsonObject {
        put("model", model)
        putJsonArray("input") {
            add(buildJsonObject {
                put("type", "user_input")
                putJsonArray("content") {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", text)
                        if (!style.isNullOrBlank()) putJsonArray("annotations") {
                            add(buildJsonObject { put("type", "speech_metadata"); put("style", style) })
                        }
                    })
                }
            })
        }
        putJsonObject("response_format") { put("type", "audio") }
        putJsonObject("generation_config") {
            put("speech_config", buildJsonArray { add(buildJsonObject { put("voice", voice) }) })
        }
    }.toString()

    /**
     * Toda la narración en UNA solicitud: cada frase es un elemento de texto con su propio estilo
     * (`speech_metadata.style`), la misma estructura que la documentación usa para anotar cada
     * turno. El texto se lee literalmente; las instrucciones nunca se leen en voz alta.
     */
    fun requestBodyMulti(model: String, parts: List<Pair<String, String?>>, voice: String): String = buildJsonObject {
        put("model", model)
        putJsonArray("input") {
            add(buildJsonObject {
                put("type", "user_input")
                putJsonArray("content") {
                    parts.forEach { (text, style) ->
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", text)
                            if (!style.isNullOrBlank()) putJsonArray("annotations") {
                                add(buildJsonObject { put("type", "speech_metadata"); put("style", style) })
                            }
                        })
                    }
                }
            })
        }
        putJsonObject("response_format") { put("type", "audio") }
        putJsonObject("generation_config") {
            put("speech_config", buildJsonArray { add(buildJsonObject { put("voice", voice) }) })
        }
    }.toString()

    /** Extrae el último bloque de audio (base64) de la respuesta. */
    fun audioBytes(response: String): ByteArray? = audioBlocks(response).lastOrNull()

    /**
     * Todos los bloques de audio de la respuesta, en orden: elementos `{"type": "audio", "data"}`
     * de `steps[].content[]` y, si no hay ninguno, `output_audio.data` (forma del SDK).
     */
    fun audioBlocks(response: String): List<ByteArray> {
        val root = runCatching { json.parseToJsonElement(response) }.getOrNull() ?: return emptyList()
        val found = ArrayList<String>()
        var outputAudio: String? = null
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> {
                    val type = (e["type"] as? JsonPrimitive)?.contentOrNull
                    val data = (e["data"] as? JsonPrimitive)?.contentOrNull
                    if (type == "audio" && data != null) found += data
                    ((e["output_audio"] as? JsonObject)?.get("data") as? JsonPrimitive)?.contentOrNull?.let { outputAudio = it }
                    e.values.forEach(::walk)
                }
                is JsonArray -> e.forEach(::walk)
                else -> {}
            }
        }
        walk(root)
        val list = found.ifEmpty { listOfNotNull(outputAudio) }
        return list.mapNotNull { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
    }

    /** Voces de `GET /v1beta/voices` (campos según la documentación; se toleran ausencias). */
    fun parseVoices(response: String): List<VoiceOption> {
        val root = runCatching { json.parseToJsonElement(response).jsonObject }.getOrNull() ?: return emptyList()
        val arr = (root["voices"] as? JsonArray) ?: return emptyList()
        return arr.mapNotNull { v ->
            val o = v as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            val id = s("id") ?: s("name")?.substringAfterLast('/') ?: return@mapNotNull null
            val lang = s("language_code") ?: s("languageCode") ?: "es"
            val label = listOfNotNull(s("display_name") ?: s("displayName") ?: id, lang, s("accent"), s("gender")).joinToString(" · ")
            VoiceOption(id, label, s("description") ?: "", lang, offline = false)
        }
    }

    fun nextPageToken(response: String): String? = runCatching {
        json.parseToJsonElement(response).jsonObject["next_page_token"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * Error HTTP → excepción con un mensaje claro: QUÉ tarea (guion o voz) y QUÉ modelo fallaron,
     * y, si fue de cuota, cuál ([com.viralstudio.ai.generator.QuotaError]).
     */
    fun error(code: Int, body: String, task: AiModels.Task = AiModels.Task.VOICE, model: String = "Gemini",
              retryAfter: String? = null, nowMs: Long = System.currentTimeMillis(),
              localTime: (Long) -> String = { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)) },
              headers: Map<String, String> = emptyMap()): VoiceException {
        val err = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
        val status = (err?.get("status") as? JsonPrimitive)?.contentOrNull ?: (err?.get("code") as? JsonPrimitive)?.contentOrNull?.takeIf { it.toIntOrNull() == null } ?: ""
        val msg = QuotaError.redact((err?.get("message") as? JsonPrimitive)?.contentOrNull ?: body.take(200))
        val who = "${task.label} · $model"
        QuotaError.parse(code, body, retryAfter, headers)?.let { q ->
            return VoiceException(QuotaError.describe(q, task, model, nowMs, localTime),
                if (q.blocking) VoiceException.Kind.AUTH else VoiceException.Kind.QUOTA, quota = q, model = model, http = code,
                diagnostic = q.diagnostic(task.label, model, nowMs, localTime))
        }
        val diag = QuotaError.redact(buildString {
            appendLine("Diagnóstico de Gemini · ${localTime(nowMs)}")
            appendLine("Tarea: ${task.label} · modelo pedido: $model")
            appendLine("HTTP $code · status ${status.ifEmpty { "—" }}")
            appendLine("Mensaje: $msg")
            val h = QuotaError.usefulHeaders(headers)
            appendLine("Cabeceras: " + (h.entries.joinToString(" · ") { "${it.key}: ${it.value}" }.ifEmpty { "ninguna relevante" }))
            appendLine("Cuerpo de la respuesta:")
            append(body.take(4000).ifBlank { "(vacío)" })
        })
        return when {
            code == 401 || code == 403 || status == "PERMISSION_DENIED" || status == "UNAUTHENTICATED" || msg.contains("API key", true) ->
                VoiceException("$who: Gemini rechazó la credencial ($code $status). Revisa la clave o el token del servidor en Voz › Gemini. Detalle: $msg", VoiceException.Kind.AUTH, model = model, http = code, diagnostic = diag)
            code == 404 || status == "NOT_FOUND" -> VoiceException("$who: el modelo no existe o tu conexión no tiene acceso a él ($code). Elige otro modelo. Detalle: $msg", model = model, http = code, diagnostic = diag)
            code >= 500 -> VoiceException("$who: el servicio de Gemini falló temporalmente ($code). Se puede reintentar. Detalle: $msg", VoiceException.Kind.NETWORK, model = model, http = code, diagnostic = diag)
            else -> VoiceException("$who: Gemini rechazó la petición ($code $status): $msg", model = model, http = code, diagnostic = diag)
        }
    }
}
