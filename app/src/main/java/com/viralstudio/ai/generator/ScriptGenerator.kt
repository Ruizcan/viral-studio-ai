package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.VoiceSpec
import com.viralstudio.ai.narrative.script.Guion
import com.viralstudio.ai.narrative.script.NarrativeCompiler

/** Métricas de la última generación, tal como las informa el motor (o medidas con reloj). */
data class LlmStats(
    val seconds: Double,
    val prefillTokens: Int? = null,
    val decodeTokens: Int? = null,
    val prefillTokensPerSecond: Double? = null,
    val decodeTokensPerSecond: Double? = null,
    val outputChars: Int = 0,
    val constrained: Boolean = false,
) {
    fun summary(): String = buildString {
        append("%.1f s".format(seconds))
        if (decodeTokensPerSecond != null) append(" · generación %.1f tok/s (%d tokens)".format(decodeTokensPerSecond, decodeTokens ?: 0))
        else append(" · %d caracteres (el motor no informó tokens)".format(outputChars))
        if (prefillTokensPerSecond != null) append(" · lectura del prompt %.0f tok/s (%d tokens)".format(prefillTokensPerSecond, prefillTokens ?: 0))
        append(if (constrained) " · formato restringido" else " · sin restricción de formato")
    }
}

/** Un modelo de lenguaje real que escribe texto (en la app: [com.viralstudio.ai.ai.LocalLlm]). */
interface TextModel {
    val label: String
    /** Métricas de la última llamada a [generate] (null si no hay). */
    val lastStats: LlmStats? get() = null
    fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int): String
}

/**
 * Idea → (IA local) guion compacto → compilador determinista → proyecto válido.
 * Si la primera respuesta no compila, se le devuelven los errores al modelo una vez. Si sigue
 * sin compilar, se informa del fallo: nunca se sustituye en silencio por una plantilla.
 */
object ScriptGenerator {
    const val MAX_TOKENS = 1400
    const val ATTEMPTS = 2

    sealed interface Outcome {
        val script: String
        val warnings: List<String>
        val errors: List<String>
    }
    data class Narrative(val project: NarrativeProject?, override val script: String, override val warnings: List<String>, override val errors: List<String>) : Outcome
    data class Medical(val project: VideoProject?, override val script: String, override val warnings: List<String>, override val errors: List<String>) : Outcome

    /** Ideas propuestas por el modelo (nunca inventadas por la app). */
    fun ideas(model: TextModel, genre: String, n: Int, seed: Int, avoid: List<String> = emptyList()): List<String> {
        val p = ScriptPrompts.ideas(genre, n, avoid)
        return ScriptPrompts.parseIdeas(model.generate(p.system, p.user, ScriptPrompts.ideasRegex(n), seed, 60 * n + 80)).take(n)
    }

    fun narrative(model: TextModel, idea: String, genre: String, seconds: Int, id: String, voice: VoiceSpec = VoiceSpec(), seed: Int = 1,
                  avoid: List<String> = emptyList(), angle: String? = null): Narrative {
        val prompt = ScriptPrompts.narrative(idea, genre, seconds, avoid, angle)
        var user = prompt.user
        var last = Narrative(null, "", emptyList(), listOf("Sin respuesta del modelo."))
        repeat(ATTEMPTS) { attempt ->
            val text = model.generate(prompt.system, user, Guion.RESPONSE_REGEX, seed + attempt, MAX_TOKENS)
            val r = NarrativeCompiler.compile(text, NarrativeCompiler.Options(id = id, idea = idea, targetSeconds = seconds, voice = voice, seed = seed, generator = model.label))
            last = Narrative(r.project, text, r.warnings, r.errors)
            if (r.ok) return last
            user = prompt.user + "\nTu respuesta anterior no era válida: ${r.errors.take(4).joinToString("; ")}. Escribe el guion completo otra vez, sólo líneas CLAVE: valor."
        }
        return last
    }

    fun medical(model: TextModel, idea: String, knowledge: MedicalKnowledge, library: AssetLibrary, seconds: Int, id: String, seed: Int = 1,
                avoid: List<String> = emptyList(), angle: String? = null): Medical {
        // Sin datos verificados no se llama al modelo: no se generan datos médicos inventados.
        val topic = knowledge.find(idea) ?: return Medical(null, "", emptyList(), listOf(
            "No hay datos médicos verificados para esta idea. Temas disponibles: ${knowledge.temas.joinToString { it.titulo }}."))
        val prompt = ScriptPrompts.medical(idea, topic, library, seconds, avoid, angle)
        var user = prompt.user
        var last = Medical(null, "", emptyList(), listOf("Sin respuesta del modelo."))
        repeat(ATTEMPTS) { attempt ->
            val text = model.generate(prompt.system, user, Guion.RESPONSE_REGEX, seed + attempt, MAX_TOKENS)
            val r = MedicalCompiler.compile(text, knowledge, library, MedicalCompiler.Options(id = id, idea = idea, targetSeconds = seconds, seed = seed.toLong(), generator = model.label))
            last = Medical(r.project, text, r.warnings, r.errors)
            if (r.ok) return last
            user = prompt.user + "\nTu respuesta anterior no era válida: ${r.errors.take(4).joinToString("; ")}. Escribe el guion completo otra vez."
        }
        return last
    }
}
