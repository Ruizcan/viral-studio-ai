package com.viralstudio.ai.factory

import com.viralstudio.ai.narrative.VoiceSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Lo que el usuario elige en la pantalla Fábrica. */
@Serializable
data class FactoryRequest(
    /** narrativo | medico */
    val kind: String,
    /** Ideas escritas por el usuario (una por video; si hay menos que [count] se reparten). */
    val ideas: List<String> = emptyList(),
    /** true = la IA local propone las ideas (en médico: temas verificados). */
    val autoIdeas: Boolean = false,
    /** Género narrativo o "auto". */
    val genre: String = "auto",
    val seconds: Int = 30,
    val voice: VoiceSpec = VoiceSpec(),
    /** narrativo | medico | ninguno */
    val subtitleStyle: String = "narrativo",
    val subtitleY: Float = 0.72f,
    /** bajo | medio | alto (afecta al render 3D). */
    val quality: String = "medio",
    val count: Int = 1,
    val music: Boolean = true,
    val seed: Int = 1,
    /** Quién escribe el guion: qwen (IA local, sin conexión) | gemini (en línea, con tu autorización). */
    val scriptProvider: String = "qwen",
    /** profesional | autonomo | personalizado (atajo de la pantalla; lo que cuenta es proveedor + voz). */
    val mode: String = "autonomo",
) {
    fun validate(): List<String> {
        val e = ArrayList<String>()
        if (kind !in KINDS) e += "Tipo de video no válido: $kind"
        if (seconds !in DURATIONS) e += "Duración no admitida: $seconds s"
        if (count !in 1..MAX_VIDEOS) e += "Cantidad entre 1 y $MAX_VIDEOS"
        if (!autoIdeas && ideas.none { it.isNotBlank() }) e += "Escribe una idea o activa «Ideas automáticas»."
        if (voice.rate !in 0.5f..2f) e += "Velocidad de voz entre 0,5 y 2"
        if (subtitleStyle !in listOf("narrativo", "medico", "ninguno")) e += "Estilo de subtítulos no válido"
        if (subtitleY !in 0.1f..0.9f) e += "Posición de subtítulos entre 0,1 y 0,9"
        if (scriptProvider !in com.viralstudio.ai.generator.ScriptProvider.IDS) e += "Proveedor de guion no válido: $scriptProvider"
        if (mode !in MODES) e += "Modo no válido: $mode"
        return e
    }

    companion object {
        val KINDS = listOf("narrativo", "medico")
        val DURATIONS = listOf(15, 30, 60, 90)
        val MODES = listOf("profesional", "autonomo", "personalizado")
        const val MAX_VIDEOS = 10
    }
}

@Serializable
data class BatchItem(
    val index: Int,
    var idea: String = "",
    /** pendiente | guion_listo | hecho | error */
    var status: String = PENDING,
    var title: String = "",
    var projectPath: String? = null,
    var script: String = "",
    var warnings: List<String> = emptyList(),
    /** Formato narrativo y tipo de gancho elegidos (para variar la estructura dentro del lote). */
    var format: String = "",
    var hook: String = "",
    /** Estructura de la skill narrativa (para no repetirla dentro del lote). */
    var structure: String = "",
    /** Afirmaciones sin respaldo que bloquean la exportación automática (estado [REVIEW]). */
    var claims: List<String> = emptyList(),
    /** Proveedor que escribió el guion. */
    var provider: String = "",
    var error: String? = null,
    /** Etapa en la que falló (para el diagnóstico y la recuperación). */
    var failedStage: String? = null,
    var outputUri: String? = null,
    var outputName: String? = null,
    var notes: List<String> = emptyList(),
    /** Tiempos medidos (ms): guion, voz, render, audio… y métricas de la IA. */
    var timings: Map<String, Long> = emptyMap(),
    var llm: String? = null,
    var attempts: Int = 0,
    /** Auditoría completa de la IA (prompts, respuestas, tokens, analizador, compilador). */
    var auditPath: String? = null,
    /** Informe de la voz: motor, modelo, voz, tiempos, memoria y formato (sin credenciales). */
    var voiceReport: String = "",
) {
    companion object {
        const val PENDING = "pendiente"
        const val SCRIPTED = "guion_listo"
        const val DONE = "hecho"
        const val ERROR = "error"
        /** Guion compilado pero con afirmaciones sin respaldo: NO se exporta sin aprobación manual. */
        const val REVIEW = "revision"
    }
}

/**
 * Lote persistente. Se guarda en disco tras cada paso, de modo que si la app o el servicio se
 * interrumpen se puede continuar donde quedó: los guiones ya escritos y los videos ya
 * exportados no se repiten.
 */
@Serializable
data class FactoryBatch(
    val id: String,
    val createdAt: Long,
    val request: FactoryRequest,
    val items: List<BatchItem>,
    var ideasSource: String = "",
    var model: String? = null,
    var modelLoadMs: Long? = null,
    /** Memoria medida mientras la IA estaba cargada y generando. */
    var llmMemory: String? = null,
    var finished: Boolean = false,
    /** Motivo por el que los guiones quedaron en pausa (cuota del modelo de guion, credencial…). */
    var scriptPause: String? = null,
    var log: List<String> = emptyList(),
) {
    val done get() = items.count { it.status == BatchItem.DONE }
    val failed get() = items.count { it.status == BatchItem.ERROR }
    val pending get() = items.filter { it.status != BatchItem.DONE }

    /** Prepara un reintento: los videos con error vuelven a la cola (conservando su guion si lo hay). */
    fun resetFailed() {
        items.filter { it.status == BatchItem.ERROR }.forEach {
            it.status = if (it.projectPath != null && File(it.projectPath!!).isFile) BatchItem.SCRIPTED else BatchItem.PENDING
            it.error = null; it.failedStage = null
        }
        finished = false
    }

    fun addLog(line: String) { log = (log + line).takeLast(400) }

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun create(id: String, now: Long, request: FactoryRequest): FactoryBatch {
            val clean = request.ideas.map { it.trim() }.filter { it.isNotEmpty() }
            val items = List(request.count) { i -> BatchItem(i, idea = if (request.autoIdeas || clean.isEmpty()) "" else clean[i % clean.size]) }
            return FactoryBatch(id, now, request, items)
        }

        fun load(f: File): FactoryBatch? = runCatching { json.decodeFromString(serializer(), f.readText()) }.getOrNull()
    }

    fun save(f: File) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer(), this))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}
