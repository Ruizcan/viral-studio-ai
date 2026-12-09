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
    val MODELS = listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts")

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

    /** Extrae el último bloque de audio (base64) de la respuesta. */
    fun audioBytes(response: String): ByteArray? {
        val root = runCatching { json.parseToJsonElement(response) }.getOrNull() ?: return null
        var last: String? = null
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> {
                    val type = (e["type"] as? JsonPrimitive)?.contentOrNull
                    val data = (e["data"] as? JsonPrimitive)?.contentOrNull
                    if (type == "audio" && data != null) last = data
                    e.values.forEach(::walk)
                }
                is JsonArray -> e.forEach(::walk)
                else -> {}
            }
        }
        walk(root)
        return last?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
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

    /** Error HTTP → excepción con un mensaje claro y el tipo (cuota, clave, red…). */
    fun error(code: Int, body: String): VoiceException {
        val err = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
        val status = (err?.get("status") as? JsonPrimitive)?.contentOrNull ?: ""
        val msg = ((err?.get("message") as? JsonPrimitive)?.contentOrNull ?: body.take(200)).replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[clave oculta]")
        return when {
            code == 429 || status == "RESOURCE_EXHAUSTED" -> VoiceException(
                "Cuota gratuita de Gemini agotada por ahora (429). El guion y las escenas se conservan; puedes continuar más tarde (las cuotas diarias se reinician a medianoche, hora del Pacífico) o elegir otro motor. No se activa ningún pago. Detalle: $msg",
                VoiceException.Kind.QUOTA)
            code == 401 || code == 403 || status == "PERMISSION_DENIED" || status == "UNAUTHENTICATED" || msg.contains("API key", true) ->
                VoiceException("Gemini rechazó la credencial ($code $status). Revisa la clave o el token del servidor en la pestaña Voz. Detalle: $msg", VoiceException.Kind.AUTH)
            code >= 500 -> VoiceException("El servicio de Gemini falló temporalmente ($code). Se puede reintentar. Detalle: $msg", VoiceException.Kind.NETWORK)
            else -> VoiceException("Gemini rechazó la petición ($code $status): $msg")
        }
    }
}
