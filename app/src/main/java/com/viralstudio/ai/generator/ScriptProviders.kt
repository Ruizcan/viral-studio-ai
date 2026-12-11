package com.viralstudio.ai.generator

import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.story.ClaimGuard
import com.viralstudio.ai.narrative.story.ComedyEngine
import com.viralstudio.ai.narrative.story.HookType
import com.viralstudio.ai.narrative.story.HumorReport
import com.viralstudio.ai.narrative.story.NarrativeDirector
import com.viralstudio.ai.narrative.story.Roles
import com.viralstudio.ai.narrative.story.ScriptQuality
import com.viralstudio.ai.narrative.story.SkillLibrary
import com.viralstudio.ai.narrative.story.StoryFormat
import com.viralstudio.ai.narrative.story.TextMatch
import com.viralstudio.ai.narrative.story.VoiceDirector
import com.viralstudio.ai.narrative.story.WebSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Proveedor de guiones, independiente del motor de voz: cualquier combinación (Qwen o Gemini
 * para el guion; Chatterbox, Gemini TTS… para la voz) es válida. El proveedor se elige
 * explícitamente y NUNCA se cambia solo: si el elegido falla, se informa del error.
 */
interface ScriptProvider {
    /** qwen | gemini */
    val id: String
    val label: String
    val remote: Boolean
    /** El modelo como [TextModel] (para ideas, médico y la dirección por etapas). */
    val model: TextModel
    val library: SkillLibrary?
    fun story(audit: ScriptAudit, idea: String, genre: String, seconds: Int, avoid: List<String>, seed: Int,
              recent: List<StoryFormat>, recentHooks: List<HookType>, recentStructures: List<String>): StagedScript.Story?

    companion object {
        const val QWEN = "qwen"
        const val GEMINI = "gemini"
        val IDS = listOf(QWEN, GEMINI)
    }
}

/** IA local (sin conexión): etapas pequeñas + skill compacta + control de datos + remates alternativos. */
class QwenLocalScriptProvider(override val model: TextModel, override val library: SkillLibrary?) : ScriptProvider {
    override val id = ScriptProvider.QWEN
    override val label get() = model.label + " (local, sin conexión)"
    override val remote = false
    override fun story(audit: ScriptAudit, idea: String, genre: String, seconds: Int, avoid: List<String>, seed: Int,
                       recent: List<StoryFormat>, recentHooks: List<HookType>, recentStructures: List<String>) =
        StagedScript.writeStory(model, audit, idea, genre, seconds, avoid, seed, recent, recentHooks, library, recentStructures)
}

/** Gemini (en línea, nivel gratuito): guion + dirección + clasificación de datos + remates en UNA petición. */
class GeminiScriptProvider(override val model: GeminiTextModel, override val library: SkillLibrary?) : ScriptProvider {
    override val id = ScriptProvider.GEMINI
    override val label get() = model.label
    override val remote = true
    override fun story(audit: ScriptAudit, idea: String, genre: String, seconds: Int, avoid: List<String>, seed: Int,
                       recent: List<StoryFormat>, recentHooks: List<HookType>, recentStructures: List<String>) =
        GeminiStory.write(model, library, audit, idea, genre, seconds, avoid, seed, recent, recentHooks, recentStructures)
}

/**
 * Flujo «profesional» con Gemini. Petición 1: guion completo en JSON (texto, tipo de afirmación
 * y hecho que la respalda por línea, dirección de escena y 4 remates autoevaluados si es humor).
 * Petición 2 (sólo si hace falta): corrección de las líneas con problemas de calidad o datos sin
 * respaldo. Después: control de calidad, afirmaciones, elección de remate y voz, sin más llamadas.
 */
object GeminiStory {
    const val TEMPERATURE = 0.9
    private val KINDS = listOf("hecho", "hipotesis", "ficcion", "humor", "opinion", "ninguna")

    fun schema(humor: Boolean, invent: Boolean = false): JsonObject = with(GeminiText) {
        val line = obj(mapOf(
            "texto" to str(), "tipo" to str(KINDS), "hecho" to str(),
            "lugar" to str(), "personaje" to str(), "accion" to str(), "cara" to str(), "objeto" to str(),
        ), listOf("texto", "tipo", "lugar", "personaje", "accion"))
        val props = linkedMapOf<String, JsonObject>()
        if (invent) props["idea"] = str()
        props["titulo"] = str(); props["lineas"] = arr(line); props["autoevaluacion"] = str()
        if (humor) props["remates"] = arr(obj(mapOf("texto" to str(), "originalidad" to num(), "contraste" to num(), "sorpresa" to num(),
            "ironia" to num(), "coherencia" to num()), listOf("texto")))
        obj(props, if (invent) listOf("idea", "titulo", "lineas") else listOf("titulo", "lineas"))
    }

    fun repairSchema(): JsonObject = with(GeminiText) {
        obj(mapOf("lineas" to arr(obj(mapOf("n" to int(), "texto" to str(), "tipo" to str(KINDS), "hecho" to str()), listOf("n", "texto", "tipo")))), listOf("lineas"))
    }

    private val ROLE_HELP = mapOf(
        Roles.GANCHO to "gancho que retiene en 2 segundos", Roles.MOMENTO to "un momento nuevo con un cambio", Roles.PLANTEAMIENTO to "situación inicial",
        Roles.CONTRASTE to "contraste", Roles.DESARROLLO to "desarrollo", Roles.ESCALADA to "escalada", Roles.IRONIA to "ironía", Roles.REMATE to "remate",
        Roles.NORMALIDAD to "normalidad", Roles.PISTA to "pista", Roles.TENSION to "tensión", Roles.GIRO to "giro",
    )

    fun prompt(plan: com.viralstudio.ai.narrative.story.StoryPlan, idea: String, seconds: Int, avoid: List<String>, context: String?, factIds: List<String>,
               grounding: Boolean, genre: String = ""): Pair<String, String> {
        val words = (ScriptQuality.WORDS_PER_SECOND * seconds / plan.lines).toInt().coerceIn(8, 24)
        val sys = "Eres guionista profesional de videos verticales de 15 a 90 segundos (TikTok, Reels, Shorts) en español latinoamericano. " +
            "Escribes para ser NARRADO en voz alta: frases claras, concretas y visuales, con ritmo. Nunca inventas datos: todo dato real que menciones " +
            "debe estar en los hechos verificados que se te dan" + (if (grounding) " o en lo que encuentres con la búsqueda de Google" else "") + "."
        val user = buildString {
            context?.let { appendLine(it); appendLine() }
            appendLine("## Encargo")
            if (idea.isBlank()) appendLine("Idea: propón TÚ una idea original y concreta para un video de género «$genre» y escríbela en «idea» (una frase); después escribe su guion.")
            else appendLine("Idea: ${idea.trim()}")
            appendLine("Duración: $seconds segundos → exactamente ${plan.lines} líneas de unas $words palabras (entre ${words - 4} y ${words + 6}).")
            appendLine("Formato: ${plan.format.label} — ${plan.format.structure}.")
            appendLine(plan.hook.instruction)
            plan.protagonist?.let { appendLine("Protagonista: $it.") }
            appendLine("Papel de cada línea: " + plan.roles.mapIndexed { i, r -> "${i + 1} ${ROLE_HELP[r] ?: r}" }.joinToString(" · "))
            if (plan.temporal) appendLine("Desde la línea 2, cada línea EMPIEZA con su momento, en este orden: ${plan.timeLabels.filterNotNull().joinToString(", ")}.")
            appendLine("Como máximo ${plan.maxQuestions} pregunta en todo el guion. Nada de «¿sabías que…?» ni frases vacías.")
            if (avoid.isNotEmpty()) appendLine("No repitas estos títulos: ${avoid.joinToString(" | ").take(300)}")
            appendLine()
            appendLine("## Control de datos (obligatorio)")
            appendLine("Para cada línea indica «tipo»: hecho (dato real comprobable), hipotesis, ficcion, humor, opinion o ninguna (pregunta, transición).")
            appendLine("Si «tipo» es hecho, «hecho» es el id del hecho verificado que lo respalda" + (if (factIds.isEmpty()) " (no hay hechos disponibles: no escribas hechos)" else ": ${factIds.joinToString(", ")}") +
                (if (grounding) ", o «web» si lo respalda tu búsqueda." else ". Sin respaldo, no lo escribas como hecho."))
            appendLine("Un dato no respaldado se reescribe como ficción clara o como hipótesis explícita, sin cifras.")
            if (plan.roles.lastOrNull() == Roles.REMATE) {
                appendLine()
                appendLine("## Humor")
                appendLine("Escribe en «remates» 4 remates alternativos para la última línea, distintos entre sí, cortos (menos de 14 palabras), que retomen algo anterior y NO expliquen el chiste.")
                appendLine("Evalúa cada uno de 0 a 10 en originalidad, contraste, sorpresa, ironia y coherencia, con honestidad (un remate genérico no pasa de 4).")
            }
            appendLine()
            appendLine("## Dirección de escena (nombres exactos de estas listas)")
            appendLine("lugar: ${Sets.ALL.keys.joinToString(", ")}")
            appendLine("personaje: ${CharacterPresets.ALL.keys.joinToString(", ")}")
            appendLine("accion: ${Actions.ALL.keys.joinToString(", ")}")
            appendLine("cara: ${Face.EXPRESSIONS.keys.joinToString(", ")}")
            appendLine("objeto: ninguno, ${Props.ALL.keys.joinToString(", ")}")
            appendLine("Usa el mismo personaje salvo que la línea hable de otra persona; la acción muestra lo que cuenta la frase.")
            appendLine()
            append("En «autoevaluacion», una frase con el punto más débil del guion según los criterios de la skill.")
            if (grounding) {
                appendLine()
                append("Responde SOLO con un objeto JSON con las claves titulo, lineas (texto, tipo, hecho, lugar, personaje, accion, cara, objeto)" +
                    (if (plan.roles.lastOrNull() == Roles.REMATE) ", remates (texto, originalidad, contraste, sorpresa, ironia, coherencia)" else "") + " y autoevaluacion.")
            }
        }
        return sys to user
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.d(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull

    /** Fuentes web de la búsqueda que respaldan cada línea (por coincidencia del fragmento). */
    private fun webFor(lines: List<String>, reply: GeminiReply?): List<List<WebSource>> = lines.map { l ->
        val ls = TextMatch.stems(l)
        reply?.grounding.orEmpty().filter { (seg, _) -> val ss = TextMatch.stems(seg); ss.isNotEmpty() && ls.isNotEmpty() && ls.intersect(ss).size >= maxOf(2, (ls.size * 0.6).toInt()) }
            .flatMap { it.second }.distinctBy { it.uri }
    }

    fun write(model: GeminiTextModel, library: SkillLibrary?, audit: ScriptAudit, idea: String, genre: String, seconds: Int, avoid: List<String>, seed: Int,
              recent: List<StoryFormat>, recentHooks: List<HookType>, recentStructures: List<String>): StagedScript.Story? {
        // Sin idea: el modelo la propone en la MISMA solicitud del guion (no se gasta una solicitud de ideas).
        val invent = idea.isBlank()
        val seedIdea = if (invent) genre else idea
        var plan = NarrativeDirector.plan(seedIdea, genre, seconds, seed, recent, recentHooks)
        val sel = library?.select(plan, seedIdea, seed, remote = true, recentStructures = recentStructures, recentHooks = recentHooks)
        if (sel != null) {
            plan = sel.plan
            audit.skill += "${sel.skill.name} · estructura «${sel.structure.name}» · gancho ${sel.hook.label}"
            audit.skill += "Referencias (otros temas): " + sel.references.joinToString { "«${it.title}» (${it.id})" }
            audit.skill += "Hechos verificados enviados: " + (sel.facts.joinToString { it.id }.ifEmpty { "ninguno relacionado con la idea" })
        }
        audit.plan += "Formato: ${plan.format.label} — ${plan.reason}"
        audit.plan += "Gancho: ${plan.hook.label} · género: ${plan.genre} · ${plan.lines} líneas · ${if (plan.fiction) "ficción" else "divulgación"}"
        if (plan.temporal) audit.plan += "Momentos: " + plan.timeLabels.filterNotNull().joinToString(" → ")
        val facts = sel?.facts.orEmpty()
        val humorWanted = plan.roles.lastOrNull() == Roles.REMATE
        val (sys, user) = prompt(plan, if (invent) "" else idea, seconds, avoid, sel?.let { library.fullContext(it, seed) }, facts.map { it.id }, model.grounding, genre)

        val reply = callJson(model, audit, if (invent) "Idea + guion completo (JSON, una solicitud)" else "Guion completo (JSON)", sys, user, seed, 1200, TEMPERATURE,
            schema(humorWanted, invent)) ?: return null
        val root = reply.second ?: return null
        val newIdea = if (invent) root.s("idea") ?: root.s("titulo") else null
        newIdea?.let { audit.inventedIdea = it; audit.plan += "Idea propuesta por ${model.label} en la misma solicitud: «$it»" }
        val items = (root["lineas"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.s("texto") != null }
        if (items.isEmpty()) { audit.rejected += "La respuesta de Gemini no tenía líneas"; return null }
        val title = root.s("titulo")
        var lines = items.map { it.s("texto")!! }
        val kinds = items.map { it.s("tipo") }.toMutableList()
        val factIds = items.map { it.s("hecho")?.takeIf { f -> f != "web" } }.toMutableList()
        root.s("autoevaluacion")?.let { audit.quality += "Autoevaluación del modelo: $it" }
        audit.found += lines.mapIndexed { i, t -> "escena ${i + 1}: $t" }
        val dirs = items.mapIndexed { i, o -> (i + 1) to listOf("lugar", "personaje", "accion", "cara", "objeto").mapNotNull { k -> o.s(k)?.let { k to it } }.toMap() }.toMap()
        audit.directions = dirs

        val plan0Lines = plan.lines
        plan = NarrativeDirector.fit(plan, lines.size)
        if (plan.lines != plan0Lines) audit.plan += "Gemini dio ${lines.size} líneas de $plan0Lines; papeles y momentos se repartieron de nuevo."
        lines = ScriptQuality.fixLabels(lines, plan)
        var web = webFor(lines, reply.first)
        val allFacts = library?.facts.orEmpty()
        fun claimsNow() = ClaimGuard.check(lines, plan.genre, allFacts, { library?.fact(it) }, kinds, factIds, web)
        var cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
        var qc = ScriptQuality.check(lines, plan, seconds, cues)
        var claims = claimsNow()
        audit.quality += "Revisión inicial: " + if (qc.ok) "sin problemas" else "${qc.issues.size} avisos"
        qc.issues.forEach { audit.quality += "  · $it" }
        audit.claimLog += "Afirmaciones iniciales: ${claims.summary()}"

        // Petición 2: corregir SÓLO las líneas con problemas (calidad o datos sin respaldo).
        val bad = (qc.flagged + claims.unsupported.map { it.line }).toSortedSet()
        if (bad.isNotEmpty() && model.oneRequest)
            audit.quality += "Ahorro de solicitudes activo: no se pide corrección a Gemini (${bad.size} línea(s) con avisos); se usan hechos verificados locales o pasa a revisión."
        if (bad.isNotEmpty() && !model.oneRequest) {
            val problems = bad.associateWith { i ->
                (qc.issues.filter { it.line == i && it.repairable }.map { it.message } + claims.unsupported.filter { it.line == i }.map { "dato sin respaldo: ${it.problem}" }).joinToString("; ")
            }
            val (rs, ru) = repairPrompt(lines, problems, facts.map { "${it.id} · ${it.texto}" }, model.grounding)
            val fix = runCatching { callJson(model, audit, "Corrección de las líneas ${bad.joinToString { "${it + 1}" }}", rs, ru, seed + 7, 700, 0.6, repairSchema()) }
                .onFailure { e -> if (e is RemoteModelException && e.kind == RemoteModelException.Kind.QUOTA) audit.quality += "No se pudo pedir la corrección: ${e.message}" else throw e }
                .getOrNull()
            val obj = fix?.second
            if (obj != null) {
                val before = lines.toList(); val beforeIssues = qc.issues.count { it.repairable }; val beforeUnsupported = claims.unsupported.size
                val oldKinds = kinds.toList(); val oldFacts = factIds.toList()
                val out = lines.toMutableList()
                (obj["lineas"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { o ->
                    val n = ((o["n"] as? JsonPrimitive)?.intOrNull ?: return@forEach) - 1
                    val t = o.s("texto") ?: return@forEach
                    if (n in bad && n in out.indices) { out[n] = t; kinds[n] = o.s("tipo"); factIds[n] = o.s("hecho")?.takeIf { it != "web" } }
                }
                lines = ScriptQuality.fixLabels(out, plan)
                web = webFor(lines, fix.first).mapIndexed { i, w -> w.ifEmpty { web.getOrNull(i).orEmpty() } }
                cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
                qc = ScriptQuality.check(lines, plan, seconds, cues)
                claims = claimsNow()
                val worse = qc.issues.count { it.repairable } > beforeIssues && claims.unsupported.size >= beforeUnsupported
                if (worse) {
                    audit.quality += "La corrección empeoró el guion ($beforeIssues → ${qc.issues.count { it.repairable }} problemas); se conserva el original."
                    lines = before; kinds.clear(); kinds += oldKinds; factIds.clear(); factIds += oldFacts
                    cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook); qc = ScriptQuality.check(lines, plan, seconds, cues); claims = claimsNow()
                } else bad.forEach { i -> if (before[i] != lines[i]) audit.quality += "Línea ${i + 1}: «${before[i]}» → «${lines[i]}»" }
            }
        }
        // Último recurso sin red: sustituir por el hecho verificado que trate lo mismo.
        if (claims.blocked && library != null) {
            val (out, notes) = ClaimGuard.correctWithFacts(lines, claims, allFacts)
            if (notes.isNotEmpty()) {
                audit.claimLog += notes
                val changed = lines.indices.filter { lines[it] != out[it] }
                lines = out
                changed.forEach { kinds[it] = null; factIds[it] = null }
                claims = claimsNow()
                cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook); qc = ScriptQuality.check(lines, plan, seconds, cues)
            }
        }
        if (claims.blocked) audit.claimLog += "Quedan ${claims.unsupported.size} afirmaciones sin respaldo: el guion NO se exporta automáticamente (requiere revisión y aprobación manual)."
        audit.claims = claims

        // Remate: el del guion frente a las 4 alternativas (reglas de la app + nota del modelo).
        var humor: HumorReport? = null
        if (humorWanted) {
            val alts = (root["remates"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val judged = alts.mapNotNull { o ->
                val t = o.s("texto") ?: return@mapNotNull null
                val v = listOf("originalidad", "contraste", "sorpresa", "ironia", "coherencia").mapNotNull { o.d(it) }
                if (v.isEmpty()) null else t to v.average()
            }.toMap()
            humor = ComedyEngine.choose(lines.dropLast(1), lines.last(), alts.mapNotNull { it.s("texto") }, judged)
            if (humor.replaced) {
                lines = lines.dropLast(1) + humor.chosen.text
                cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook); qc = ScriptQuality.check(lines, plan, seconds, cues)
            }
            audit.humor = humor
        }
        audit.quality += "Revisión final: " + if (qc.ok) "sin problemas" else "${qc.issues.size} avisos (se muestran en la prueba del guion)"
        qc.issues.forEach { audit.quality += "  · $it" }
        return StagedScript.Story(title, plan, lines, cues, qc, claims, humor, sel?.let { "${it.skill.id}/${it.structure.id}" }, dirs, model.label, newIdea)
    }

    fun repairPrompt(lines: List<String>, problems: Map<Int, String>, facts: List<String>, grounding: Boolean): Pair<String, String> {
        val sys = "Eres editor de guiones para narración en español latinoamericano. Corriges sólo las líneas indicadas, sin inventar datos."
        val user = buildString {
            appendLine("Guion actual:")
            lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
            appendLine()
            appendLine("Corrige SOLO estas líneas (mantén su papel en la historia, su momento inicial si lo tienen y una longitud parecida):")
            problems.forEach { (i, p) -> appendLine("${i + 1}: $p") }
            if (facts.isNotEmpty()) { appendLine("Hechos verificados utilizables (id · texto):"); facts.forEach { appendLine("- $it") } }
            appendLine("Un dato sin respaldo se reescribe con un hecho verificado (indica su id en «hecho»" + (if (grounding) " o «web»" else "") + "), como hipótesis explícita o como ficción clara.")
            if (grounding) append("Responde SOLO con un objeto JSON {\"lineas\":[{\"n\":número,\"texto\":…,\"tipo\":…,\"hecho\":…}]}.")
            else append("Devuelve sólo las líneas corregidas.")
        }
        return sys to user
    }

    /** Llamada JSON registrada en la auditoría. Devuelve (respuesta, objeto) o null si falló. */
    private fun callJson(model: GeminiTextModel, audit: ScriptAudit, stage: String, sys: String, user: String, seed: Int, maxTokens: Int,
                         temperature: Double, schema: JsonObject): Pair<GeminiReply, JsonObject?>? {
        val r = try { model.call(sys, user, temperature, maxTokens, seed, schema) } catch (e: RemoteModelException) {
            audit.calls += LlmCall(stage, sys, user, "", maxTokens, temperature, model.lastStats, e.message)
            throw e
        }
        audit.calls += LlmCall(stage, sys, user, r.text, maxTokens, temperature, model.lastStats)
        val obj = GeminiText.extractJson(r.text)
        if (obj == null) audit.parser += "Llamada ${audit.calls.size}: la respuesta no era JSON válido"
        r.grounding.takeIf { it.isNotEmpty() }?.let { g -> audit.parser += "Búsqueda de Google: ${g.size} fragmentos respaldados · fuentes: " + g.flatMap { it.second }.distinctBy { it.uri }.take(6).joinToString { it.title } }
        return r to obj
    }
}
