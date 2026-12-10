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
    )

    @Serializable
    data class ModelState(
        val model: String,
        val until: Long = 0,
        /** QuotaInfo.Scope.name de la última cuota alcanzada. */
        val scope: String? = null,
        val reason: String = "",
        /** Límite diario que anotó el usuario (de AI Studio › Rate limit); null = sin límite local. */
        val userDailyLimit: Int? = null,
    )

    sealed class Status(val label: String) {
        object Local : Status("En el teléfono · sin cuota")
        class Available(val today: Int, val limit: Int?) : Status("Disponible · ${today}${limit?.let { "/$it" } ?: ""} solicitudes hoy")
        class Waiting(val until: Long, label: String) : Status(label)
        class Exhausted(val until: Long, label: String) : Status(label)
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
               stage: String = UsageScope.stage, video: String = UsageScope.video) = synchronized(LOCK) {
        val now = clock()
        val e = Entry(now, QuotaError.pacificDay(now), task.name, model, stage, video, outcome, ms, QuotaError.redact(detail).take(300))
        logFile.appendText(json.encodeToString(Entry.serializer(), e) + "\n")
        if (logFile.length() > MAX_LOG_BYTES) {
            val keep = logFile.readLines().takeLast(KEEP_LINES)
            logFile.writeText(keep.joinToString("\n", postfix = "\n"))
        }
        if (outcome == "ok") {
            // una respuesta correcta levanta una espera corta (no la diaria: puede ser otra cuota)
            val m = states(); val s = m[model]
            if (s != null && s.until > 0 && s.scope != QuotaInfo.Scope.DAY.name) { m[model] = s.copy(until = 0, scope = null, reason = ""); save(m) }
        }
    }

    /** Guarda la cuota alcanzada por [model] (y hasta cuándo evitarlo). */
    fun markQuota(model: String, q: QuotaInfo, message: String) = synchronized(LOCK) {
        val m = states()
        val until = q.untilMs(clock()) ?: Long.MAX_VALUE
        m[model] = (m[model] ?: ModelState(model)).copy(until = until, scope = q.scope.name, reason = message)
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
        if (s.until > now) {
            val scope = s.scope?.let { runCatching { QuotaInfo.Scope.valueOf(it) }.getOrNull() }
            return when (scope) {
                QuotaInfo.Scope.DAY -> Status.Exhausted(s.until, "Límite diario alcanzado · disponible a las ${localTime(s.until)}")
                QuotaInfo.Scope.PAYMENT, QuotaInfo.Scope.FREE_TIER_BLOCKED -> Status.Blocked("Bloqueado: ${scope.label}")
                else -> Status.Waiting(s.until, "En espera por límite por minuto · hasta las ${localTime(s.until)}")
            }
        }
        val n = today(model)
        val lim = s.userDailyLimit
        if (lim != null && n >= lim) return Status.Exhausted(QuotaError.nextPacificMidnight(now), "Alcanzó tu límite anotado ($n/$lim) · se reinicia a las ${localTime(QuotaError.nextPacificMidnight(now))}")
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
                appendLine("    $m (${AiModels.of(m)?.task?.label ?: "?"}): enviadas ${l.count { it.outcome in SENT }} · " + c.entries.joinToString(" · ") { "${it.key} ${it.value}" })
                l.groupBy { it.stage }.forEach { (st, ls) -> appendLine("      etapa «$st»: ${ls.size} (videos: ${ls.map { it.video }.distinct().joinToString()})") }
            }
        }
        val st = states().values.filter { it.until > clock() || it.userDailyLimit != null }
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

    companion object {
        private val LOCK = Any()
        /** Resultados que sí llegaron al servicio (cuentan para la cuota). */
        val SENT = setOf("ok", "cuota", "error")
        private const val MAX_LOG_BYTES = 512 * 1024L
        private const val KEEP_LINES = 2000
    }
}
