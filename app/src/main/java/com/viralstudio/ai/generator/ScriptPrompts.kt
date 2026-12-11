package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.NarrativeCatalog

/**
 * Instrucciones auxiliares para el modelo local (ideas y enfoques). Las del guion por etapas
 * están en [StagedScript].
 */
object ScriptPrompts {

    data class Prompt(val system: String, val user: String)

    /** Enfoques para que varios videos del mismo lote no se parezcan. */
    val ANGLES = listOf(
        "Empieza con una pregunta sorprendente.",
        "Cuéntalo como una historia con un personaje que lo vive.",
        "Usa una cuenta regresiva o una secuencia de pasos.",
        "Empieza por el final y luego explica cómo se llegó ahí.",
        "Usa un contraste: lo que la gente cree frente a lo que ocurre.",
        "Plantea un reto al espectador al principio y resuélvelo al final.",
    )

    private fun avoidText(avoid: List<String>) =
        if (avoid.isEmpty()) "" else "\nYa se hicieron en este lote (no repitas títulos, frases ni la misma estructura): ${avoid.joinToString(" | ").take(600)}"

    /** Lista de ideas para un lote automático. Respuesta: una línea «IDEA: …» por idea. */
    fun ideas(genre: String, n: Int, avoid: List<String> = emptyList()): Prompt {
        val g = if (genre == "auto") NarrativeCatalog.GENRES.joinToString(", ") else genre
        val system = "Eres creador de contenido viral para TikTok en español latinoamericano. Respondes SOLO con líneas «IDEA: texto», sin numerar ni explicar."
        val user = "Propón $n ideas distintas y originales para videos animados cortos de estos géneros: $g. " +
            "Cada idea en una frase de menos de 20 palabras, con gancho. Nada de estadísticas ni datos médicos inventados; " +
            "si es una curiosidad, que sea conocida y verificable." + avoidText(avoid)
        return Prompt(system, user)
    }

    /** Ideas de la respuesta, sin duplicados (también tolera viñetas o numeración). */
    fun parseIdeas(text: String): List<String> = text.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "") }
        .filter { it.isNotBlank() }
        .map { if (it.uppercase().startsWith("IDEA:")) it.substring(5).trim() else it }
        .filter { it.length in 6..200 && !it.endsWith(":") }
        .distinctBy { com.viralstudio.ai.narrative.script.Guion.norm(it) }
}
