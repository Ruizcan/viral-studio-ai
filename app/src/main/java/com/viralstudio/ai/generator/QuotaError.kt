package com.viralstudio.ai.generator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Qué cuota concreta se alcanzó, interpretando la respuesta de error de Gemini. Puro (JVM).
 *
 * Dos formatos:
 *  - `generateContent` (texto): formato estándar de Google, `{"error": {"code": 429,
 *    "status": "RESOURCE_EXHAUSTED", "message": …, "details": [{"@type":
 *    "type.googleapis.com/google.rpc.QuotaFailure", "violations": [{"quotaMetric", "quotaId",
 *    "quotaDimensions", "quotaValue"}]}, {"@type": "…google.rpc.RetryInfo", "retryDelay": "37s"}]}}`.
 *  - Interactions API (voz), según aistudio.google.com/docs/api-errors: `{"error": {"code":
 *    "quota_exceeded" | "rate_limit_exceeded" | "too_many_requests", "message": …}}`.
 * Además se lee la cabecera `Retry-After` si existe. Lo que no viene en la respuesta no se inventa.
 */
data class QuotaInfo(
    val scope: Scope,
    /** Código del servicio (p. ej. quota_exceeded, RESOURCE_EXHAUSTED). */
    val code: String?,
    val quotaId: String?,
    val metric: String?,
    /** Límite que informa el servicio (quotaValue), si lo informa. */
    val limit: Long?,
    /** Modelo de la dimensión de la cuota, si viene. */
    val model: String?,
    val retryAfterSec: Double?,
    val message: String,
) {
    enum class Scope(val label: String) {
        DAY("límite diario de solicitudes"),
        MINUTE("límite de solicitudes por minuto"),
        TOKENS("límite de tokens por minuto"),
        UNKNOWN("límite de cuota (el servicio no indicó cuál)"),
        /** 402: crédito prepago agotado. No se reintenta y nunca se recarga solo. */
        PAYMENT("pago requerido"),
        /** 403: el proyecto no tiene acceso al nivel gratuito. */
        FREE_TIER_BLOCKED("nivel gratuito no disponible para el proyecto"),
    }

    val transient get() = scope == Scope.MINUTE || scope == Scope.TOKENS || scope == Scope.UNKNOWN
    val blocking get() = scope == Scope.PAYMENT || scope == Scope.FREE_TIER_BLOCKED

    /** Hasta cuándo no conviene volver a llamar a ese modelo (ms), o null si no hay que esperar a una hora concreta. */
    fun untilMs(nowMs: Long): Long? = when (scope) {
        Scope.DAY -> QuotaError.nextPacificMidnight(nowMs)
        Scope.MINUTE, Scope.TOKENS, Scope.UNKNOWN -> nowMs + ((retryAfterSec ?: 60.0) * 1000).toLong().coerceIn(1_000, 15 * 60_000)
        Scope.PAYMENT, Scope.FREE_TIER_BLOCKED -> null
    }

    /** Detalle técnico corto para el registro y el diagnóstico. */
    fun detail(): String = listOfNotNull(
        code, quotaId?.let { "quotaId=$it" }, metric?.let { "métrica=$it" }, limit?.let { "límite=$it" },
        model?.let { "modelo=$it" }, retryAfterSec?.let { "reintentar en %.0f s".format(it) },
    ).joinToString(" · ")
}

object QuotaError {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")

    /** Próxima medianoche del Pacífico (cuando se reinician las cuotas diarias), en ms. */
    fun nextPacificMidnight(nowMs: Long): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), PACIFIC)
        return now.toLocalDate().plusDays(1).atStartOfDay(PACIFIC).toInstant().toEpochMilli()
    }

    /** Día de cuota (fecha del Pacífico) para los contadores diarios. */
    fun pacificDay(nowMs: Long): String = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), PACIFIC).toLocalDate().toString()

    private fun duration(s: String?): Double? = s?.trim()?.removeSuffix("s")?.toDoubleOrNull()

    /** null si el error no tiene que ver con cuotas ni pagos. */
    fun parse(httpCode: Int, body: String, retryAfterHeader: String? = null): QuotaInfo? {
        val err = runCatching { json.parseToJsonElement(body).jsonObject["error"] as? JsonObject }.getOrNull()
        val codeEl = err?.get("code") as? JsonPrimitive
        val codeStr = codeEl?.contentOrNull?.takeIf { it.toIntOrNull() == null }
        val status = (err?.get("status") as? JsonPrimitive)?.contentOrNull
        val message = ((err?.get("message") as? JsonPrimitive)?.contentOrNull ?: body.take(300)).let(::redact)
        val details = (err?.get("details") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        fun typed(suffix: String) = details.firstOrNull { (it["@type"] as? JsonPrimitive)?.contentOrNull?.endsWith(suffix) == true }
        val violation = (typed("QuotaFailure")?.get("violations") as? JsonArray)?.firstOrNull() as? JsonObject
        fun v(k: String) = (violation?.get(k) as? JsonPrimitive)?.contentOrNull
        val dims = violation?.get("quotaDimensions") as? JsonObject
        val retry = duration((typed("RetryInfo")?.get("retryDelay") as? JsonPrimitive)?.contentOrNull) ?: retryAfterHeader?.trim()?.toDoubleOrNull()
        val reason = (typed("ErrorInfo")?.get("reason") as? JsonPrimitive)?.contentOrNull
        val quotaId = v("quotaId"); val metric = v("quotaMetric")
        val all = listOfNotNull(codeStr, status, quotaId, metric, reason, message).joinToString(" ").lowercase()

        val scope = when {
            httpCode == 402 || codeStr == "payment_required" -> QuotaInfo.Scope.PAYMENT
            httpCode == 403 && ("free_tier" in all || "free tier" in all) -> QuotaInfo.Scope.FREE_TIER_BLOCKED
            httpCode != 429 && status != "RESOURCE_EXHAUSTED" && codeStr !in RATE_CODES -> return null
            quotaId != null && "perday" in quotaId.lowercase() -> QuotaInfo.Scope.DAY
            quotaId != null && "token" in quotaId.lowercase() -> QuotaInfo.Scope.TOKENS
            quotaId != null && "perminute" in quotaId.lowercase() -> QuotaInfo.Scope.MINUTE
            codeStr == "quota_exceeded" -> QuotaInfo.Scope.DAY
            codeStr == "rate_limit_exceeded" || codeStr == "too_many_requests" -> QuotaInfo.Scope.MINUTE
            "per day" in all || "daily" in all || "perday" in all -> QuotaInfo.Scope.DAY
            "token" in all && "minute" in all -> QuotaInfo.Scope.TOKENS
            "per minute" in all || "perminute" in all -> QuotaInfo.Scope.MINUTE
            else -> QuotaInfo.Scope.UNKNOWN
        }
        return QuotaInfo(scope, codeStr ?: status ?: httpCode.toString(), quotaId, metric, v("quotaValue")?.toLongOrNull(),
            (dims?.get("model") as? JsonPrimitive)?.contentOrNull, retry, message)
    }

    private val RATE_CODES = setOf("quota_exceeded", "rate_limit_exceeded", "too_many_requests")

    fun redact(s: String) = s.replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[clave oculta]")

    /** Mensaje para el usuario: qué tarea, qué modelo, qué cuota y qué puede hacer. */
    fun describe(q: QuotaInfo, task: AiModels.Task, model: String, nowMs: Long, localTime: (Long) -> String): String {
        val who = "${task.label} · $model"
        val what = when (q.scope) {
            QuotaInfo.Scope.DAY -> "se alcanzó el límite diario de solicitudes" + (q.limit?.let { " ($it al día)" } ?: "") +
                ". Se reinicia a medianoche del Pacífico (${localTime(nextPacificMidnight(nowMs))} en tu hora)."
            QuotaInfo.Scope.MINUTE -> "se superó el límite de solicitudes por minuto" + (q.limit?.let { " ($it/min)" } ?: "") +
                ". Basta con esperar " + (q.retryAfterSec?.let { "%.0f s".format(it) } ?: "un minuto") + "."
            QuotaInfo.Scope.TOKENS -> "se superó el límite de tokens por minuto" + (q.limit?.let { " ($it/min)" } ?: "") + ". Basta con esperar un minuto."
            QuotaInfo.Scope.UNKNOWN -> "Google respondió «cuota agotada» sin decir cuál. Se espera un minuto antes de volver a intentarlo con este modelo."
            QuotaInfo.Scope.PAYMENT -> "Google pide un pago (402). La app nunca paga ni recarga crédito: usa un proyecto sin facturación o un modelo local."
            QuotaInfo.Scope.FREE_TIER_BLOCKED -> "tu proyecto no tiene acceso al nivel gratuito (403). Crear otra clave en el mismo proyecto no lo soluciona."
        }
        return "$who: $what Lo ya generado se conserva. No se cambia de modelo ni se activa ningún pago sin tu autorización." +
            (q.detail().takeIf { it.isNotBlank() }?.let { " [$it]" } ?: "")
    }
}
