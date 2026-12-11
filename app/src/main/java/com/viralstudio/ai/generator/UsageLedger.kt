package com.viralstudio.ai.generator

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Qué video y qué etapa se están produciendo ahora (lo fija la fábrica o la pantalla), para que
 * cada solicitud a un modelo quede registrada con su contexto. La producción es secuencial.
 */
object UsageScope {
    @Volatile var video: String = "—"
    @Volatile var stage: String = "—"

    inline fun <T> with(video: String, stage: String, block: () -> T): T {
        val pv = this.video; val ps = this.stage
        this.video = video; this.stage = stage
        try { return block() } finally { this.video = pv; this.stage = ps }
    }
}

/**
 * Registro de uso y disponibilidad de los modelos en línea. Puro (sin Android).
 *
 *  - Cada solicitud queda anotada con modelo, tarea, etapa, video, resultado y duración.
 *  - Cuando un modelo responde 429 se guarda QUÉ cuota se alcanzó y hasta cuándo: así la app no
 *    vuelve a gastar solicitudes que fallarían (p. ej. Flash TTS agotado hasta medianoche del
 *    Pacífico) y puede ofrecer otro modelo gratuito, que el usuario elige.
 *  - La API no informa la cuota restante: los contadores son locales y prudentes.
 */
class UsageLedger(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {

    @Serializable
    data class Entry(
        val at: Long, val day: String, val task: String, val model: String, val stage: String, val video: String,
        /** ok | cuota | error | red | credencial | cache | omitida */
        val outcome: String, val ms: Long = 0, val detail: String = "",
        /** Código HTTP de la respuesta (null = no hubo respuesta). */
        val http: Int? = null,
        /** Tokens que informó el servicio (null = no los informó). */
        val promptTokens: Int? = null, val outputTokens: Int? = null, val thoughtTokens: Int? = null,
    )

    /** Tokens de una respuesta, tal como los informa el servicio. */
    data class Tokens(val prompt: Int?, val output: Int?, val thought: Int?) {
        val any get() = prompt != null || output != null || thought != null
    }

    @Serializable
    data class ModelState(
        val model: String,
        val until: Long = 0,
        /** QuotaInfo.Scope.name de la última cuota alcanzada. */
        val scope: String? = null,
        val reason: String = "",
        /** Límite diario que anotó el usuario (de AI Studio › Rate limit); null = sin límite local. */
        val userDailyLimit: Int? = null,
        /** Hora de la última cuota alcanzada (también cuando su tipo es desconocido). */
        val since: Long = 0,
        /** true = la hora [until] la estimó la app; false = la indicó Google (RetryInfo / Retry-After). */
        val estimated: Boolean = true,
        /** Diagnóstico completo del último error (sin clave), para copiarlo. */
        val diagnostic: String = "",
        /** Última prueba de disponibilidad: hora, resultado y detalle. */
        val probeAt: Long = 0, val probeOk: Boolean? = null, val probeDetail: String = "",
    )

    sealed class Status(val label: String) {
        object Local : Status("En el teléfono · sin cuota")
        class Available(val today: Int, val limit: Int?) : Status("Disponible · ${today}${limit?.let { "/$it" } ?: ""} solicitudes hoy")
        class Waiting(val until: Long, val estimated: Boolean, label: String) : Status(label)
        class Exhausted(val until: Long, val estimated: Boolean, label: String) : Status(label)
        /** 429 sin cuota identificada ni hora: no se gastan más solicitudes hasta probar o el día siguiente. */
        class Unknown(val since: Long, label: String) : Status(label)
        class Blocked(reason: String) : Status(reason)
        val usable get() = this is Local || this is Available
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stateFile get() = File(dir, "modelos.json")
    private val logFile get() = File(dir, "solicitudes.jsonl")

    init { dir.mkdirs() }

    private fun states(): MutableMap<String, ModelState> = synchronized(LOCK) {
        runCatching { json.decodeFromString(ListSerializer(ModelState.serializer()), stateFile.readText()) }.getOrDefault(emptyList())
            .associateBy { it.model }.toMutableMap()
    }

    private fun save(m: Map<String, ModelState>) = synchronized(LOCK) {
        val tmp = File(dir, "modelos.json.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(ModelState.serializer()), m.values.toList()))
        if (!tmp.renameTo(stateFile)) { stateFile.delete(); tmp.renameTo(stateFile) }
    }

    fun state(model: String): ModelState = states()[model] ?: ModelState(model)

    fun record(task: AiModels.Task, model: String, outcome: String, ms: Long = 0, detail: String = "",
               stage: String = UsageScope.stage, video: String = UsageScope.video, http: Int? = null, tokens: Tokens? = null) = synchronized(LOCK) {
        val now = clock()
        val e = Entry(now, QuotaError.pacificDay(now), task.name, model, stage, video, outcome, ms, QuotaError.redact(detail).take(300),
            http, tokens?.prompt, tokens?.output, tokens?.thought)
        logFile.appendText(json.encodeToString(Entry.serializer(), e) + "\n")
        if (logFile.length() > MAX_LOG_BYTES) {
            val keep = logFile.readLines().takeLast(KEEP_LINES)
            logFile.writeText(keep.joinToString("\n", postfix = "\n"))
        }
        if (outcome == "ok") {
            // una respuesta correcta levanta una espera corta (no la diaria: puede ser otra cuota)
            val m = states(); val s = m[model]
            if (s != null && s.scope != null && s.scope != QuotaInfo.Scope.DAY.name) { m[model] = s.copy(until = 0, scope = null, reason = ""); save(m) }
        }
    }

    /** Guarda la cuota alcanzada por [model] (y hasta cuándo evitarlo). */
    fun markQuota(model: String, q: QuotaInfo, message: String, diagnostic: String = "") = synchronized(LOCK) {
        val m = states()
        val now = clock()
        val r = q.recovery(now)
        // Sin hora: un bloqueo (pago, nivel gratuito) dura hasta que el usuario lo revise; un
        // límite desconocido no tiene «hasta»: se guarda desde cuándo ([since]).
        val until = r.atMs ?: if (q.blocking) Long.MAX_VALUE else 0L
        m[model] = (m[model] ?: ModelState(model)).copy(until = until, scope = q.scope.name, reason = message, since = now,
            estimated = !r.confirmed, diagnostic = QuotaError.redact(diagnostic).take(8000))
        save(m)
    }

    /** Guarda el diagnóstico del último error (aunque no sea de cuota). */
    fun setDiagnostic(model: String, diagnostic: String) = synchronized(LOCK) {
        val m = states(); m[model] = (m[model] ?: ModelState(model)).copy(diagnostic = QuotaError.redact(diagnostic).take(8000)); save(m)
    }

    /** Resultado de una prueba de disponibilidad explícita. Un éxito levanta cualquier espera (incluso diaria). */
    fun markProbe(model: String, ok: Boolean, detail: String) = synchronized(LOCK) {
        val m = states(); val s = m[model] ?: ModelState(model)
        m[model] = if (ok) s.copy(until = 0, scope = null, reason = "", probeAt = clock(), probeOk = true, probeDetail = detail)
        else s.copy(probeAt = clock(), probeOk = false, probeDetail = detail)
        save(m)
    }

    /** El usuario indica que el modelo vuelve a estar disponible (p. ej. tras revisar AI Studio). */
    fun clear(model: String) = synchronized(LOCK) {
        val m = states(); m[model]?.let { m[model] = it.copy(until = 0, scope = null, reason = ""); save(m) }
    }

    fun setUserLimit(model: String, limit: Int?) = synchronized(LOCK) {
        val m = states(); m[model] = (m[model] ?: ModelState(model)).copy(userDailyLimit = limit?.coerceIn(1, 100_000)); save(m)
    }

    fun entries(): List<Entry> = synchronized(LOCK) {
        if (!logFile.isFile) emptyList() else logFile.readLines().mapNotNull { l -> runCatching { json.decodeFromString(Entry.serializer(), l) }.getOrNull() }
    }

    /** Solicitudes reales (llegaron al servicio) de [model] en el día de cuota actual. */
    fun today(model: String): Int {
        val d = QuotaError.pacificDay(clock())
        return entries().count { it.model == model && it.day == d && it.outcome in SENT }
    }

    fun status(model: String, localTime: (Long) -> String = { it.toString() }): Status {
        if (AiModels.of(model)?.remote == false) return Status.Local
        val s = state(model)
        val now = clock()
        val scope = s.scope?.let { runCatching { QuotaInfo.Scope.valueOf(it) }.getOrNull() }
        fun at(t: Long) = (if (s.estimated) "estimado hacia las " else "Google indica las ") + localTime(t)
        if (scope == QuotaInfo.Scope.UNKNOWN && s.until <= now && QuotaError.pacificDay(s.since) == QuotaError.pacificDay(now))
            return Status.Unknown(s.since, "Límite desconocido desde las ${localTime(s.since)} · Google no indicó la cuota ni cuándo reintentar")
        if (s.until > now) {
            return when (scope) {
                QuotaInfo.Scope.DAY -> Status.Exhausted(s.until, s.estimated, "Límite diario alcanzado · disponible ${at(s.until)}")
                QuotaInfo.Scope.PAYMENT, QuotaInfo.Scope.FREE_TIER_BLOCKED -> Status.Blocked("Bloqueado: ${scope.label}")
                QuotaInfo.Scope.TOKENS -> Status.Waiting(s.until, s.estimated, "Límite de tokens por minuto · disponible ${at(s.until)}")
                QuotaInfo.Scope.MINUTE -> Status.Waiting(s.until, s.estimated, "Límite por minuto · disponible ${at(s.until)}")
                else -> Status.Waiting(s.until, s.estimated, "Cuota no identificada · Google indica reintentar a las ${localTime(s.until)}")
            }
        }
        val n = today(model)
        val lim = s.userDailyLimit
        if (lim != null && n >= lim) return Status.Exhausted(QuotaError.nextPacificMidnight(now), true, "Alcanzó tu límite anotado ($n/$lim) · se reinicia a las ${localTime(QuotaError.nextPacificMidnight(now))}")
        return Status.Available(n, lim)
    }

    /** Resumen por día, modelo, etapa y video (para el diagnóstico). */
    fun summary(days: Int = 3): String = buildString {
        val all = entries()
        val recentDays = all.map { it.day }.distinct().sorted().takeLast(days)
        appendLine("Solicitudes a modelos en línea (día de cuota = fecha del Pacífico):")
        if (all.isEmpty()) appendLine("  (ninguna registrada)")
        for (d in recentDays) {
            val es = all.filter { it.day == d }
            appendLine("  $d")
            es.groupBy { it.model }.forEach { (m, l) ->
                val c = l.groupingBy { it.outcome }.eachCount()
                appendLine("    $m (${AiModels.of(m)?.task?.label ?: "?"}): enviadas ${l.count { it.outcome in SENT }} · exitosas ${l.count { it.outcome == "ok" }} · " +
                    "fallidas ${l.count { it.outcome in FAILED }} · " + c.entries.joinToString(" · ") { "${it.key} ${it.value}" })
                tokenLine(l)?.let { appendLine("      tokens: $it") }
                l.groupBy { it.stage }.forEach { (st, ls) -> appendLine("      etapa «$st»: ${ls.size} (videos: ${ls.map { it.video }.distinct().joinToString()})") }
            }
        }
        val st = states().values.filter { it.until > clock() || it.userDailyLimit != null || it.scope != null }
        if (st.isNotEmpty()) {
            appendLine("Estado de cuotas:")
            st.forEach { appendLine("  ${it.model}: ${it.scope ?: "—"} hasta ${it.until.takeIf { u -> u in 1 until Long.MAX_VALUE } ?: "—"} · límite anotado ${it.userDailyLimit ?: "—"} · ${it.reason.take(200)}") }
        }
        val last = all.filter { it.outcome != "ok" && it.outcome != "cache" }.takeLast(8)
        if (last.isNotEmpty()) {
            appendLine("Últimos fallos:")
            last.forEach { appendLine("  ${it.day} ${it.model} «${it.stage}» video ${it.video}: ${it.outcome} ${it.detail.take(160)}") }
        }
    }

    /** Totales de un día para un modelo (para la tarjeta de modelos). */
    data class DayStats(val sent: Int, val ok: Int, val failed: Int, val skipped: Int, val prompt: Int?, val output: Int?, val thought: Int?)

    fun dayStats(model: String): DayStats {
        val d = QuotaError.pacificDay(clock())
        val l = entries().filter { it.model == model && it.day == d }
        fun sum(f: (Entry) -> Int?) = l.mapNotNull(f).takeIf { it.isNotEmpty() }?.sum()
        return DayStats(l.count { it.outcome in SENT }, l.count { it.outcome == "ok" }, l.count { it.outcome in FAILED }, l.count { it.outcome == "omitida" },
            sum { it.promptTokens }, sum { it.outputTokens }, sum { it.thoughtTokens })
    }

    private fun tokenLine(l: List<Entry>): String? {
        val withT = l.filter { it.promptTokens != null || it.outputTokens != null }
        if (withT.isEmpty()) return null
        return "entrada ${withT.sumOf { it.promptTokens ?: 0 }} · salida ${withT.sumOf { it.outputTokens ?: 0 }}" +
            (withT.mapNotNull { it.thoughtTokens }.takeIf { it.isNotEmpty() }?.let { " · razonamiento ${it.sum()}" } ?: "") +
            " (en ${withT.size} de ${l.count { it.outcome == "ok" }} respuestas correctas el servicio informó tokens)"
    }

    companion object {
        private val LOCK = Any()
        /** Llegaron al servicio y fallaron. */
        val FAILED = setOf("cuota", "error")

        /**
         * Tokens que informa la respuesta: `usageMetadata` (generateContent) o `usage` (Interactions).
         * Se buscan con expresiones regulares para no decodificar respuestas de audio de varios MB.
         */
        fun tokensOf(body: String): Tokens? {
            fun n(vararg keys: String): Int? = keys.firstNotNullOfOrNull { k -> Regex("\"$k\"\\s*:\\s*(\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull() }
            val t = Tokens(n("promptTokenCount", "input_tokens", "total_input_tokens"), n("candidatesTokenCount", "output_tokens", "total_output_tokens"),
                n("thoughtsTokenCount", "reasoning_tokens", "total_reasoning_tokens"))
            return t.takeIf { it.any }
        }
        /** Resultados que sí llegaron al servicio (cuentan para la cuota). */
        val SENT = setOf("ok", "cuota", "error")
        private const val MAX_LOG_BYTES = 512 * 1024L
        private const val KEEP_LINES = 2000
    }
}
