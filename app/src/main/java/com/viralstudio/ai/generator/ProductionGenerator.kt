package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.comp.CompCatalog
import com.viralstudio.ai.narrative.comp.CreativeCritic
import com.viralstudio.ai.narrative.comp.CreativeDirector
import com.viralstudio.ai.narrative.comp.Production
import com.viralstudio.ai.narrative.comp.ShotComposer

/**
 * Idea → producción audiovisual completa con el proveedor de guion elegido (Qwen local o
 * Gemini, ambos [TextModel]):
 *  1. [CreativeDirector] decide el formato (skill) y arma las instrucciones;
 *  2. la IA escribe concepto, guion actuado y storyboard (no código ni composición);
 *  3. [ShotComposer] construye cada plano combinando operaciones validadas del motor;
 *  4. [CreativeCritic] evalúa la producción; si la rechaza, la IA corrige UNA vez con la lista
 *     exacta de problemas. Si sigue rechazada se devuelve con su evaluación: nunca se aprueba
 *     sólo porque el JSON sea válido, ni se sustituye en silencio por otra cosa.
 */
object ProductionGenerator {
    class Attempt(val stage: String, val reply: String, val stats: LlmStats?, val error: String?)

    class Outcome(
        val brief: CreativeDirector.Brief,
        val production: Production?,
        val review: CreativeCritic.Review?,
        val composerNotes: List<String>,
        val attempts: List<Attempt>,
    ) {
        val approved get() = production != null && review?.approved == true
        fun report(): String = buildString {
            appendLine("Formato: ${brief.skill.label} — " + brief.reasons.joinToString(" "))
            attempts.forEach { a -> appendLine("· ${a.stage}: " + (a.error ?: "respuesta de ${a.reply.length} caracteres") + (a.stats?.let { " · ${it.summary()}" } ?: "")) }
            composerNotes.forEach { appendLine("· composición: $it") }
            appendLine(review?.summary() ?: "Sin producción válida.")
        }
    }

    /**
     * Dos etapas, para la IA local (1,5 B): la IA escribe SÓLO el guion actuado (lo que hace
     * bien en pocos tokens) y [StoryboardDrafter] arma el storyboard. Si [idea] ya es un guion
     * (del usuario), no se llama a la IA.
     */
    fun fromScript(model: TextModel?, idea: String, seconds: Int = 35, seed: Int = 7, prefer: String? = null): Outcome {
        val userScript = CreativeDirector.isScript(idea)
        val brief = CreativeDirector.direct(if (userScript) com.viralstudio.ai.narrative.comp.ActingScript.parse(idea).spoken else idea, prefer)
        val attempts = ArrayList<Attempt>()
        var best: Triple<Production, CreativeCritic.Review, List<String>>? = null
        fun evaluate(stage: String, script: String) {
            val clean = script.trim().removePrefix("```").removeSuffix("```").lines().filterNot { it.trim().startsWith("#") || it.trim().lowercase().startsWith("guion") }.joinToString(" ").trim()
            val r = runCatching {
                val d = com.viralstudio.ai.narrative.comp.StoryboardDrafter.draft(clean, brief).copy(seed = seed)
                val c = ShotComposer.compose(d)
                Triple(c.production, CreativeCritic.review(c.production, if (userScript) null else idea, c.notes), c.notes)
            }
            attempts += Attempt(stage, script, model?.lastStats, r.exceptionOrNull()?.message)
            r.getOrNull()?.let { if (best == null || it.second.score >= best!!.second.score) best = it }
        }
        if (userScript || model == null) {
            require(userScript) { "Sin IA disponible: escribe el guion completo (con o sin [etiquetas])." }
            evaluate("guion del usuario", idea)
        } else {
            val (sys, user) = CreativeDirector.scriptPrompts(brief, seconds)
            evaluate("guion", model.generate(sys, user, null, seed, 700, 0.85))
            if (best?.second?.approved != true) {
                val problems = best?.second?.issues?.filter { it.level == CreativeCritic.Level.BLOQUEA }?.joinToString("\n") { "- " + it.text } ?: "- no se pudo leer el guion"
                evaluate("corrección", model.generate(sys, user + "\nUn primer intento falló por:\n$problems\nEscribe un guion NUEVO que lo evite.", null, seed + 1, 700, 0.8))
            }
        }
        return Outcome(brief, best?.first, best?.second, best?.third.orEmpty(), attempts)
    }

    fun generate(model: TextModel, idea: String, seconds: Int = 35, seed: Int = 7, maxTokens: Int = 2200, prefer: String? = null): Outcome {
        val brief = CreativeDirector.direct(idea, prefer)
        val (sys, user) = CreativeDirector.prompts(brief, seconds)
        val attempts = ArrayList<Attempt>()
        var best: Triple<Production, CreativeCritic.Review, List<String>>? = null

        fun evaluate(stage: String, reply: String): Triple<Production, CreativeCritic.Review, List<String>>? {
            val parsed = runCatching { CreativeDirector.parseDraft(reply) }
            val p0 = parsed.getOrNull()
            if (p0 == null) { attempts += Attempt(stage, reply, model.lastStats, "JSON ilegible: ${parsed.exceptionOrNull()?.message?.take(160)}"); return null }
            // el formato lo decide el director creativo; la semilla, la app
            val fixed = p0.copy(concept = p0.concept.copy(format = brief.skill.id), seed = seed,
                protagonist = p0.protagonist ?: p0.cast.keys.firstOrNull(),
                music = p0.music.takeIf { it in com.viralstudio.ai.narrative.comp.SoundCatalog.MUSIC } ?: brief.skill.music)
            val c = ShotComposer.compose(fixed)
            val r = CreativeCritic.review(c.production, idea, c.notes)
            attempts += Attempt(stage, reply, model.lastStats, null)
            return Triple(c.production, r, c.notes)
        }

        val first = model.generate(sys, user, null, seed, maxTokens, 0.8)
        evaluate("storyboard", first)?.let { best = it }
        if (best?.second?.approved != true) {
            val problems = best?.second?.issues?.joinToString("\n") { "- " + (it.shot?.let { s -> "plano $s: " } ?: "") + it.text } ?: "- la respuesta no era un JSON válido"
            // Sin repetir el JSON anterior: la IA local tiene 4096 tokens de contexto en total.
            val fix = user + "\n\nUn primer intento tuvo estos PROBLEMAS. Escribe el JSON COMPLETO de nuevo, corrigiéndolos:\n$problems"
            evaluate("corrección", model.generate(sys, fix, null, seed + 1, maxTokens, 0.7))?.let { r -> if (best == null || r.second.score >= best!!.second.score) best = r }
        }
        return Outcome(brief, best?.first, best?.second, best?.third.orEmpty(), attempts)
    }
}
