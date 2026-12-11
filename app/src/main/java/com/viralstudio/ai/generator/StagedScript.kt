package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.Props
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.script.Guion
import com.viralstudio.ai.narrative.script.NarrativeCompiler
import com.viralstudio.ai.narrative.VoiceCueSpec
import com.viralstudio.ai.narrative.story.HookType
import com.viralstudio.ai.narrative.story.NarrativeDirector
import com.viralstudio.ai.narrative.story.QcReport
import com.viralstudio.ai.narrative.story.ScriptQuality
import com.viralstudio.ai.narrative.story.StoryFormat
import com.viralstudio.ai.narrative.story.StoryPlan
import com.viralstudio.ai.narrative.story.VisualDirector
import com.viralstudio.ai.narrative.story.VoiceDirector
import com.viralstudio.ai.narrative.story.ClaimGuard
import com.viralstudio.ai.narrative.story.ClaimReport
import com.viralstudio.ai.narrative.story.ComedyEngine
import com.viralstudio.ai.narrative.story.HumorReport
import com.viralstudio.ai.narrative.story.Roles
import com.viralstudio.ai.narrative.story.SkillLibrary
import com.viralstudio.ai.narrative.story.SkillSelection

/**
 * Generación por etapas pequeñas, pensada para un modelo de ~1,5 B parámetros:
 *
 *  A+B. **Guion**: el modelo escribe título y una frase narrada por escena (texto libre numerado).
 *  C+D. **Dirección**: el modelo elige, de listas CORTAS y relevantes, lugar, personaje, acción,
 *       expresión y objeto (o recurso 3D y cámara en médico) para cada escena.
 *  E.   **Compilación**: código determinista escribe el «guion compacto» (planos, movimientos,
 *       luz, transiciones, efectos, posiciones) y lo compila con [NarrativeCompiler] /
 *       [MedicalCompiler], que validan todo contra el catálogo real.
 *
 * Recuperación: se conservan las escenas válidas; si la respuesta se cortó se pide continuar
 * sólo lo que falta; si una escena de la dirección es incorrecta se pide corregir sólo esa
 * escena. Reintentos limitados. Si al final no hay narración del modelo, se informa del error:
 * nunca se rellena con plantillas.
 *
 * Nota: no se usa decodificación restringida por regex. Con el Qwen2.5 `.litertlm` probado, la
 * restricción de LiteRT-LM no admite espacios ni saltos de línea literales (los tokens llevan
 * el espacio pegado) y la generación se detiene tras «TITULO:». Ver docs/LOCAL_LLM.md.
 */
object StagedScript {
    const val STORY_TEMPERATURE = 0.7
    const val DIRECTION_TEMPERATURE = 0.2
    const val MAX_STORY_CALLS = 3
    const val MAX_DIRECTION_CALLS = 2

    fun sceneCount(kind: String, seconds: Int) =
        if (kind == "medico") (seconds / 6).coerceIn(3, 12) else (seconds / 5).coerceIn(3, 14)

    // ------------------------------------------------------------------ llamadas

    private fun call(model: TextModel, audit: ScriptAudit, stage: String, system: String, user: String, seed: Int, maxTokens: Int, temperature: Double): LlmCall {
        val c = try {
            val text = model.generate(system, user, null, seed, maxTokens, temperature)
            LlmCall(stage, system, user, text, maxTokens, temperature, model.lastStats)
        } catch (e: Throwable) {
            LlmCall(stage, system, user, "", maxTokens, temperature, model.lastStats, e.message ?: e.javaClass.simpleName)
        }
        audit.calls += c
        return c
    }

    /** Resultado de las etapas A+B. */
    data class StoryResult(val title: String?, val genre: String?, val scenes: List<String>)

    /**
     * Etapas A+B con recuperación: hasta [MAX_STORY_CALLS] llamadas. Conserva siempre las
     * escenas válidas ya obtenidas.
     */
    fun story(model: TextModel, audit: ScriptAudit, system: String, user: String, wanted: Int, seed: Int): StoryResult {
        val minOk = maxOf(2, (wanted * 0.6).toInt())
        val maxTokens = (wanted * 60 + 80).coerceAtMost(1000)
        var title: String? = null; var genre: String? = null
        val scenes = ArrayList<String>()
        var msg = user
        for (attempt in 0 until MAX_STORY_CALLS) {
            val c = call(model, audit, if (attempt == 0) "A+B. Guion y escenas" else "A+B. Recuperación del guion (${attempt})", system, msg, seed + attempt, maxTokens, STORY_TEMPERATURE)
            if (c.error != null) { audit.parser += "Llamada ${audit.calls.size}: ${c.finish}"; break }
            val truncated = c.truncated || (c.stats?.decodeTokens == null && ScriptParser.looksCut(c.response))
            val s = ScriptParser.story(c.response, wanted - scenes.size, truncated)
            audit.parser += s.notes.map { "Llamada ${audit.calls.size}: $it" }
            audit.rejected += s.rejected.map { "Llamada ${audit.calls.size}: $it" }
            if (title == null) title = s.title
            if (genre == null) genre = s.genre
            val before = scenes.size
            s.scenes.forEach { t -> if (scenes.none { Guion.norm(it) == Guion.norm(t) }) scenes += t }
            if (scenes.size >= minOk) break
            // Recuperación dirigida: sólo lo que falta.
            msg = if (scenes.isNotEmpty()) {
                user + "\n\nYa están escritas estas escenas (no las repitas):\n" + scenes.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n") +
                    "\nEscribe SOLO las escenas ${scenes.size + 1} a $wanted, con el mismo formato (número, punto y la frase)."
            } else {
                val why = when {
                    c.response.isBlank() -> "estaba vacía"
                    s.notes.any { "JSON" in it } -> "estaba en JSON"
                    else -> "no tenía escenas numeradas"
                }
                user + "\n\nTu respuesta anterior $why. Responde exactamente así, sin nada más:\nTITULO: ...\n1. ...\n2. ...\n3. ..."
            }
            if (scenes.size == before && attempt > 0 && scenes.isNotEmpty()) break
        }
        audit.found += scenes.mapIndexed { i, t -> "escena ${i + 1}: $t" }
        return StoryResult(title, genre, scenes)
    }

    /**
     * Etapas C+D: pide una línea `N: clave=valor` por escena; si faltan escenas o tienen
     * valores inexistentes, pide corregir SÓLO esas (una vez). Devuelve lo recibido por escena.
     */
    private fun direction(model: TextModel, audit: ScriptAudit, system: String, user: String, n: Int, seed: Int,
                          problems: (Map<Int, Map<String, String>>) -> Map<Int, String>, fixPrompt: (Map<Int, String>) -> String): Map<Int, Map<String, String>> {
        val maxTokens = (n * 40 + 60).coerceAtMost(800)
        val got = LinkedHashMap<Int, Map<String, String>>()
        var msg = user
        for (attempt in 0 until MAX_DIRECTION_CALLS) {
            val c = call(model, audit, if (attempt == 0) "C+D. Recursos y acciones" else "C+D. Corrección de escenas concretas", system, msg, seed + 17 + attempt, maxTokens, DIRECTION_TEMPERATURE)
            if (c.error != null) break
            val (d, notes) = ScriptParser.directions(c.response)
            audit.parser += notes.map { "Llamada ${audit.calls.size}: $it" }
            d.filterKeys { it in 1..n }.forEach { (k, v) -> if (attempt == 0 || k !in got || k in problems(got)) got[k] = v }
            val bad = problems(got)
            if (bad.isEmpty()) break
            if (attempt == 0) audit.parser += "Dirección con problemas en ${bad.size} escenas: " + bad.entries.joinToString("; ") { "${it.key}: ${it.value}" }
            msg = fixPrompt(bad)
        }
        return got
    }

    private const val NARRATIVE_DIR_EXAMPLE =
        "1: lugar=dormitorio; personaje=chica_joven; accion=despertar; cara=sorpresa; objeto=telefono\n" +
        "2: lugar=pasillo; personaje=chica_joven; accion=caminar; cara=miedo; objeto=ninguno"

    /** Prompt de dirección: escenas como «Escena N — texto» y respuesta «N: clave=valor» (no se parecen). */
    private fun directionPrompt(scenes: List<String>, lists: String, example: String, rule: String) = buildString {
        appendLine("Escenas del video:")
        scenes.forEachIndexed { i, t -> appendLine("Escena ${i + 1} — $t") }
        appendLine()
        appendLine("Listas de recursos (escribe el nombre exacto):")
        append(lists)
        appendLine()
        appendLine(rule)
        appendLine("Responde con ${scenes.size} líneas, una por escena, sin repetir el texto de la escena ni añadir nada más.")
        appendLine("Ejemplo de respuesta para 2 escenas:")
        append(example)
    }

    private fun fixPrompt(scenes: List<String>, bad: Map<Int, String>, lists: String, example: String) = buildString {
        appendLine("Escenas del video:")
        bad.keys.forEach { appendLine("Escena $it — ${scenes[it - 1]}") }
        appendLine()
        appendLine("Listas de recursos (escribe el nombre exacto):")
        append(lists)
        appendLine()
        appendLine("Problemas a corregir: " + bad.entries.joinToString("; ") { "escena ${it.key}: ${it.value}" } + ".")
        appendLine("Responde SOLO las líneas de esas escenas, sin repetir su texto. Ejemplo de formato:")
        append(example)
    }

    // ------------------------------------------------------------------ narrativo

    private val GENRE_LOOK = mapOf(
        "terror" to Triple("noche", "terror", listOf("grano", "vineta")),
        "hipotetico" to Triple("noche", "misterio", listOf("polvo")),
        "humor" to Triple("dia", "humor", emptyList()),
        "historia" to Triple("tarde", "calido", listOf("polvo")),
        "educativo" to Triple("dia", "neutral", emptyList()),
        "curiosidad" to Triple("dia", "neutral", emptyList()),
    )
    private val BASE_PROPS = listOf("telefono", "taza", "libro", "laptop", "reloj_pared", "despertador", "lampara", "puerta", "caja",
        "bombilla", "interrogacion", "exclamacion", "zzz", "icono_cerebro", "icono_corazon", "reloj_arena", "advertencia", "lupa")

    /** Objetos relevantes: los que menciona la narración + una base corta (no el catálogo entero). */
    fun relevantProps(scenes: List<String>): List<String> {
        val mentioned = scenes.flatMap { words(it) }.mapNotNull { Guion.resolve(it, Props.ALL.keys, NarrativeCompiler.PROP_SYN) }
        return (mentioned + BASE_PROPS).distinct().filter { it in Props.ALL }.take(22)
    }

    private fun words(s: String) = s.split(Regex("[^\\p{L}_]+")).filter { it.length >= 3 }

    private fun keyword(text: String, ids: Collection<String>, syn: Map<String, String>): String? =
        words(text).firstNotNullOfOrNull { Guion.resolve(it, ids, syn) }

    /** Acciones que muestran cada intención (sólo para romper repeticiones del modelo). */
    private val INTENT_ACTIONS = mapOf(
        "sorpresa" to listOf("sorpresa", "mirar"), "revelacion" to listOf("sorpresa", "senalar"), "miedo" to listOf("miedo", "mirar"),
        "suspenso" to listOf("mirar", "caminar"), "curiosidad" to listOf("pensar", "mirar"), "humor" to listOf("feliz", "senalar"),
        "entusiasmo" to listOf("feliz", "saludar"), "tristeza" to listOf("agotado", "sentarse"), "calma" to listOf("sentarse", "beber"),
        "seriedad" to listOf("pensar", "hablar"), "urgencia" to listOf("correr", "usar_telefono"), "ironia" to listOf("senalar", "pensar"),
    )

    /** Rótulo corto sin cortar palabras a la mitad. */
    fun shortCaption(t: String, max: Int): String {
        if (t.length <= max) return t
        val cut = t.take(max + 1).substringBeforeLast(' ').trimEnd(',', ';', ':', ' ')
        return (if (cut.length >= max / 2) cut else t.take(max)) + "…"
    }

    /** Prompt de la etapa A según el plan del [NarrativeDirector] (formato, gancho, ejemplo de otro tema). */
    fun narrativePrompts(idea: String, genre: String, seconds: Int, avoid: List<String>, angle: String? = null, seed: Int = 1): Pair<String, String> =
        NarrativeDirector.prompt(NarrativeDirector.plan(idea, genre, seconds, seed), idea, avoid)

    const val REPAIR_TEMPERATURE = 0.5

    /** Resultado de A+B+QC: líneas finales, plan ajustado, intenciones de voz e informe. */
    data class Story(
        val title: String?, val plan: StoryPlan, val lines: List<String>, val cues: List<VoiceCueSpec>, val qc: QcReport,
        /** Afirmaciones clasificadas y su respaldo (null = sin biblioteca de hechos). */
        val claims: ClaimReport? = null,
        val humor: HumorReport? = null,
        /** Skill y estructura usadas («hipotetico/supervivencia»). */
        val skill: String? = null,
        /** Dirección ya decidida por el proveedor (Gemini la da junto al guion): no se llama al modelo para C+D. */
        val directions: Map<Int, Map<String, String>>? = null,
        val provider: String = "",
        /** Idea que propuso el propio modelo en la MISMA solicitud del guion (cuando no se dio ninguna). */
        val idea: String? = null,
    )

    /**
     * A+B con el director narrativo + control de calidad + reparación SÓLO de las líneas
     * marcadas (una llamada). Se usa también para regenerar una escena desde la pantalla de prueba.
     */
    fun writeStory(model: TextModel, audit: ScriptAudit, idea: String, genre: String, seconds: Int, avoid: List<String>, seed: Int,
                   recent: List<StoryFormat> = emptyList(), recentHooks: List<HookType> = emptyList(),
                   library: SkillLibrary? = null, recentStructures: List<String> = emptyList()): Story? {
        var plan0 = NarrativeDirector.plan(idea, genre, seconds, seed, recent, recentHooks)
        val sel = library?.select(plan0, idea, seed, remote = false, recentStructures = recentStructures, recentHooks = recentHooks)
        val extra = sel?.let { library.compactRules(it) }.orEmpty()
        if (sel != null) {
            plan0 = sel.plan
            audit.skill += "${sel.skill.name} · estructura «${sel.structure.name}» · gancho ${sel.hook.label}"
            audit.skill += "Referencia (otro tema): " + sel.references.joinToString { "«${it.title}» (${it.id})" }
            if (sel.facts.isNotEmpty()) audit.skill += "Hechos verificados enviados: " + sel.facts.take(3).joinToString { it.id }
        }
        audit.plan += "Formato: ${plan0.format.label} — ${plan0.reason}"
        audit.plan += "Gancho: ${plan0.hook.label} · género: ${plan0.genre} · ${plan0.lines} líneas · ${if (plan0.fiction) "ficción" else "divulgación"}" +
            (plan0.protagonist?.let { " · protagonista $it" } ?: "") + " · ejemplo de otro tema: «${plan0.example.title}»"
        if (plan0.temporal) audit.plan += "Momentos: " + plan0.timeLabels.filterNotNull().joinToString(" → ")
        val (sys, user) = NarrativeDirector.prompt(plan0, idea, avoid, extra = extra)
        val st = story(model, audit, sys, user, plan0.lines, seed)
        if (st.scenes.isEmpty()) return null
        var lines = st.scenes.toList()
        var plan = NarrativeDirector.fit(plan0, lines.size)
        if (plan.lines != plan0.lines) audit.plan += "El modelo dio ${lines.size} líneas de ${plan0.lines}; papeles y momentos se repartieron de nuevo."
        // Gancho hipotético: si el modelo no planteó la pregunta y falta una línea, la pregunta es la idea.
        if (plan.hook == HookType.PREGUNTA && '?' !in lines[0] && lines.size < plan0.lines && NarrativeDirector.isHypothetical(idea)) {
            lines = listOf(NarrativeDirector.asQuestion(idea)) + lines
            plan = NarrativeDirector.fit(plan0, lines.size)
            audit.plan += "Se añadió la pregunta de la idea como gancho (el modelo no la escribió)."
        }
        var fixed = ScriptQuality.fixLabels(lines, plan)
        fixed.forEachIndexed { i, l -> if (l != lines[i]) audit.quality += "Línea ${i + 1}: momento corregido sin modelo → «$l»" }
        // Copia masiva del ejemplo: reparar línea a línea no sirve (medido con Qwen 1,5 B); se
        // escribe UNA vez más sin ejemplo y se queda el borrador con menos problemas.
        val first = ScriptQuality.check(fixed, plan, seconds)
        val copied = first.issues.count { it.code == "copia" }
        val weak = first.flagged.size
        if (copied >= maxOf(2, (fixed.size * 0.4f).toInt()) || weak >= maxOf(3, (fixed.size + 1) / 2) || fixed.size < plan0.lines * 0.75f) {
            audit.quality += if (copied >= 2) "El borrador copia el ejemplo en $copied líneas: se escribe de nuevo sin ejemplo."
                else "El borrador tiene problemas en $weak de ${fixed.size} líneas (o le faltan líneas): se escribe de nuevo sin ejemplo."
            val (s2, u2) = NarrativeDirector.prompt(plan0, idea, avoid, withExample = false, extra = extra)
            val alt = story(model, audit, s2, u2, plan0.lines, seed + 101)
            if (alt.scenes.size >= 3) {
                val p2 = NarrativeDirector.fit(plan0, alt.scenes.size)
                val f2 = ScriptQuality.fixLabels(alt.scenes, p2)
                val bad1 = ScriptQuality.check(fixed, plan, seconds).issues.count { it.repairable }
                val bad2 = ScriptQuality.check(f2, p2, seconds).issues.count { it.repairable }
                if (bad2 < bad1) { fixed = f2; plan = p2; audit.quality += "Se usa el borrador sin ejemplo ($bad1 → $bad2 problemas)." }
                else audit.quality += "El borrador sin ejemplo no era mejor ($bad1 → $bad2); se conserva el primero."
            }
        }
        lines = fixed
        var cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
        var qc = ScriptQuality.check(lines, plan, seconds, cues)
        audit.quality += "Revisión inicial: " + if (qc.ok) "sin problemas" else "${qc.issues.size} avisos"
        qc.issues.forEach { audit.quality += "  · $it" }
        if (qc.flagged.isNotEmpty()) {
            val (rs, ru) = ScriptQuality.repairPrompt(lines, qc, plan, idea)
            val c = call(model, audit, "QC. Reparación de las líneas ${qc.flagged.sorted().joinToString(", ") { "${it + 1}" }}", rs, ru, seed + 7,
                (qc.flagged.size * 60 + 40).coerceAtMost(600), REPAIR_TEMPERATURE)
            if (c.error == null) {
                val (out, notes) = ScriptQuality.applyRepair(lines, qc, c.response, plan, seconds)
                audit.quality += notes
                lines = out
            } else audit.quality += "La reparación falló (${c.finish}); se conserva el guion."
            cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
            qc = ScriptQuality.check(lines, plan, seconds, cues)
            audit.quality += "Revisión final: " + if (qc.ok) "sin problemas" else "${qc.issues.size} avisos (se muestran en la prueba del guion)"
            qc.issues.forEach { audit.quality += "  · $it" }
        }
        // Remates alternativos (humor): una llamada con varios remates y evaluación.
        var humor: HumorReport? = null
        if (plan.roles.lastOrNull() == Roles.REMATE && lines.size >= 3) {
            val (hs, hu) = ComedyEngine.alternativesPrompt(lines, 3)
            val c = call(model, audit, "Humor. Remates alternativos", hs, hu, seed + 29, 160, 0.9)
            val alts = if (c.error == null) ComedyEngine.parseAlternatives(c.response) else emptyList()
            humor = ComedyEngine.choose(lines.dropLast(1), lines.last(), alts)
            if (humor.replaced) {
                lines = lines.dropLast(1) + humor.chosen.text
                cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
                qc = ScriptQuality.check(lines, plan, seconds, cues)
            }
            audit.humor = humor
        }
        // Afirmaciones: clasificar, exigir respaldo, corregir (modelo y luego hechos verificados).
        var claims: ClaimReport? = null
        if (library != null) {
            val r = guardClaims(model, audit, library, sel, idea, lines, plan.genre, plan.fiction, seed)
            if (r.first != lines) {
                lines = r.first
                cues = VoiceDirector.cues(lines, plan.roles, plan.genre, plan.hook)
                qc = ScriptQuality.check(lines, plan, seconds, cues)
            }
            claims = r.second
        }
        return Story(st.title, plan, lines, cues, qc, claims, humor, sel?.let { "${it.skill.id}/${it.structure.id}" }, provider = model.label)
    }

    /** Respuesta «N. frase» → mapa (base 0). */
    fun numbered(text: String): Map<Int, String> = text.lines().mapNotNull { l ->
        Regex("^\\s*(\\d+)[.):-]\\s*(.+)$").find(l.trim())?.let { m -> (m.groupValues[1].toInt() - 1) to m.groupValues[2].trim().trim('"', '«', '»') }
    }.toMap()

    /**
     * Control de afirmaciones con el modelo local: clasifica por reglas, pide UNA corrección de
     * las líneas sin respaldo y, si sigue sin respaldo, sustituye por el hecho verificado que trate
     * lo mismo. Lo que quede sin respaldo bloquea la exportación automática.
     */
    fun guardClaims(model: TextModel?, audit: ScriptAudit, library: SkillLibrary, sel: SkillSelection?, idea: String, lines0: List<String>,
                    genre: String, fiction: Boolean, seed: Int): Pair<List<String>, ClaimReport> {
        var lines = lines0
        val facts = library.facts
        var rep = ClaimGuard.check(lines, genre, facts)
        if (rep.blocked && model != null) {
            val useful = (sel?.facts.orEmpty() + library.relevantFacts(idea + " " + rep.unsupported.joinToString(" ") { it.text }, 6)).distinctBy { it.id }
            val (s, u) = ClaimGuard.repairPrompt(lines, rep, useful, fiction)
            val c = call(model, audit, "Datos. Corrección de afirmaciones sin respaldo (líneas ${rep.unsupported.joinToString { "${it.line + 1}" }})", s, u, seed + 41,
                (rep.unsupported.size * 60 + 40).coerceAtMost(500), 0.3)
            if (c.error == null) {
                val fixed = numbered(c.response)
                val bad = rep.unsupported.map { it.line }.toSet()
                val out = lines.toMutableList()
                fixed.forEach { (i, t) -> if (i in bad && t.split(' ').size >= 4) { audit.claimLog += "Línea ${i + 1}: «${out[i]}» → «$t» (corregida por el modelo)"; out[i] = t } }
                lines = out
                rep = ClaimGuard.check(lines, genre, facts)
            } else audit.claimLog += "La corrección de datos falló (${c.finish})."
        }
        if (rep.blocked) {
            val (out, notes) = ClaimGuard.correctWithFacts(lines, rep, facts)
            if (notes.isNotEmpty()) { audit.claimLog += notes; lines = out; rep = ClaimGuard.check(lines, genre, facts) }
        }
        if (rep.blocked) audit.claimLog += "Quedan ${rep.unsupported.size} afirmaciones sin respaldo: el guion NO se exporta automáticamente (requiere revisión y aprobación manual)."
        audit.claims = rep
        return lines to rep
    }

    fun narrative(model: TextModel, idea: String, genre: String, seconds: Int, opt: NarrativeCompiler.Options,
                  avoid: List<String> = emptyList(), angle: String? = null, seed: Int = 1,
                  recent: List<StoryFormat> = emptyList(), recentHooks: List<HookType> = emptyList()): Pair<NarrativeCompiler.Result?, ScriptAudit> =
        narrative(QwenLocalScriptProvider(model, null), idea, genre, seconds, opt, avoid, angle, seed, recent, recentHooks)

    fun narrative(provider: ScriptProvider, idea: String, genre: String, seconds: Int, opt: NarrativeCompiler.Options,
                  avoid: List<String> = emptyList(), angle: String? = null, seed: Int = 1,
                  recent: List<StoryFormat> = emptyList(), recentHooks: List<HookType> = emptyList(),
                  recentStructures: List<String> = emptyList()): Pair<NarrativeCompiler.Result?, ScriptAudit> {
        val audit = ScriptAudit("narrativo 2D/2.5D", idea)
        audit.provider = provider.label
        if (angle != null) audit.plan += "Enfoque del lote «$angle» ignorado: la estructura la decide el director narrativo."
        val st = provider.story(audit, idea, genre, seconds, avoid, seed, recent, recentHooks, recentStructures)
        if (st == null) {
            audit.result = "ERROR: el modelo no produjo ninguna escena utilizable"
            return null to audit
        }
        val realIdea = st.idea ?: idea
        val r = compileStory(if (st.directions != null) null else provider.model, audit, realIdea, st, seconds, opt.copy(idea = realIdea), seed, st.directions)
        return r to audit
    }

    /** C+D (recursos, con el modelo) + E (dirección visual y compilación deterministas). */
    fun compileStory(model: TextModel?, audit: ScriptAudit, idea: String, st: Story, seconds: Int, opt: NarrativeCompiler.Options, seed: Int,
                     directions: Map<Int, Map<String, String>>? = null): NarrativeCompiler.Result {
        val g = st.plan.genre
        val lines = st.lines
        // C+D
        val props = relevantProps(lines)
        val lists = buildString {
            appendLine("lugar: ${Sets.ALL.keys.joinToString(", ")}")
            appendLine("personaje: ${CharacterPresets.ALL.keys.joinToString(", ")}")
            appendLine("accion: ${Actions.ALL.keys.joinToString(", ")}")
            appendLine("cara: ${Face.EXPRESSIONS.keys.joinToString(", ")}")
            appendLine("objeto: ninguno, ${props.joinToString(", ")}")
        }
        val ok: (Map<String, String>) -> String? = { f ->
            val probs = listOfNotNull(
                f["lugar"].let { if (it == null) "falta lugar" else if (Guion.resolve(it, Sets.ALL.keys, NarrativeCompiler.SET_SYN) == null) "lugar «$it» no existe" else null },
                f["accion"]?.let { if (Guion.resolve(it, Actions.ALL.keys, NarrativeCompiler.ACTION_SYN) == null) "accion «$it» no existe" else null },
                f["personaje"]?.let { if (Guion.resolve(it, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN) == null) "personaje «$it» no existe" else null },
            )
            probs.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }
        val dir = directions ?: if (model == null) emptyMap() else {
            val dSys = "Eres director de animación. Para cada escena eliges recursos SOLO de las listas dadas, escribiendo el nombre exacto."
            val rule = "Usa el mismo personaje en todas las escenas salvo que el texto hable de otra persona. La acción muestra lo que cuenta la frase."
            val dUser = directionPrompt(lines, lists, NARRATIVE_DIR_EXAMPLE, rule)
            direction(model, audit, dSys, dUser, lines.size, seed,
                problems = { got -> (1..lines.size).mapNotNull { k -> (got[k]?.let(ok) ?: if (k !in got) "falta la línea" else null)?.let { k to it } }.toMap() },
                fixPrompt = { bad -> fixPrompt(lines, bad, lists, NARRATIVE_DIR_EXAMPLE) })
        }
        audit.directions = dir

        // E: dirección final determinista (con alternativas coherentes y registradas)
        val (hora, animo, fx) = GENRE_LOOK[g] ?: GENRE_LOOK.getValue("curiosidad")
        var lastSet: String? = null; var lastPreset: String? = null
        val mainPreset = dir.values.mapNotNull { f -> f["personaje"]?.let { Guion.resolve(it, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN) } }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val cast = LinkedHashMap<String, String>() // preset → nombre en el guion
        val sceneLines = ArrayList<String>()
        val moves = ArrayList<String>()
        val actions = ArrayList<String>()
        val visual = ArrayList<String>()
        audit.visual.clear()
        lines.forEachIndexed { i, narr ->
            val k = i + 1
            val f = dir[k].orEmpty()
            if (f.isEmpty() && model != null) audit.fallbacks += "Escena $k: el modelo no dio dirección; se dedujo del texto y de la escena anterior."
            fun res(field: String, ids: Collection<String>, syn: Map<String, String>, what: String, deflt: () -> String?): String? {
                val v = f[field]
                if (v != null && Guion.norm(v) in setOf("ninguno", "ninguna", "nada", "none", "no")) return null
                v?.let { Guion.resolve(it, ids, syn) }?.let { return it }
                if (v != null) audit.unknownResources += "Escena $k: $what «$v» no existe en la biblioteca"
                return (keyword(narr, ids, syn) ?: deflt())?.also { if (v != null || field != "objeto") audit.fallbacks += "Escena $k: $what → «$it» (${if (v == null) "no indicado" else "alternativa"})" }
            }
            val set = res("lugar", Sets.ALL.keys, NarrativeCompiler.SET_SYN, "lugar") { lastSet ?: if (hora == "noche") "dormitorio" else "sala" }!!
            val asked = res("personaje", CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN, "personaje") { lastPreset ?: mainPreset ?: "chica_joven" }!!
            val named = keyword(narr, CharacterPresets.ALL.keys, NarrativeCompiler.PRESET_SYN)
            val preset = when {
                mainPreset == null || asked == mainPreset -> asked
                named != null -> named
                else -> mainPreset.also { audit.fallbacks += "Escena $k: personaje «$asked» → protagonista «$it» (el texto no menciona a otra persona)" }
            }
            val role = st.plan.roles.getOrNull(i)
            val cue = st.cues.getOrNull(i)
            val label = st.plan.timeLabels.getOrNull(i)
            var action = res("accion", Actions.ALL.keys, NarrativeCompiler.ACTION_SYN, "acción") { if (i == 0) "sorpresa" else "hablar" }!!
            // Variedad visual: la misma acción tres veces seguidas se cambia por una que exprese la intención.
            if (actions.size >= 2 && actions.takeLast(2).all { it == action }) {
                val alt = INTENT_ACTIONS[cue?.intent].orEmpty().firstOrNull { it != action && it in Actions.ALL } ?: listOf("mirar", "pensar", "senalar").first { it != action }
                audit.fallbacks += "Escena $k: acción «$action» repetida tres veces → «$alt» (intención ${cue?.intent ?: "-"})"
                action = alt
            }
            actions += action
            val propWordRaw = f["objeto"]
            val prop = propWordRaw?.let { _ -> res("objeto", Props.ALL.keys, NarrativeCompiler.PROP_SYN, "objeto") { null } }
            val shot = VisualDirector.shot(i, lines.size, role, cue, g, narr, label, st.plan.fiction, moves,
                propWord = prop?.let { p -> words(narr).firstOrNull { Guion.resolve(it, listOf(p), NarrativeCompiler.PROP_SYN) == p } })
            val face = res("cara", Face.EXPRESSIONS.keys, NarrativeCompiler.FACE_SYN, "expresión") { shot.face }
            moves += shot.mov
            lastSet = set; lastPreset = preset
            val name = cast.getOrPut(preset) { "p${cast.size + 1}" }
            val fxNow = (fx + shot.fx + if (g == "terror" && i % 2 == 1) listOf("parpadeo") else emptyList()).distinct().take(3)
            visual += "$set/$action"
            audit.visual += "Escena $k [${role ?: "-"} · ${cue?.intent ?: "-"}]: $preset en $set, $action" + (face?.let { ", cara $it" } ?: "") +
                (prop?.let { ", objeto $it en ${"%.2f".format(java.util.Locale.ROOT, shot.appear)}" } ?: "") + " · ${shot.why}"
            sceneLines += buildString {
                appendLine("ESCENA: lugar=$set; hora=$hora; animo=$animo; plano=${shot.plano}; mov=${shot.mov}" +
                    (if (fxNow.isNotEmpty()) "; fx=${fxNow.joinToString(",")}" else "") + (shot.trans?.let { "; trans=$it" } ?: "") + (role?.let { "; rol=$it" } ?: ""))
                appendLine("ACCION: $name; hace=$action" + (face?.let { "; cara=$it" } ?: "") + (shot.beat?.let { "; luego=$it" } ?: ""))
                prop?.let { appendLine("OBJETO: $it; anim=aparecer; aparece=${"%.2f".format(java.util.Locale.ROOT, shot.appear)}") }
                when {
                    i == 0 -> appendLine("TEXTO: gancho | ${shortCaption(st.title ?: idea, 40)}")
                    shot.caption != null -> appendLine("TEXTO: ${shot.caption.first} | ${shot.caption.second}")
                }
                appendLine("NARRA: $narr")
                cue?.let { c -> append("VOZ: intencion=${c.intent}; intensidad=${c.intensity}; ritmo=${c.pace}; antes=${c.pauseBefore}; despues=${c.pauseAfter}" +
                    (if (c.emphasis.isNotEmpty()) "; enfasis=${c.emphasis.joinToString(",")}" else "")) }
            }.trimEnd()
        }
        // Correspondencia visual en el informe de calidad (no se repara con el modelo).
        ScriptQuality.check(lines, st.plan, seconds, st.cues, visual).issues.filter { it.code == "visual" }.forEach { audit.quality += "  · $it" }
        val script = buildString {
            appendLine("TITULO: ${st.title ?: idea.take(60)}")
            appendLine("GENERO: $g")
            appendLine("PLAN: formato=${st.plan.format.id}; gancho=${st.plan.hook.id}; ficcion=${if (st.plan.fiction) "si" else "no"}; motivo=${st.plan.reason.replace(';', ',')}")
            appendLine("REPARTO: " + cast.entries.joinToString("; ") { "${it.value}=${it.key}" })
            append(sceneLines.joinToString("\n"))
        }
        if (st.title == null) audit.fallbacks += "El modelo no escribió TITULO; se usó la idea."
        val r = NarrativeCompiler.compile(script, opt)
        audit.validation += r.errors
        audit.result = if (r.ok) "OK: ${r.project!!.scenes.size} escenas compiladas" else "ERROR de validación: ${r.errors.take(3).joinToString("; ")}"
        audit.parser.removeAll { it.startsWith("Guion compacto compilado:") }
        audit.parser += "Guion compacto compilado:\n$script"
        return r.copy(warnings = (audit.fallbacks + r.warnings).distinct())
    }

    // ------------------------------------------------------------------ médico

    /** Ganchos posibles en médico (no siempre una pregunta). */
    private val MEDICAL_HOOKS = listOf(HookType.AFIRMACION, HookType.CONSECUENCIA, HookType.PREGUNTA, HookType.CONTRADICCION)

    fun medicalPrompts(idea: String, topic: MedicalTopic, seconds: Int, avoid: List<String>, angle: String?, seed: Int = 1,
                       skillRules: List<String> = emptyList()): Pair<String, String> {
        val n = sceneCount("medico", seconds)
        val system = "Eres divulgador médico para videos cortos en español latinoamericano. Tono claro y riguroso. " +
            "Usas SOLO los hechos verificados que te dan; no añades cifras ni datos nuevos ni das instrucciones de tratamiento."
        val user = buildString {
            appendLine("Tema: ${topic.titulo}")
            appendLine("Idea: ${idea.trim()}")
            angle?.let { appendLine("Enfoque: $it") }
            if (avoid.isNotEmpty()) appendLine("No repitas estos títulos: ${avoid.joinToString(" | ").take(300)}")
            appendLine("Hechos verificados:")
            topic.hechos.forEach { appendLine("- $it") }
            appendLine("Escribe la narración de un video de unos $seconds segundos, basada sólo en esos hechos y en orden lógico.")
            appendLine("Escribe exactamente $n frases (de 10 a 22 palabras) en un solo párrafo, como una cadena de causa y consecuencia: cada frase es UNA etapa concreta del proceso (qué célula, tejido u órgano actúa y qué provoca), en orden.")
            val hook = MEDICAL_HOOKS[Math.floorMod(seed, MEDICAL_HOOKS.size)]
            appendLine("La primera frase es el gancho: ${hook.instruction.removePrefix("La línea 1 ").removePrefix("Gancho: ")}")
            appendLine("Como máximo una pregunta en todo el texto. La última recomienda consultar a un profesional de la salud si hay dudas.")
            skillRules.forEach { appendLine(it) }
            appendLine("Responde SOLO con estas dos líneas:")
            appendLine("TITULO: título corto")
            append("HISTORIA: el párrafo con las $n frases")
        }
        return system to user
    }

    fun medical(model: TextModel, idea: String, knowledge: MedicalKnowledge, library: AssetLibrary, seconds: Int, opt: MedicalCompiler.Options,
                avoid: List<String> = emptyList(), angle: String? = null, seed: Int = 1, skills: SkillLibrary? = null): Pair<MedicalCompiler.Result?, ScriptAudit> {
        val audit = ScriptAudit("médico 3D", idea)
        audit.provider = model.label
        val topic = knowledge.find(idea) ?: run {
            audit.result = "ERROR: no hay datos médicos verificados para esta idea (no se llamó al modelo)"
            return MedicalCompiler.Result(null, null, emptyList(), listOf("No hay datos médicos verificados para esta idea. Temas disponibles: ${knowledge.temas.joinToString { it.titulo }}.")) to audit
        }
        val n = sceneCount("medico", seconds)
        val medSkill = skills?.skillFor("medico")
        val rules = medSkill?.let { sk ->
            audit.skill += "${sk.name} (${sk.instructions.size} instrucciones; se envían 3)"
            sk.instructions.take(3)
        }.orEmpty()
        val (sys, user) = medicalPrompts(idea, topic, seconds, avoid, angle, seed, rules)
        val st0 = story(model, audit, sys, user, n, seed)
        if (st0.scenes.isEmpty()) { audit.result = "ERROR: el modelo no produjo ninguna escena utilizable"; return null to audit }
        // Afirmaciones médicas: todas deben estar en los hechos verificados (o se corrigen o se bloquea).
        val st = if (skills != null) {
            val (lines, _) = guardClaims(model, audit, skills, null, idea + " " + topic.titulo, st0.scenes, "medico", false, seed)
            st0.copy(scenes = lines)
        } else st0

        // Control de calidad (sin reparación: los hechos vienen verificados del tema). Las cifras
        // del tema son verificadas, así que ese aviso no aplica aquí.
        val mPlan = NarrativeDirector.fit(NarrativeDirector.plan(idea, "educativo", seconds, seed), st.scenes.size)
            .copy(genre = "medico", hook = MEDICAL_HOOKS[Math.floorMod(seed, MEDICAL_HOOKS.size)], roles = VoiceDirector.medicalRoles(st.scenes.size))
        ScriptQuality.check(st.scenes, mPlan, seconds).issues.filter { it.code !in setOf("cifra", "verificar", "copia") }
            .let { qi -> audit.quality += "Revisión del guion médico: " + if (qi.isEmpty()) "sin problemas" else "${qi.size} avisos"; qi.forEach { audit.quality += "  · $it" } }
        val resources = topic.recursos
        val short = resources.associateBy { it.substringAfter('.') }
        fun resolveRes(v: String): String? = Guion.norm(v).let { w -> resources.firstOrNull { it == w } ?: Guion.resolve(w.substringAfter('.'), short.keys)?.let { short.getValue(it) } }
        val lists = "recurso: ${short.keys.joinToString(", ")}\ncamara: ${MedicalCompiler.CAMERA_MOVES.joinToString(", ")}\n"
        val medEx = "1: recurso=${short.keys.first()}; camara=acercar; rotulo=${topic.titulo.split(' ').take(2).joinToString(" ")}\n" +
            "2: recurso=${short.keys.elementAt(1 % short.size)}; camara=orbita; rotulo=${short.keys.elementAt(1 % short.size).replace('_', ' ')}"
        val dUser = directionPrompt(st.scenes, lists, medEx, "Elige el recurso 3D que mejor ilustra cada escena y un rótulo de 1 a 3 palabras.")
        val dir = direction(model, audit, "Eres director de animación médica 3D. Eliges recursos SOLO de las listas, con el nombre exacto.", dUser, st.scenes.size, seed,
            problems = { got -> (1..st.scenes.size).mapNotNull { k ->
                val f = got[k]
                when { f == null -> k to "falta la línea"; f["recurso"]?.let(::resolveRes) == null -> k to "recurso «${f["recurso"] ?: ""}» no existe"; else -> null }
            }.toMap() },
            fixPrompt = { bad -> fixPrompt(st.scenes, bad, lists, medEx) })

        val script = buildString {
            appendLine("TEMA: ${topic.id}")
            appendLine("TITULO: ${st.title ?: topic.titulo}")
            st.scenes.forEachIndexed { i, narr ->
                val k = i + 1; val f = dir[k].orEmpty()
                // Lo que NOMBRA la frase manda: «las plaquetas…» muestra plaquetas aunque el modelo eligiera otra cosa.
                val named = words(narr).firstNotNullOfOrNull { w -> Guion.resolve(w, short.keys)?.let { short.getValue(it) } }
                val chosen = f["recurso"]?.let { v -> resolveRes(v).also { if (it == null) audit.unknownResources += "Escena $k: recurso «$v» no existe en el tema" } }
                if (named != null && chosen != null && named != chosen) audit.fallbacks += "Escena $k: recurso «$chosen» → «$named» (la frase lo nombra)"
                val r = (named ?: chosen)
                    ?: (words(narr).firstNotNullOfOrNull { w -> Guion.resolve(w, short.keys)?.let { short.getValue(it) } } ?: resources[i % resources.size])
                        .also { audit.fallbacks += "Escena $k: recurso → «$it» (${if (f["recurso"] == null) "no indicado" else "alternativa"}, deducido del texto o del tema)" }
                val cam = f["camara"]?.let { Guion.resolve(it, MedicalCompiler.CAMERA_MOVES) } ?: MedicalCompiler.CAMERA_MOVES[i % MedicalCompiler.CAMERA_MOVES.size]
                val label = f["rotulo"]?.take(30)?.replace(';', ' ')
                appendLine("ESCENA: recurso=$r; camara=$cam" + (label?.let { "; rotulo=$it" } ?: ""))
                appendLine("NARRA: $narr")
            }
        }
        if (st.title == null) audit.fallbacks += "El modelo no escribió TITULO; se usó el del tema."
        val r = MedicalCompiler.compile(script, knowledge, library, opt)
        audit.validation += r.errors
        audit.result = if (r.ok) "OK: ${r.project!!.scenes.size} escenas 3D compiladas" else "ERROR de validación: ${r.errors.take(3).joinToString("; ")}"
        audit.parser += "Guion compacto compilado:\n$script"
        return r.copy(warnings = (audit.fallbacks + r.warnings).distinct()) to audit
    }
}
