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
 * Qué cuota concreta se alcanzó, interpretando la respuesta COMPLETA de error de Gemini. Puro (JVM).
 *
 * Formatos:
 *  - `generateContent` (texto): formato estándar de Google, `{"error": {"code": 429,
 *    "status": "RESOURCE_EXHAUSTED", "message": …, "details": [
 *      {"@type": "…google.rpc.QuotaFailure", "violations": [{"quotaMetric", "quotaId", "quotaDimensions", "quotaValue", "subject", "description"}]},
 *      {"@type": "…google.rpc.RetryInfo", "retryDelay": "37s"},
 *      {"@type": "…google.rpc.ErrorInfo", "reason", "domain", "metadata"},
 *      {"@type": "…google.rpc.Help", "links": [{"description", "url"}]}]}}`.
 *  - Interactions API (voz): `{"error": {"code": "quota_exceeded" | "rate_limit_exceeded" | "too_many_requests", "message": …}}`.
 * Además se leen las cabeceras HTTP (`Retry-After` y cualquier `x-ratelimit-*`).
 *
 * Regla: lo que Google no dice no se inventa. Sin QuotaFailure ni un código de servicio que la
 * nombre, la cuota es DESCONOCIDA, y una hora de recuperación sólo es «confirmada» si viene en
 * RetryInfo o en Retry-After; cualquier otra hora es una estimación y se presenta como tal.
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
    /** Espera que indica el servicio (RetryInfo o, si no, Retry-After). null = no lo indicó. */
    val retryAfterSec: Double?,
    val message: String,
    val httpCode: Int = 429,
    val status: String? = null,
    /** TODAS las infracciones de QuotaFailure (puede haber varias cuotas a la vez). */
    val violations: List<Violation> = emptyList(),
    /** De dónde sale la espera: RetryInfo, cabecera Retry-After, o ninguna. */
    val retrySource: RetrySource = if (retryAfterSec != null) RetrySource.RETRY_INFO else RetrySource.NONE,
    /** De dónde sale el tipo de cuota. */
    val scopeSource: ScopeSource = ScopeSource.NONE,
    val errorReason: String? = null,
    val errorDomain: String? = null,
    val errorMetadata: Map<String, String> = emptyMap(),
    val help: List<Pair<String, String>> = emptyList(),
    /** Cabeceras útiles de la respuesta (nunca de la petición, que llevaría la clave). */
    val headers: Map<String, String> = emptyMap(),
    /** Cuerpo de la respuesta, sin claves y recortado. */
    val rawBody: String = "",
) {
    data class Violation(val quotaId: String?, val metric: String?, val value: Long?, val dimensions: Map<String, String>,
                         val subject: String? = null, val description: String? = null) {
        fun text() = listOfNotNull(quotaId?.let { "quotaId=$it" }, metric?.let { "métrica=$it" }, value?.let { "límite=$it" },
            dimensions.takeIf { it.isNotEmpty() }?.let { d -> "dimensiones=" + d.entries.joinToString(",") { "${it.key}:${it.value}" } },
            subject?.let { "sujeto=$it" }, description?.let { "«$it»" }).joinToString(" · ")
    }

    enum class Scope(val label: String) {
        DAY("límite diario de solicitudes"),
        MINUTE("límite de solicitudes por minuto"),
        TOKENS("límite de tokens por minuto"),
        UNKNOWN("límite desconocido (Google no indicó qué cuota)"),
        /** 402: crédito prepago agotado. No se reintenta y nunca se recarga solo. */
        PAYMENT("pago requerido"),
        /** 403: el proyecto no tiene acceso al nivel gratuito. */
        FREE_TIER_BLOCKED("nivel gratuito no disponible para el proyecto"),
    }

    enum class RetrySource(val label: String) {
        RETRY_INFO("indicada por Google (RetryInfo)"),
        RETRY_AFTER("indicada por Google (cabecera Retry-After)"),
        NONE("Google no indicó cuándo reintentar"),
    }

    enum class ScopeSource(val label: String) {
        QUOTA_FAILURE("QuotaFailure de Google"),
        SERVICE_CODE("código de error del servicio"),
        MESSAGE_TEXT("sólo el texto del mensaje (indicio, no confirmación)"),
        NONE("Google no identificó la cuota"),
    }

    /** Cuándo vuelve a estar disponible y si eso lo dijo Google o es una estimación de la app. */
    data class Recovery(val atMs: Long?, val confirmed: Boolean, val basis: String)

    val transient get() = scope == Scope.MINUTE || scope == Scope.TOKENS
    val blocking get() = scope == Scope.PAYMENT || scope == Scope.FREE_TIER_BLOCKED
    val identified get() = scope != Scope.UNKNOWN

    fun recovery(nowMs: Long): Recovery {
        if (blocking) return Recovery(null, false, if (limit == 0L) "no se recupera esperando: el límite gratuito de este modelo es 0" else "no se recupera esperando")
        if (retryAfterSec != null) return Recovery(nowMs + (retryAfterSec * 1000).toLong().coerceAtLeast(1_000), true, retrySource.label)
        return when (scope) {
            Scope.DAY -> Recovery(QuotaError.nextPacificMidnight(nowMs), false,
                "estimación: las cuotas diarias se reinician a medianoche del Pacífico según la documentación; Google no lo indicó en esta respuesta")
            Scope.MINUTE, Scope.TOKENS -> Recovery(nowMs + 60_000, false, "estimación: ventana de un minuto; Google no indicó la espera")
            Scope.UNKNOWN -> Recovery(null, false, "desconocida: Google no indicó la cuota ni la espera")
            Scope.PAYMENT, Scope.FREE_TIER_BLOCKED -> Recovery(null, false, "no se recupera esperando")
        }
    }

    /** Hasta cuándo no conviene volver a llamar al modelo (ms); null = no hay hora (desconocida o bloqueo). */
    fun untilMs(nowMs: Long): Long? = recovery(nowMs).atMs

    /** Detalle técnico corto para el registro. */
    fun detail(): String = listOfNotNull(
        "HTTP $httpCode", code, quotaId?.let { "quotaId=$it" }, metric?.let { "métrica=$it" }, limit?.let { "límite=$it" },
        model?.let { "modelo=$it" }, retryAfterSec?.let { "reintentar en %.0f s (%s)".format(it, retrySource.name) },
        violations.size.takeIf { it > 1 }?.let { "$it infracciones" },
    ).joinToString(" · ")

    /** Diagnóstico completo y copiable. Nunca contiene la clave (ver [QuotaError.redact]). */
    fun diagnostic(task: String, requestedModel: String, atMs: Long, localTime: (Long) -> String): String = QuotaError.redact(buildString {
        appendLine("Diagnóstico de Gemini · ${localTime(atMs)} (día de cuota del Pacífico ${QuotaError.pacificDay(atMs)})")
        appendLine("Tarea: $task · modelo pedido: $requestedModel")
        appendLine("HTTP $httpCode · status ${status ?: "—"} · código ${code ?: "—"}")
        appendLine("Mensaje: $message")
        appendLine("Clasificación: ${scope.label} · fuente: ${scopeSource.label}")
        val r = recovery(atMs)
        appendLine("Recuperación: " + (r.atMs?.let { localTime(it) + if (r.confirmed) " (confirmada)" else " (ESTIMADA)" } ?: "sin hora") + " · ${r.basis}")
        appendLine("QuotaFailure: " + if (violations.isEmpty()) "no viene en la respuesta" else "${violations.size} infracción(es)")
        violations.forEachIndexed { i, v -> appendLine("  ${i + 1}. ${v.text()}") }
        appendLine("RetryInfo: " + (if (retrySource == RetrySource.RETRY_INFO) "%.1f s".format(retryAfterSec) else "no viene en la respuesta"))
        appendLine("ErrorInfo: " + (errorReason?.let { "reason=$it · domain=${errorDomain ?: "—"}" + errorMetadata.entries.joinToString("") { " · ${it.key}=${it.value}" } } ?: "no viene en la respuesta"))
        if (help.isNotEmpty()) appendLine("Ayuda: " + help.joinToString(" · ") { "${it.first} ${it.second}" })
        appendLine("Cabeceras: " + (headers.entries.joinToString(" · ") { "${it.key}: ${it.value}" }.ifEmpty { "ninguna relevante" }))
        appendLine("Cuerpo de la respuesta:")
        append(rawBody.ifBlank { "(vacío)" })
    })
}

object QuotaError {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")

    /** Cabeceras que se conservan para el diagnóstico (en minúsculas). Nunca cookies ni autorización. */
    private val HEADER_KEEP = listOf("retry-after", "date", "server", "content-type", "x-request-id", "x-goog-request-id", "alt-svc")
    private val HEADER_DROP = listOf("cookie", "authorization", "api-key", "x-goog-api-key", "token")

    fun usefulHeaders(all: Map<String, String>): Map<String, String> = all.entries
        .filter { (k, _) -> val l = k.lowercase(); HEADER_DROP.none { it in l } && (l in HEADER_KEEP || l.startsWith("x-ratelimit") || l.startsWith("x-goog-quota") || l.startsWith("ratelimit")) }
        .associate { it.key.lowercase() to redact(it.value).take(200) }
        .toSortedMap()

    /** Próxima medianoche del Pacífico (cuando se reinician las cuotas diarias), en ms. */
    fun nextPacificMidnight(nowMs: Long): Long {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), PACIFIC)
        return now.toLocalDate().plusDays(1).atStartOfDay(PACIFIC).toInstant().toEpochMilli()
    }

    /** Día de cuota (fecha del Pacífico) para los contadores diarios. */
    fun pacificDay(nowMs: Long): String = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), PACIFIC).toLocalDate().toString()

    /** "37s", "1.5s", "2m" … → segundos. */
    private fun duration(s: String?): Double? {
        val t = s?.trim() ?: return null
        return when {
            t.endsWith("ms") -> t.removeSuffix("ms").toDoubleOrNull()?.div(1000)
            t.endsWith("s") -> t.removeSuffix("s").toDoubleOrNull()
            t.endsWith("m") -> t.removeSuffix("m").toDoubleOrNull()?.times(60)
            else -> t.toDoubleOrNull()
        }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    /**
     * null si el error no tiene que ver con cuotas ni pagos. [headers] son las cabeceras de la
     * RESPUESTA; [retryAfterHeader] se mantiene por compatibilidad.
     */
    fun parse(httpCode: Int, body: String, retryAfterHeader: String? = null, headers: Map<String, String> = emptyMap()): QuotaInfo? {
        val err = runCatching { json.parseToJsonElement(body).jsonObject["error"] as? JsonObject }.getOrNull()
        val codeEl = err?.get("code") as? JsonPrimitive
        val codeStr = codeEl?.contentOrNull?.takeIf { it.toIntOrNull() == null }
        val status = err?.str("status")
        val message = (err?.str("message") ?: body.take(300)).let(::redact)
        val details = (err?.get("details") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        fun typed(suffix: String) = details.filter { it.str("@type")?.endsWith(suffix) == true }

        val violations = typed("QuotaFailure").flatMap { (it["violations"] as? JsonArray).orEmpty() }.mapNotNull { it as? JsonObject }.map { v ->
            val dims = (v["quotaDimensions"] as? JsonObject)?.entries?.associate { it.key to ((it.value as? JsonPrimitive)?.contentOrNull ?: it.value.toString()) }.orEmpty()
            QuotaInfo.Violation(v.str("quotaId"), v.str("quotaMetric"), v.str("quotaValue")?.toLongOrNull(), dims, v.str("subject"), v.str("description")?.let(::redact))
        }
        val retryInfo = typed("RetryInfo").firstNotNullOfOrNull { duration(it.str("retryDelay")) }
        val headerMap = usefulHeaders(headers + listOfNotNull(retryAfterHeader?.let { "Retry-After" to it }))
        val retryHeader = headerMap["retry-after"]?.let { duration(it) }
        val errorInfo = typed("ErrorInfo").firstOrNull()
        val help = typed("Help").flatMap { (it["links"] as? JsonArray).orEmpty() }.mapNotNull { it as? JsonObject }
            .map { (it.str("description") ?: "") to (it.str("url") ?: "") }

        // Tipo de cuota: primero lo que dice QuotaFailure (la más restrictiva si hay varias).
        fun scopeOf(id: String?, metric: String?): QuotaInfo.Scope? {
            val s = listOfNotNull(id, metric).joinToString(" ").lowercase()
            return when {
                s.isBlank() -> null
                "perday" in s || "per_day" in s || "daily" in s -> QuotaInfo.Scope.DAY
                "token" in s -> QuotaInfo.Scope.TOKENS
                "perminute" in s || "per_minute" in s -> QuotaInfo.Scope.MINUTE
                else -> null
            }
        }
        val fromFailure = violations.mapNotNull { scopeOf(it.quotaId, it.metric) }.minByOrNull { listOf(QuotaInfo.Scope.DAY, QuotaInfo.Scope.TOKENS, QuotaInfo.Scope.MINUTE).indexOf(it) }
        val reason = errorInfo?.str("reason")
        val text = listOfNotNull(message, reason).joinToString(" ").lowercase()

        val isQuota = httpCode == 429 || status == "RESOURCE_EXHAUSTED" || codeStr in RATE_CODES
        // Límite 0: Google no da cuota gratuita de ese modelo al proyecto. No se "gastó": nunca la hubo.
        val zero = violations.firstOrNull { it.value == 0L }
        val (scope, source) = when {
            httpCode == 402 || codeStr == "payment_required" -> QuotaInfo.Scope.PAYMENT to QuotaInfo.ScopeSource.SERVICE_CODE
            httpCode == 403 && ("free_tier" in text || "free tier" in text) -> QuotaInfo.Scope.FREE_TIER_BLOCKED to QuotaInfo.ScopeSource.MESSAGE_TEXT
            !isQuota -> return null
            zero != null -> QuotaInfo.Scope.FREE_TIER_BLOCKED to QuotaInfo.ScopeSource.QUOTA_FAILURE
            fromFailure != null -> fromFailure to QuotaInfo.ScopeSource.QUOTA_FAILURE
            codeStr == "quota_exceeded" -> QuotaInfo.Scope.DAY to QuotaInfo.ScopeSource.SERVICE_CODE
            codeStr == "rate_limit_exceeded" || codeStr == "too_many_requests" -> QuotaInfo.Scope.MINUTE to QuotaInfo.ScopeSource.SERVICE_CODE
            "per day" in text || "perday" in text -> QuotaInfo.Scope.DAY to QuotaInfo.ScopeSource.MESSAGE_TEXT
            "tokens per minute" in text -> QuotaInfo.Scope.TOKENS to QuotaInfo.ScopeSource.MESSAGE_TEXT
            "per minute" in text || "perminute" in text -> QuotaInfo.Scope.MINUTE to QuotaInfo.ScopeSource.MESSAGE_TEXT
            else -> QuotaInfo.Scope.UNKNOWN to QuotaInfo.ScopeSource.NONE
        }
        val main = zero ?: violations.firstOrNull { scopeOf(it.quotaId, it.metric) == scope } ?: violations.firstOrNull()
        val retry = retryInfo ?: retryHeader
        return QuotaInfo(
            scope, codeStr ?: status ?: httpCode.toString(), main?.quotaId, main?.metric, main?.value, main?.dimensions?.get("model"), retry, message,
            httpCode = httpCode, status = status, violations = violations,
            retrySource = when { retryInfo != null -> QuotaInfo.RetrySource.RETRY_INFO; retryHeader != null -> QuotaInfo.RetrySource.RETRY_AFTER; else -> QuotaInfo.RetrySource.NONE },
            scopeSource = source, errorReason = reason, errorDomain = errorInfo?.str("domain"),
            errorMetadata = (errorInfo?.get("metadata") as? JsonObject)?.entries?.associate { it.key to redact((it.value as? JsonPrimitive)?.contentOrNull ?: it.value.toString()) }.orEmpty(),
            help = help, headers = headerMap, rawBody = redact(body).take(4000),
        )
    }

    private val RATE_CODES = setOf("quota_exceeded", "rate_limit_exceeded", "too_many_requests")

    /** Oculta claves de Google y tokens Bearer en cualquier texto. */
    fun redact(s: String) = s
        .replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[clave oculta]")
        .replace(Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{8,}"), "$1[token oculto]")
        .replace(Regex("(?i)([?&]key=)[^&\\s\"]+"), "$1[clave oculta]")

    /**
     * Mensaje CORTO para el usuario (una o dos frases): qué modelo, qué cuota y cuándo, diciendo si
     * la hora es confirmada o estimada. Los detalles técnicos van en [QuotaInfo.diagnostic].
     */
    fun describe(q: QuotaInfo, task: AiModels.Task, model: String, nowMs: Long, localTime: (Long) -> String): String {
        val r = q.recovery(nowMs)
        val whenText = r.atMs?.let { (if (r.confirmed) "Google indica reintentar a las " else "Estimación: disponible hacia las ") + localTime(it) + "." }
        val what = when (q.scope) {
            QuotaInfo.Scope.DAY -> "límite diario alcanzado" + (q.limit?.let { " ($it al día)" } ?: "") + "."
            QuotaInfo.Scope.MINUTE -> "límite por minuto superado" + (q.limit?.let { " ($it/min)" } ?: "") + "."
            QuotaInfo.Scope.TOKENS -> "límite de tokens por minuto superado" + (q.limit?.let { " ($it/min)" } ?: "") + "."
            QuotaInfo.Scope.UNKNOWN -> "Google respondió ${q.status ?: q.code ?: "429"} sin indicar qué cuota se agotó ni cuándo reintentar. No se sabe si es por minuto, diaria o de tokens."
            QuotaInfo.Scope.PAYMENT -> "Google pide un pago (402). La app nunca paga ni recarga crédito."
            QuotaInfo.Scope.FREE_TIER_BLOCKED -> if (q.limit == 0L)
                "Google asigna 0 solicitudes gratuitas a este modelo en tu proyecto (límite 0). No es que lo hayas gastado: este modelo no está incluido en tu nivel gratuito. Esperar no lo soluciona; elige otro modelo."
            else "tu proyecto no tiene acceso al nivel gratuito (403)."
        }
        val suffix = if (q.scopeSource == QuotaInfo.ScopeSource.MESSAGE_TEXT) " (deducido del texto del mensaje)" else ""
        return "${task.label} · ${AiModels.label(model)}: $what$suffix" + (whenText?.let { " $it" } ?: "")
    }
}
