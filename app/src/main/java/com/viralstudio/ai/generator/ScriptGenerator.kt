package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.VoiceSpec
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
    /** Condiciones reales durante la llamada (hilos de CPU, pantalla, temperatura…). */
    val device: String? = null,
) {
    fun summary(): String = buildString {
        append("%.1f s".format(seconds))
        if (decodeTokensPerSecond != null) append(" · generación %.1f tok/s (%d tokens)".format(decodeTokensPerSecond, decodeTokens ?: 0))
        else append(" · %d caracteres (el motor no informó tokens)".format(outputChars))
        if (prefillTokensPerSecond != null) append(" · lectura del prompt %.0f tok/s (%d tokens)".format(prefillTokensPerSecond, prefillTokens ?: 0))
        append(if (constrained) " · formato restringido" else " · sin restricción de formato")
        device?.let { append(" · ").append(it) }
    }
}

/** Un modelo de lenguaje real que escribe texto (en la app: [com.viralstudio.ai.ai.LocalLlm]). */
interface TextModel {
    val label: String
    /** Métricas de la última llamada a [generate] (null si no hay). */
    val lastStats: LlmStats? get() = null
    /** [regex]: restricción de formato opcional (la app no la usa: ver [StagedScript]). */
    fun generate(system: String, user: String, regex: String?, seed: Int, maxTokens: Int, temperature: Double = 0.7): String
}

/**
 * Idea → (IA local, por etapas) guion → compilador determinista → proyecto válido.
 * Ver [StagedScript]. Si no se consigue un proyecto válido se informa del error exacto con la
 * auditoría completa: nunca se sustituye en silencio por una plantilla.
 */
object ScriptGenerator {
    sealed interface Outcome {
        val script: String
        val warnings: List<String>
        val errors: List<String>
        val audit: ScriptAudit
    }
    data class Narrative(val project: NarrativeProject?, override val script: String, override val warnings: List<String>, override val errors: List<String>,
                         override val audit: ScriptAudit) : Outcome
    data class Medical(val project: VideoProject?, override val script: String, override val warnings: List<String>, override val errors: List<String>,
                       override val audit: ScriptAudit) : Outcome

    /** Ideas propuestas por el modelo (nunca inventadas por la app). */
    fun ideas(model: TextModel, genre: String, n: Int, seed: Int, avoid: List<String> = emptyList()): List<String> {
        val p = ScriptPrompts.ideas(genre, n, avoid)
        return ScriptPrompts.parseIdeas(model.generate(p.system, p.user, null, seed, 60 * n + 80, 0.9)).take(n)
    }

    private fun failure(audit: ScriptAudit): List<String> {
        val why = ArrayList<String>()
        if (audit.calls.isNotEmpty() && audit.calls.all { it.response.isBlank() }) why += "el modelo devolvió respuestas vacías (${audit.calls.last().finish})"
        else if (audit.calls.isEmpty()) why += "no se llamó al modelo"
        else {
            why += "ninguna de las ${audit.calls.size} respuestas del modelo contenía escenas narradas utilizables"
            audit.rejected.take(3).forEach { why += it }
            audit.parser.filter { "JSON" in it || "vacía" in it }.take(2).forEach { why += it }
        }
        return why
    }

    fun narrative(model: TextModel, idea: String, genre: String, seconds: Int, id: String, voice: VoiceSpec = VoiceSpec(), seed: Int = 1,
                  avoid: List<String> = emptyList(), angle: String? = null,
                  recent: List<com.viralstudio.ai.narrative.story.StoryFormat> = emptyList(),
                  recentHooks: List<com.viralstudio.ai.narrative.story.HookType> = emptyList()): Narrative {
        val (r, audit) = StagedScript.narrative(model, idea, genre, seconds,
            NarrativeCompiler.Options(id = id, idea = idea, targetSeconds = seconds, voice = voice, seed = seed, generator = model.label), avoid, angle, seed, recent, recentHooks)
        val script = audit.parser.lastOrNull { it.startsWith("Guion compacto") }?.substringAfter('\n').orEmpty()
        return if (r == null) Narrative(null, script, emptyList(), failure(audit), audit)
        else Narrative(r.project, script, r.warnings, r.errors, audit)
    }

    /** Con un proveedor explícito (Qwen local o Gemini) y su biblioteca de skills. */
    fun narrative(provider: ScriptProvider, idea: String, genre: String, seconds: Int, id: String, voice: VoiceSpec = VoiceSpec(), seed: Int = 1,
                  avoid: List<String> = emptyList(),
                  recent: List<com.viralstudio.ai.narrative.story.StoryFormat> = emptyList(),
                  recentHooks: List<com.viralstudio.ai.narrative.story.HookType> = emptyList(),
                  recentStructures: List<String> = emptyList()): Narrative {
        val (r, audit) = StagedScript.narrative(provider, idea, genre, seconds,
            NarrativeCompiler.Options(id = id, idea = idea, targetSeconds = seconds, voice = voice, seed = seed, generator = provider.label), avoid, null, seed,
            recent, recentHooks, recentStructures)
        val script = audit.parser.lastOrNull { it.startsWith("Guion compacto") }?.substringAfter('\n').orEmpty()
        return if (r == null) Narrative(null, script, emptyList(), failure(audit), audit)
        else Narrative(r.project, script, r.warnings, r.errors, audit)
    }

    fun medical(model: TextModel, idea: String, knowledge: MedicalKnowledge, library: AssetLibrary, seconds: Int, id: String, seed: Int = 1,
                avoid: List<String> = emptyList(), angle: String? = null, skills: com.viralstudio.ai.narrative.story.SkillLibrary? = null): Medical {
        val (r, audit) = StagedScript.medical(model, idea, knowledge, library, seconds,
            MedicalCompiler.Options(id = id, idea = idea, targetSeconds = seconds, seed = seed.toLong(), generator = model.label), avoid, angle, seed, skills)
        val script = audit.parser.lastOrNull { it.startsWith("Guion compacto") }?.substringAfter('\n').orEmpty()
        return if (r == null) Medical(null, script, emptyList(), failure(audit), audit)
        else Medical(r.project, script, r.warnings, r.errors, audit)
    }
}
