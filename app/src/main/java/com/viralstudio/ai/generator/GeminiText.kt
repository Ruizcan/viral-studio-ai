package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.story.WebSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Transporte HTTP hacia la API de Gemini (en la app: servidor propio o clave del usuario). */
interface GeminiTransport {
    fun post(path: String, body: String, timeoutMs: Int): String
    fun get(path: String, timeoutMs: Int): String
}

/** Límite diario de peticiones que fija el usuario (se comprueba ANTES de cada llamada). */
interface QuotaBudget {
    val limit: Int
    fun used(): Int
    /** true = queda cupo y se cuenta la petición; false = no se llama. */
    fun tryAcquire(): Boolean
    fun remaining(): Int = (limit - used()).coerceAtLeast(0)
}

/** Error del proveedor en línea con su tipo (la fábrica decide si pausar o fallar). */
class RemoteModelException(message: String, val kind: Kind = Kind.ERROR, cause: Throwable? = null,
                           /** Cuota concreta alcanzada, si fue un error de cuota. */
                           val quota: QuotaInfo? = null,
                           /** Modelo de guion que falló. */
                           val model: String? = null,
                           /** Diagnóstico completo de la respuesta (sin clave), para copiarlo. */
                           val diagnostic: String? = null) : Exception(message, cause) {
    enum class Kind { ERROR, QUOTA, AUTH, NETWORK, CONSENT }
}

/** Una respuesta de `generateContent`, ya interpretada. */
data class GeminiReply(
    val text: String,
    val finishReason: String?,
    val promptTokens: Int?,
    val outputTokens: Int?,
    val thoughtTokens: Int?,
    /** Fragmentos del texto respaldados por la búsqueda de Google, con sus fuentes. */
    val grounding: List<Pair<String, List<WebSource>>> = emptyList(),
    val blockReason: String? = null,
)

/**
 * Formato de la API de texto de Gemini (`POST /v1beta/models/{modelo}:generateContent`), según
 * https://ai.google.dev/api/generate-content y la guía de salida estructurada
 * (https://ai.google.dev/gemini-api/docs/structured-output), consultadas el 2026-12-10.
 * Puro (sin Android): se prueba en la JVM.
 */
object GeminiText {
    /** Modelo sugerido: Flash-Lite, el de mayor cuota gratuita diaria según la documentación. */
    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    /** Sugerencias si la lista del servicio no está disponible (se valida con la API al usarlas). */
    val SUGGESTED get() = AiModels.GEMINI_SCRIPT

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun path(model: String) = "/v1beta/models/${model.trim()}:generateContent"

    fun requestBody(system: String, user: String, temperature: Double, maxTokens: Int, seed: Int?,
                    schema: JsonObject? = null, grounding: Boolean = false): String = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
        putJsonArray("contents") {
            add(buildJsonObject { put("role", "user"); putJsonArray("parts") { add(buildJsonObject { put("text", user) }) } })
        }
        putJsonObject("generationConfig") {
            put("temperature", temperature)
            put("maxOutputTokens", maxTokens)
            seed?.let { put("seed", it) }
            // La salida estructurada no se combina con la búsqueda en todos los modelos: con búsqueda
            // se pide el JSON en el texto y se extrae.
            if (schema != null && !grounding) {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
            }
        }
        if (grounding) putJsonArray("tools") { add(buildJsonObject { putJsonObject("google_search") {} }) }
    }.toString()

    fun parse(response: String): GeminiReply {
        val root = runCatching { json.parseToJsonElement(response).jsonObject }.getOrElse { throw RemoteModelException("Respuesta de Gemini no válida: ${response.take(200)}") }
        val block = (root["promptFeedback"] as? JsonObject)?.get("blockReason")?.jsonPrimitive?.contentOrNull
        val cand = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
        val parts = ((cand?.get("content") as? JsonObject)?.get("parts") as? JsonArray).orEmpty()
        val text = parts.mapNotNull { p ->
            val o = p as? JsonObject ?: return@mapNotNull null
            if ((o["thought"] as? JsonPrimitive)?.booleanOrNull == true) null else (o["text"] as? JsonPrimitive)?.contentOrNull
        }.joinToString("")
        val usage = root["usageMetadata"] as? JsonObject
        fun u(k: String) = (usage?.get(k) as? JsonPrimitive)?.intOrNull
        val gm = cand?.get("groundingMetadata") as? JsonObject
        val chunks = (gm?.get("groundingChunks") as? JsonArray).orEmpty().map { c ->
            val w = (c as? JsonObject)?.get("web") as? JsonObject
            WebSource((w?.get("uri") as? JsonPrimitive)?.contentOrNull ?: "", (w?.get("title") as? JsonPrimitive)?.contentOrNull ?: "")
        }
        val supports = (gm?.get("groundingSupports") as? JsonArray).orEmpty().mapNotNull { s ->
            val o = s as? JsonObject ?: return@mapNotNull null
            val seg = ((o["segment"] as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val idx = (o["groundingChunkIndices"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            seg to idx.mapNotNull { chunks.getOrNull(it) }.filter { it.uri.isNotBlank() }
        }.filter { it.second.isNotEmpty() }
        return GeminiReply(text, (cand?.get("finishReason") as? JsonPrimitive)?.contentOrNull, u("promptTokenCount"), u("candidatesTokenCount"),
            u("thoughtsTokenCount"), supports, block)
    }

    /** Modelos de texto que admiten `generateContent` (de `GET /v1beta/models`). */
    fun parseModels(response: String): List<Pair<String, String>> {
        val root = runCatching { json.parseToJsonElement(response).jsonObject }.getOrNull() ?: return emptyList()
        return (root["models"] as? JsonArray).orEmpty().mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            val id = (o["name"] as? JsonPrimitive)?.contentOrNull?.removePrefix("models/") ?: return@mapNotNull null
            val methods = (o["supportedGenerationMethods"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            if ("generateContent" !in methods) return@mapNotNull null
            if (listOf("tts", "image", "embedding", "live", "audio", "veo", "imagen").any { it in id }) return@mapNotNull null
            if (AiModels.isRetired(id)) return@mapNotNull null
            id to ((o["displayName"] as? JsonPrimitive)?.contentOrNull ?: id)
        }
    }

    fun nextPageToken(response: String): String? = runCatching {
        json.parseToJsonElement(response).jsonObject["nextPageToken"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** El primer objeto JSON de un texto (tolera ```json … ``` y texto alrededor). */
    fun extractJson(text: String): JsonObject? {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        runCatching { return json.parseToJsonElement(t).jsonObject }
        val a = t.indexOf('{'); val b = t.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return runCatching { json.parseToJsonElement(t.substring(a, b + 1)).jsonObject }.getOrNull()
    }

    // -------- utilidades para esquemas (subconjunto OpenAPI que acepta `responseSchema`)
    fun str(enum: List<String>? = null) = buildJsonObject { put("type", "STRING"); enum?.let { e -> put("enum", buildJsonArray { e.forEach { add(JsonPrimitive(it)) } }) } }
    fun num() = buildJsonObject { put("type", "NUMBER") }
    fun int() = buildJsonObject { put("type", "INTEGER") }
    fun arr(items: JsonObject) = buildJsonObject { put("type", "ARRAY"); put("items", items) }
    fun obj(props: Map<String, JsonElement>, required: List<String>) = buildJsonObject {
        put("type", "OBJECT")
        put("properties", JsonObject(props))
        put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
    }
}

/**
 * Gemini como [TextModel]: la misma interfaz que la IA local, de modo que todo el resto del
 * sistema (prompts por etapas, médico, ideas) puede usarlo sin cambios. Comprueba el límite
 * diario ANTES de cada llamada; nunca cambia de modelo ni de proveedor por su cuenta.
 */
class GeminiTextModel(
    private val transport: GeminiTransport,
    val model: String,
    private val budget: QuotaBudget,
    val grounding: Boolean = false,
    private val clock: () -> Long = System::nanoTime,
    /**
     * Ahorro de solicitudes: UNA petición por guion (idea + guion + dirección de escena). Sin la
     * petición de corrección; lo que quede mal se corrige con hechos verificados locales o pasa a revisión.
     */
    val oneRequest: Boolean = true,
) : TextModel {
    override val label = "Gemini $model (en línea)" + if (grounding) " · búsqueda de Google" else ""
    override var lastStats: LlmStats? = null; private set
    var lastReply: GeminiReply? = null; private set
    /** Peticiones hechas por este objeto (para la comparación y el diagnóstico). */
    var calls = 0; private set

    /** Margen de tokens: los modelos con razonamiento lo consumen del mismo límite de salida. */
    private fun outTokens(maxTokens: Int) = (maxTokens * 4).coerceIn(2048, 8192)

    fun call(system: String, user: String, temperature: Double, maxTokens: Int, seed: Int?, schema: JsonObject?, useGrounding: Boolean = grounding): GeminiReply {
        if (!budget.tryAcquire()) throw RemoteModelException(
            "Se alcanzó el límite diario de ${budget.limit} peticiones de guion que configuraste para Gemini. El trabajo hecho se conserva; " +
                "continúa mañana (la cuota gratuita se reinicia a medianoche, hora del Pacífico), sube el límite si tu cuota lo permite o elige la IA local. " +
                "No se cambia de proveedor automáticamente.", RemoteModelException.Kind.QUOTA)
        val t0 = clock()
        calls++
        val resp = transport.post(GeminiText.path(model), GeminiText.requestBody(system, user, temperature, outTokens(maxTokens), seed, schema, useGrounding), 120_000)
        val r = GeminiText.parse(resp)
        val secs = (clock() - t0) / 1e9
        lastReply = r
        lastStats = LlmStats(secs, r.promptTokens, r.outputTokens,
            r.promptTokens?.let { if (secs > 0) it / secs else null }, r.outputTokens?.let { if (secs > 0) it / secs else null },
            r.text.length, constrained = schema != null && !useGrounding,
            device = "en línea · $model" + (r.thoughtTokens?.let { " · razonamiento $it tokens" } ?: "") + " · fin ${r.finishReason ?: "?"}")
        if (r.blockReason != null) throw RemoteModelException("Gemini bloqueó la petición (${r.blockReason}).")
        if (r.text.isBlank()) throw RemoteModelException("Gemini respondió sin texto (fin: ${r.finishReason ?: "desconocido"}).")
        return r
    }

    override fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double): String =
        call(system, user, temperature, maxTokens, seed, null, useGrounding = false).text
}
