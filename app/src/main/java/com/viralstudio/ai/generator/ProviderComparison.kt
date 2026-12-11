package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.story.TextMatch

/**
 * Comparación de dos guiones de la MISMA idea escritos por proveedores distintos (Qwen local y
 * Gemini). Sólo informa métricas medidas y ambos guiones completos: no declara un ganador. La
 * creatividad, la naturalidad y la retención se juzgan leyendo y escuchando los dos.
 */
object ProviderComparison {
    data class Side(val provider: String, val story: StagedScript.Story?, val audit: ScriptAudit, val wallMs: Long, val memory: String?)

    data class Metrics(
        val lines: Int, val avgWords: Double, val qcIssues: Int, val qcRepairable: Int,
        val unsupported: Int?, val claims: String?, val humor: String?, val maxSimilarity: Double, val questions: Int,
        val calls: Int, val tokensIn: Int, val tokensOut: Int, val modelSeconds: Double, val wallSeconds: Double,
    )

    fun metrics(s: Side): Metrics? {
        val st = s.story ?: return null
        val stems = st.lines.map { TextMatch.stems(it) }
        var maxSim = 0.0
        for (i in stems.indices) for (j in i + 1 until stems.size) maxSim = maxOf(maxSim, TextMatch.jaccard(stems[i], stems[j]))
        val calls = s.audit.calls
        return Metrics(
            st.lines.size, st.lines.map { it.split(Regex("\\s+")).size }.average(), st.qc.issues.size, st.qc.issues.count { it.repairable },
            st.claims?.unsupported?.size, st.claims?.summary(), st.humor?.chosen?.summary(), maxSim, st.lines.count { '?' in it },
            calls.size, calls.sumOf { it.stats?.prefillTokens ?: 0 }, calls.sumOf { it.stats?.decodeTokens ?: 0 },
            calls.sumOf { it.stats?.seconds ?: 0.0 }, s.wallMs / 1000.0,
        )
    }

    fun text(idea: String, a: Side, b: Side): String = buildString {
        appendLine("=== Comparación de guionistas con la misma idea ===")
        appendLine("Idea: $idea")
        appendLine("Nota: son métricas medidas, no un veredicto. Lee y escucha los dos guiones antes de decidir;")
        appendLine("la creatividad, la naturalidad y la retención no se pueden medir con estas cifras.")
        appendLine()
        val ma = metrics(a); val mb = metrics(b)
        fun row(name: String, f: (Metrics) -> String) = appendLine("%-34s | %-26s | %s".format(name, ma?.let(f) ?: "—", mb?.let(f) ?: "—"))
        appendLine("%-34s | %-26s | %s".format("", a.provider.take(26), b.provider.take(26)))
        row("Líneas") { "${it.lines}" }
        row("Palabras por línea (media)") { "%.1f".format(it.avgWords) }
        row("Avisos de calidad (reparables)") { "${it.qcIssues} (${it.qcRepairable})" }
        row("Afirmaciones sin respaldo") { it.unsupported?.toString() ?: "no revisado" }
        row("Preguntas en el guion") { "${it.questions}" }
        row("Parecido máximo entre dos líneas") { "%.0f %%".format(it.maxSimilarity * 100) }
        row("Llamadas al modelo") { "${it.calls}" }
        row("Tokens de entrada / generados") { "${it.tokensIn} / ${it.tokensOut}" }
        row("Tiempo del modelo / total") { "%.1f s / %.1f s".format(it.modelSeconds, it.wallSeconds) }
        appendLine("%-34s | %-26s | %s".format("Memoria durante la IA", (a.memory ?: "en línea (sin modelo local)").take(26), b.memory ?: "en línea (sin modelo local)"))
        listOf(a, b).forEach { s ->
            appendLine()
            appendLine("--- ${s.provider} ---")
            val st = s.story
            if (st == null) { appendLine("Sin guion: ${s.audit.result}"); return@forEach }
            appendLine("Título: ${st.title ?: "—"} · formato ${st.plan.format.label} · gancho ${st.plan.hook.label}" + (st.skill?.let { " · skill $it" } ?: ""))
            st.lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
            st.claims?.let { c -> appendLine("Datos: ${c.summary()}"); c.lines().filter { "SIN RESPALDO" in it }.forEach { appendLine("  · $it") } }
            st.humor?.let { h -> appendLine("Remate: ${h.chosen.summary()}") }
            if (st.qc.issues.isNotEmpty()) { appendLine("Calidad:"); st.qc.issues.forEach { appendLine("  · $it") } }
        }
    }
}
