package com.viralstudio.ai.generator

/** Una llamada real al modelo, tal como se hizo y tal como respondió. */
data class LlmCall(
    val stage: String,
    val system: String,
    val user: String,
    val response: String,
    val maxTokens: Int,
    val temperature: Double,
    val stats: LlmStats?,
    val error: String? = null,
) {
    /**
     * Motivo de finalización. LiteRT-LM no lo informa directamente: se deduce de los tokens
     * generados frente al límite pedido (si el motor no da tokens, del final del texto).
     */
    val finish: String get() = when {
        error != null -> "error del motor: $error"
        response.isBlank() -> "respuesta vacía"
        stats?.decodeTokens != null && stats.decodeTokens >= maxTokens - 2 -> "límite de $maxTokens tokens alcanzado (respuesta truncada)"
        stats?.decodeTokens != null -> "fin natural (token de parada del modelo)"
        else -> "desconocido (el motor no informó tokens)"
    }
    val truncated: Boolean get() = finish.startsWith("límite")
}

/**
 * Auditoría completa de la generación de UN guion: cada llamada al modelo (prompt, respuesta
 * original, tokens, tiempos, motivo de fin) y lo que hizo el analizador y el compilador con
 * ella. Se guarda junto al lote y se copia con «Copiar diagnóstico».
 */
class ScriptAudit(val kind: String, val idea: String) {
    val calls = ArrayList<LlmCall>()
    val parser = ArrayList<String>()
    val found = ArrayList<String>()
    val rejected = ArrayList<String>()
    val unknownResources = ArrayList<String>()
    val fallbacks = ArrayList<String>()
    val validation = ArrayList<String>()
    var result: String = "sin terminar"
    /** Idea propuesta por el modelo dentro de la solicitud del guion (ahorra la solicitud de ideas). */
    var inventedIdea: String? = null
    /** Decisiones del director narrativo. */
    val plan = ArrayList<String>()
    /** Control de calidad del guion (antes de la voz) y reparaciones. */
    val quality = ArrayList<String>()
    /** Decisiones visuales por escena. */
    val visual = ArrayList<String>()
    /** Dirección C+D recibida (para recompilar al editar una escena sin volver a llamar al modelo). */
    var directions: Map<Int, Map<String, String>> = emptyMap()
    /** Proveedor de guion y skill narrativa usados. */
    var provider: String = ""
    val skill = ArrayList<String>()
    /** Clasificación y respaldo de cada afirmación (null = no se revisó). */
    var claims: com.viralstudio.ai.narrative.story.ClaimReport? = null
    val claimLog = ArrayList<String>()
    /** Remates alternativos evaluados (humor). */
    var humor: com.viralstudio.ai.narrative.story.HumorReport? = null

    fun text(full: Boolean = true): String = buildString {
        appendLine("=== Auditoría del guion ($kind) ===")
        appendLine("Idea: $idea")
        appendLine("Resultado: $result")
        if (provider.isNotBlank()) appendLine("Proveedor del guion: $provider")
        if (skill.isNotEmpty()) { appendLine(); appendLine("Skill narrativa:"); skill.forEach { appendLine("- $it") } }
        claims?.let { c -> appendLine(); appendLine("Afirmaciones: ${c.summary()}"); c.lines().forEach { appendLine("- $it") } }
        if (claimLog.isNotEmpty()) { appendLine("Correcciones de datos:"); claimLog.forEach { appendLine("- $it") } }
        humor?.let { h -> appendLine(); appendLine("Humor (remates evaluados):"); h.lines().forEach { appendLine("- $it") } }
        if (plan.isNotEmpty()) { appendLine(); appendLine("Plan narrativo:"); plan.forEach { appendLine("- $it") } }
        calls.forEachIndexed { i, c ->
            appendLine()
            appendLine("--- Llamada ${i + 1}: ${c.stage} ---")
            val s = c.stats
            appendLine("Tokens de entrada: ${s?.prefillTokens ?: "no informado"} · generados: ${s?.decodeTokens ?: "no informado"} (límite ${c.maxTokens}) · temperatura ${c.temperature}")
            appendLine("Tiempo: ${s?.let { "%.1f s".format(it.seconds) } ?: "—"} · lectura ${s?.prefillTokensPerSecond?.let { "%.0f tok/s".format(it) } ?: "—"} · generación ${s?.decodeTokensPerSecond?.let { "%.1f tok/s".format(it) } ?: "—"}")
            appendLine("Fin: ${c.finish}")
            if (full) {
                appendLine("[Instrucciones del sistema]"); appendLine(c.system)
                appendLine("[Mensaje]"); appendLine(c.user)
            }
            appendLine("[Respuesta original (${c.response.length} caracteres)]")
            appendLine(if (c.response.isEmpty()) "(vacía)" else c.response)
        }
        fun list(title: String, l: List<String>) { if (l.isNotEmpty()) { appendLine(); appendLine("$title (${l.size}):"); l.forEach { appendLine("- $it") } } }
        list("Control de calidad del guion", quality)
        list("Dirección visual", visual)
        list("Analizador", parser)
        list("Escenas encontradas", found)
        list("Escenas rechazadas", rejected)
        list("Recursos inexistentes", unknownResources)
        list("Alternativas aplicadas por el compilador", fallbacks)
        list("Errores de validación del proyecto", validation)
    }
}
