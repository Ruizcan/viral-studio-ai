package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterPresets
import kotlinx.serialization.json.Json

/**
 * Primer paso de toda producción: interpreta la idea y decide el formato audiovisual (una de
 * las [ProductionSkills]) antes de escribir una sola línea. La elección es automática y
 * explicable ([Brief.reasons]); el usuario no tiene que configurar nada.
 */
object CreativeDirector {
    class Brief(
        val idea: String,
        val skill: ProductionSkill,
        /** Si la idea es una pregunta «¿Qué pasaría si…?», el guion debe empezar EXACTAMENTE con ella. */
        val questionFirst: String?,
        val scores: List<Pair<String, Int>>,
        val reasons: List<String>,
    )

    private val QUESTION = Regex("^(¿\\s*)?(que|qué) (pasaria|pasaría|pasa|ocurriria|ocurriría|sucederia|sucedería) (si|cuando)\\b", RegexOption.IGNORE_CASE)

    fun question(idea: String): String? {
        val t = idea.trim().trimEnd('.', '!')
        if (!QUESTION.containsMatchIn(t)) return null
        val body = t.trimStart('¿', ' ').trimEnd('?', ' ')
        return "¿" + body.replaceFirstChar { it.uppercase() } + "?"
    }

    fun direct(idea: String, prefer: String? = null): Brief {
        ProductionSkills.of(prefer)?.let { return Brief(idea, it, question(idea), emptyList(), listOf("Formato elegido por el usuario: ${it.label}.")) }
        val n = " " + ShotComposer.norm(idea) + " "
        val q = question(idea)
        val scores = ProductionSkills.ALL.map { s ->
            var sc = s.cues.count { c -> ShotComposer.norm(c).let { w -> w.isNotBlank() && (" $w" in n || n.contains(w)) } } * 3
            if (q != null) sc += when (s.id) { "situacion_hipotetica" -> 4; "supervivencia_hipotetica", "simulacion_anatomica", "transformacion_corporal", "progresion_temporal", "efecto_domino" -> 1; else -> 0 }
            s.id to sc
        }.sortedByDescending { it.second }
        val best = scores.first().takeIf { it.second > 0 }?.first
        val skill = ProductionSkills.of(best) ?: ProductionSkills.of(if (q != null) "situacion_hipotetica" else "giro_inesperado")!!
        val hits = skill.cues.filter { c -> ShotComposer.norm(c).let { it.isNotBlank() && n.contains(it) } }
        val reasons = buildList {
            if (hits.isNotEmpty()) add("La idea contiene ${hits.take(4).joinToString { "«$it»" }}: encaja con ${skill.label.lowercase()}.")
            else add("Ninguna pista clara en la idea: se usa ${skill.label.lowercase()} como formato por defecto.")
            if (q != null) add("Es una pregunta hipotética: el guion empezará exactamente con «$q».")
            scores.getOrNull(1)?.takeIf { it.second > 0 }?.let { add("Alternativa considerada: ${ProductionSkills.of(it.first)?.label ?: it.first}.") }
        }
        return Brief(idea, skill, q, scores, reasons)
    }

    // ---------------------------------------------------------------------------------------
    /** Prompts (sistema, usuario) para que Qwen o Gemini escriban el STORYBOARD de la producción. */
    fun prompts(brief: Brief, seconds: Int = 35, avoid: List<String> = emptyList()): Pair<String, String> {
        val s = brief.skill
        val system = buildString {
            appendLine("Eres director creativo y guionista de videos verticales cortos en español latinoamericano.")
            appendLine("Escribes producciones audiovisuales completas: guion actuado + storyboard plano a plano.")
            appendLine("Responde SOLO con un objeto JSON válido, sin texto antes ni después, sin markdown.")
        }
        val user = buildString {
            appendLine("IDEA: ${brief.idea}")
            appendLine("DURACIÓN: unos $seconds segundos de voz (6 a 8 planos).")
            appendLine()
            appendLine("FORMATO: ${s.label} — ${s.description}")
            appendLine("Narrador: ${s.narrator}")
            appendLine("Estructura: " + s.structure.joinToString(" | "))
            appendLine("Ganchos: " + s.hooks.joinToString(" | "))
            appendLine("Emoción: " + s.emotion.joinToString(" | "))
            appendLine("Calidad: " + s.quality.joinToString(" | "))
            appendLine("PROHIBIDO: " + (s.avoid + listOf("intros innecesarias", "preguntas repetidas", "moralejas", "datos inventados", "relleno", "nombres propios al azar", "personajes que sólo hablan o mueven los brazos")).joinToString("; "))
            if (avoid.isNotEmpty()) appendLine("No repitas: " + avoid.joinToString("; "))
            appendLine()
            appendLine("EJEMPLO DE TONO (no lo copies, escribe algo original sobre la IDEA):")
            appendLine(s.examples.first())
            appendLine()
            appendLine("REGLAS DEL GUION (campo script):")
            if (brief.questionFirst != null) appendLine("- La PRIMERA frase hablada debe ser exactamente: ${brief.questionFirst}")
            else if (s.creativeHook) appendLine("- Empieza con un gancho propio del formato, nunca con «hola» ni «¿sabías que…?».")
            appendLine("- Etiquetas de actuación entre corchetes antes de la frase (no se leen): " + s.acting.joinToString(", ") + ", dramatic pause.")
            appendLine("- Frases cortas con ritmo, «...» para pausas cómicas, remate final que reinterprete todo. Cada frase se puede MOSTRAR con una acción concreta.")
            appendLine()
            appendLine("STORYBOARD (shots, 5 a 7, en orden; omite campos vacíos):")
            appendLine("- anchor: 3 a 6 primeras palabras EXACTAS del fragmento donde empieza el plano (el 1.º = inicio del guion).")
            appendLine("- setting: " + Stages.IDS.joinToString(","))
            appendLine("- objects: " + (CompProps.ALL.keys + com.viralstudio.ai.narrative.Props.ALL.keys).distinct().joinToString(","))
            appendLine("- El motor NO puede dibujar: " + ShotComposer.UNDRAWABLE.joinToString(",") { it.trim() } + ". No los nombres en el guion. Todo lo que se nombre debe estar en objects.")
            appendLine("- action (del protagonista, siempre el mismo): " + Actions.ALL.keys.joinToString(",") + " + frase concreta. secondary: acciones del fondo.")
            appendLine("- camera (4+ tipos distintos con intención): " + CameraType.values().joinToString(",") { it.id } + ". cameraMove: " + CompCatalog.MOVES.joinToString(","))
            appendLine("- beat opcional {\"word\":frase exacta,\"camera\":tipo,\"action\":acción,\"text\":rótulo}. label: rótulo corto. sfx [{\"id\":${SoundCatalog.SFX.joinToString(",")},\"word\":frase}] sólo si aporta.")
            appendLine("- music: " + SoundCatalog.MUSIC.joinToString(",") + ". cast: id→{\"preset\":${CharacterPresets.ALL.keys.joinToString(",")},\"name\":descripción}.")
            appendLine()
            appendLine("FORMATO JSON:")
            appendLine("""{"concept":{"title":"…","format":"${s.id}","genre":"humor|terror|curiosidad|historia","logline":"…","humor":"…","narrator":"…"},""")
            appendLine(""" "script":"[tag] Frase... [tag] Frase.","cast":{"prota":{"preset":"…","name":"…"}},"protagonist":"prota","music":"${s.music}",""")
            appendLine(""" "shots":[{"id":"p1","anchor":"…","intent":"…","setting":"…","characters":["prota"],"objects":["…"],"action":"…","secondary":["…"],"camera":"…","cameraMove":"…","label":"…"}]}""")
        }
        return system to user
    }

    /** ¿El texto es ya un guion (etiquetas de actuación o ≥ 3 frases) y no sólo una idea? */
    fun isScript(text: String): Boolean = Regex("\\[[a-zA-Z ,]+]").containsMatchIn(text) || Regex("[.!?…]+(\\s|$)").findAll(text.trim()).count() >= 3

    /** Prompts cortos para la IA local: SÓLO el guion actuado (el storyboard lo arma [StoryboardDrafter]). */
    fun scriptPrompts(brief: Brief, seconds: Int = 35): Pair<String, String> {
        val s = brief.skill
        val system = "Eres guionista de videos verticales cortos en español latinoamericano. Respondes SOLO con el guion, sin títulos ni explicaciones."
        val user = buildString {
            appendLine("IDEA: ${brief.idea}")
            appendLine("FORMATO: ${s.label}. ${s.description}")
            appendLine("NARRADOR: ${s.narrator}")
            appendLine("ESTRUCTURA: " + s.structure.joinToString(" | "))
            appendLine("CALIDAD: " + s.quality.take(4).joinToString(" | "))
            appendLine("EVITA: " + (s.avoid.take(4) + listOf("moralejas", "datos inventados", "nombres propios", "repetir preguntas")).joinToString("; "))
            appendLine("REGLAS:")
            if (brief.questionFirst != null) appendLine("- Empieza EXACTAMENTE con: ${brief.questionFirst}")
            appendLine("- ${(seconds * 2.4).toInt()} a ${(seconds * 2.9).toInt()} palabras, 6 a 9 frases cortas, con «...» para las pausas cómicas.")
            appendLine("- Antes de cada frase, entre corchetes y en inglés, cómo se dice: " + s.acting.joinToString(", ") + ", dramatic pause.")
            appendLine("- Un solo protagonista. Cada frase ocurre en un lugar concreto (parque, bus, fila del banco, dormitorio, cocina, sala, calle, aula, hospital, bosque) y describe una acción visible.")
            appendLine("- No menciones: " + ShotComposer.UNDRAWABLE.take(18).joinToString(", ") { it.trim() } + ".")
            appendLine("- Termina con un remate que reinterprete todo.")
            appendLine("EJEMPLO DEL TONO (otro tema; NO lo copies):")
            appendLine(s.examples.last())
        }
        return system to user
    }

    private val lenient = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    /** Lee el borrador de la IA (tolerante con texto alrededor y campos extra). */
    fun parseDraft(reply: String): Production {
        val t = reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```")
        val a = t.indexOf('{'); val b = t.lastIndexOf('}')
        require(a >= 0 && b > a) { "La respuesta no contiene un objeto JSON" }
        // los modelos pequeños dejan comas antes de } o ] (JSON inválido): se quitan
        val body = t.substring(a, b + 1).replace(Regex(",\\s*([}\\]])"), "$1")
        return lenient.decodeFromString(Production.serializer(), body)
    }
}

/**
 * Evaluación CREATIVA antes de renderizar. Un JSON válido no basta: el proyecto se aprueba sólo
 * si cada plano representa su narración con una acción concreta, los objetos existen, hay
 * variedad visual, continuidad del protagonista y un remate que no sea genérico.
 */
object CreativeCritic {
    enum class Level { BLOQUEA, AVISO }
    class Issue(val level: Level, val shot: String?, val text: String)
    class Review(val score: Int, val issues: List<Issue>) {
        val approved get() = issues.none { it.level == Level.BLOQUEA } && score >= 70
        fun summary() = (if (approved) "Aprobado" else "Rechazado") + " ($score/100)" + issues.joinToString("") { "\n· [${it.level.name.lowercase()}] " + (it.shot?.let { s -> "$s: " } ?: "") + it.text }
    }

    private val GENERIC_END = listOf("y eso es todo", "increible, verdad", "increíble, ¿verdad", "la moraleja", "nunca lo olvides", "asi que ya sabes", "así que ya sabes",
        "recuerda siempre", "la vida es", "al final lo importante", "fin.")
    private val WEAK_ACTIONS = setOf("hablar", "saludar")

    fun review(p: Production, idea: String? = null, composerNotes: List<String> = emptyList()): Review {
        val out = ArrayList<Issue>()
        fun block(shot: String?, t: String) { out += Issue(Level.BLOQUEA, shot, t) }
        fun warn(shot: String?, t: String) { out += Issue(Level.AVISO, shot, t) }
        CompCatalog.validate(p).take(6).forEach { block(null, "estructura: $it") }
        composerNotes.forEach { block(null, it) }
        val skill = ProductionSkills.of(p.concept.format)
        val plan = runCatching { ProductionPlan(p) }.getOrNull()
        // personalidad
        if (p.concept.narrator.length < 12) warn(null, "el narrador no tiene una personalidad definida")
        if (skill != null && p.concept.genre == "humor" && p.concept.humor.isNullOrBlank()) warn(null, "no se explica de dónde sale el humor")
        // gancho
        val first = plan?.script?.lines?.firstOrNull()?.text.orEmpty()
        val q = idea?.let { CreativeDirector.question(it) }
        fun letters(t: String) = ShotComposer.norm(t).replace(Regex("[^a-z0-9ñ ]"), "").trim()
        if (q != null && !letters(plan?.script?.spoken.orEmpty()).startsWith(letters(q))) block(null, "la idea es «$q» y el guion no empieza con esa pregunta")
        if (ShotComposer.norm(first).startsWith("hola") || ShotComposer.norm(first).contains("sabias que")) block(null, "gancho genérico: «$first»")
        // originalidad: no vale copiar el ejemplo del formato
        if (skill != null && plan != null) {
            fun grams(t: String) = ShotComposer.norm(t).replace(Regex("[^a-z0-9ñ ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }.windowed(4).map { it.joinToString(" ") }.toSet()
            val mine = grams(plan.script.spoken)
            val ex = skill.examples.flatMap { grams(ActingScript.parse(it).spoken) }.toSet()
            if (mine.isNotEmpty() && mine.count { it in ex } > mine.size * 0.2f) block(null, "copia el ejemplo del formato en lugar de escribir sobre la idea")
        }
        // longitud: ~2,6 palabras por segundo de voz
        val wordsN = plan?.script?.spoken?.split(Regex("\\s+"))?.count { it.any(Char::isLetter) } ?: 0
        if (wordsN > 150) block(null, "guion demasiado largo ($wordsN palabras; un video corto tiene 60–120)")
        if (wordsN in 1..35) block(null, "guion demasiado corto ($wordsN palabras)")
        // nombres propios al azar («Ana se despierta…») en lugar de un personaje con identidad
        val names = Regex("\\b(Ana|Juan|María|Maria|Pedro|Carlos|Luis|Sofía|Sofia|Lucía|Lucia|Laura|Pablo|Diego|Marta|Elena|José|Jose|Miguel|Carmen|Andrés|Andres|Valentina|Mateo|Camila|Javier|Daniel|Paula|Jorge|Rosa|Tomás|Tomas|Martín|Martin|Clara)\\b")
            .findAll(plan?.script?.spoken.orEmpty()).map { it.value }.toList()
        if (names.size >= 2) block(null, "personaje genérico con nombre al azar («${names.first()}»): define quién es por lo que hace")
        // acotaciones o etiquetas de narrador que se leerían en voz alta
        if (Regex("(?i)\\b(narrador|close-up|opening shot|plano de|escena \\d)\\b").containsMatchIn(plan?.script?.spoken.orEmpty())) block(null, "el guion incluye acotaciones que se leerían en voz alta")
        // repeticiones: la misma frase (≥ 4 palabras) dicha dos veces es relleno
        plan?.script?.spoken?.split(Regex("[.!?…]+"))?.map { letters(it) }?.filter { it.split(' ').size >= 4 }?.groupingBy { it }?.eachCount()
            ?.filter { it.value > 1 }?.keys?.firstOrNull()?.let { block(null, "frase repetida: «$it»") }
        val questions = plan?.script?.lines?.count { it.text.trim().endsWith("?") } ?: 0
        if (questions > 2) warn(null, "demasiadas preguntas en el guion ($questions)")
        // cada plano
        val types = p.shots.map { it.comp.camera.firstOrNull()?.type ?: it.camera }
        p.shots.forEachIndexed { i, s ->
            val narr = plan?.narration(i).orEmpty()
            if (narr.isBlank()) block(s.id, "el plano no tiene narración propia")
            if (s.action.isBlank() || s.intent.isBlank()) block(s.id, "falta la acción o la intención del plano")
            val actors = s.comp.elements.filter { it.kind == "actor" }
            val actions = actors.mapNotNull { it.action } + s.comp.elements.flatMap { e -> e.keys.mapNotNull { it.action } }
            val visual = s.comp.elements.count { it.kind != "actor" } + s.comp.overlays.count { it.kind != "letterbox" } + (if (s.comp.camera.size > 1) 1 else 0)
            if (actions.isNotEmpty() && actions.all { it in WEAK_ACTIONS } && visual == 0)
                block(s.id, "sólo un personaje hablando/gesticulando: no representa la narración")
            if (actors.none { it.ref == p.protagonist } && s.comp.elements.none { it.kind == "crowd" } && i != p.shots.lastIndex && s.characters.isNotEmpty() && p.protagonist !in s.characters)
                warn(s.id, "el protagonista no aparece")
            if (i > 0 && s.comp.stage == p.shots[i - 1].comp.stage && types[i] == types[i - 1] && s.comp.camera.size == 1)
                block(s.id, "mismo escenario y mismo tipo de plano que el anterior: no es un plano nuevo")
            // lo que la narración nombra tiene que verse en el plano
            val shown = s.comp.elements.flatMap { listOfNotNull(it.ref, it.hold) + it.wear }.toSet()
            ShotComposer.mentions(narr).forEach { (w, id) ->
                when {
                    id == null -> block(s.id, "la narración habla de «$w» y el motor aún no sabe dibujarlo: reescribe la idea con lo que sí se puede mostrar")
                    id !in shown && !ShotComposer.stageHas(s.comp.stage, w) && !(id == "telefono" && s.comp.elements.any { it.hold == "telefono" }) ->
                        block(s.id, "la narración menciona «$w» y no aparece en el plano")
                }
            }
            val heroEl = s.comp.elements.firstOrNull { it.ref == p.protagonist }
            ShotComposer.negatedProps(narr).forEach { id ->
                if (heroEl != null && (heroEl.hold == id || id in heroEl.wear)) block(s.id, "la narración dice que NO tiene «$id» y el protagonista lo muestra")
            }
            ShotComposer.roles(narr).forEach { (w, preset) ->
                val drawn = s.comp.elements.any { e -> e.kind in setOf("actor", "crowd") && (p.cast[e.ref]?.preset == preset || e.variety.any { v -> p.cast[v]?.preset == preset }) }
                if (!drawn && p.cast[p.protagonist]?.preset != preset) block(s.id, "la narración nombra a «$w…» y no aparece nadie así en el plano")
            }
            s.objects.forEach { o -> if (ShotComposer.propFor(o) == null && !ShotComposer.stageHas(s.comp.stage, o) && s.comp.elements.none { it.ref == o }) warn(s.id, "objeto «$o» no se puede dibujar") }
        }
        // variedad y continuidad
        val distinct = types.toSet().size
        if (distinct < 3) block(null, "poca variedad visual: sólo $distinct tipos de plano")
        val stages = p.shots.map { it.comp.stage }.toSet().size
        if (stages < 2 && p.shots.size > 3) warn(null, "todo ocurre en un único escenario")
        val heroShots = p.shots.count { s -> s.comp.elements.any { it.ref == p.protagonist } }
        if (p.protagonist == null || heroShots < (p.shots.size + 1) / 2) block(null, "sin continuidad: el protagonista aparece en $heroShots de ${p.shots.size} planos")
        // remate
        val last = plan?.script?.lines?.takeLast(2)?.joinToString(" ") { it.text }.orEmpty()
        GENERIC_END.firstOrNull { ShotComposer.norm(last).contains(ShotComposer.norm(it)) }?.let { block(null, "remate genérico («$it»)") }
        // sincronía
        plan?.errors?.forEach { block(null, "sincronía: $it") }
        val score = (100 - out.sumOf { if (it.level == Level.BLOQUEA) 15 else 5 }).coerceIn(0, 100)
        return Review(score, out)
    }
}
