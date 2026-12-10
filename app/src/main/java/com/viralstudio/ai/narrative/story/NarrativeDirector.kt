package com.viralstudio.ai.narrative.story

import com.viralstudio.ai.narrative.script.Guion

/**
 * Plan narrativo de un video: formato, gancho, número de líneas, papel de cada línea, etiquetas
 * de tiempo (sólo si el formato las necesita) e intención de voz prevista por línea.
 */
data class StoryPlan(
    val format: StoryFormat,
    val hook: HookType,
    val genre: String,
    val lines: Int,
    /** Papel de cada línea (ver [Roles]). */
    val roles: List<String>,
    /** Etiqueta de tiempo de cada línea («Día uno»…) o null. */
    val timeLabels: List<String?>,
    /** Ficción (hipotético, humor, terror, historia) o divulgación (curiosidad, educativo, médico). */
    val fiction: Boolean,
    val maxQuestions: Int,
    val example: StoryExample,
    val protagonist: String?,
    /** Por qué se eligió este formato (para la auditoría y la pantalla de prueba). */
    val reason: String,
) {
    val temporal get() = timeLabels.any { it != null }
}

/** Papeles narrativos de una línea. */
object Roles {
    const val GANCHO = "gancho"
    const val MOMENTO = "momento"
    const val PLANTEAMIENTO = "planteamiento"
    const val CONTRASTE = "contraste"
    const val DESARROLLO = "desarrollo"
    const val ESCALADA = "escalada"
    const val IRONIA = "ironia"
    const val REMATE = "remate"
    const val NORMALIDAD = "normalidad"
    const val PISTA = "pista"
    const val TENSION = "tension"
    const val GIRO = "giro"
    const val REVELACION = "revelacion"
    const val CAUSA = "causa"
    const val MECANISMO = "mecanismo"
    const val CONSECUENCIA = "consecuencia"
    const val DATO = "dato"
    const val DISCUSION = "discusion"
    const val LADO_A = "lado_a"
    const val LADO_B = "lado_b"
    const val DESCUBRIMIENTO = "descubrimiento"
    const val CIERRE = "cierre"

    val ALL = listOf(GANCHO, MOMENTO, PLANTEAMIENTO, CONTRASTE, DESARROLLO, ESCALADA, IRONIA, REMATE, NORMALIDAD, PISTA, TENSION, GIRO,
        REVELACION, CAUSA, MECANISMO, CONSECUENCIA, DATO, DISCUSION, LADO_A, LADO_B, DESCUBRIMIENTO, CIERRE)

    /** Papeles que cierran la historia (la última línea debe aportar algo, no ser genérica). */
    val ENDINGS = setOf(REMATE, REVELACION, CIERRE, GIRO)
}

/**
 * Director narrativo: elige la estructura que conviene a la idea, la categoría y la duración.
 * Es determinista (misma entrada y semilla → mismo plan) y puro (se prueba en la JVM). El modelo
 * de lenguaje sólo escribe el contenido de cada línea; la estructura la decide este código.
 */
object NarrativeDirector {

    val GENRES = listOf("curiosidad", "historia", "hipotetico", "terror", "humor", "educativo")

    private val HYPOTHETICAL = Regex("(qu[eé] pasar[ií]a si|\\by si\\b|^si\\b|imagina que|imagina\\b|qu[eé] ocurrir[ií]a si|qu[eé] har[ií]as si)")
    private val WHY_HOW = Regex("(por qu[eé]|c[oó]mo (funciona|se|es|hace|puede)|qu[eé] (pasa|ocurre|sucede) (cuando|en|si)|para qu[eé] sirve|de d[oó]nde)")
    private val COMPARE = Regex("( vs\\.? | versus | contra |diferencia entre|antes y (ahora|despu[eé]s)|expectativa|realidad| o (un|una|el|la)\\b)")
    private val TIME = Regex("(\\bd[ií]as?\\b|\\bsemanas?\\b|\\bnoches?\\b|\\ba[nñ]os?\\b|\\bhoras?\\b|\\bmes(es)?\\b|primer d[ií]a|sin dormir|sin comer|para siempre|cada noche|cada d[ií]a)")
    private val GLOBAL = Regex("(el mundo|la tierra|la luna|el sol|todos los|todas las|la humanidad|el planeta|internet|desapareciera|se apagara|dejara de existir|dejara de girar|el oc[eé]ano)")
    private val PERSONAL = Regex("(pudieras|tuvieras|fueras|nunca|siempre|despertaras|vivieras|dejaras de|te convirtieras|tu cuerpo|tus )")
    private val SCARY = Regex("(sombra|fantasma|noche|oscur|puerta|grito|espejo|sótano|sotano|desaparec|voz|susurro|abandonad|maldit)")
    private val FUNNY = Regex("(perro|gato|abuela|suegra|jefe|dieta|vecino|cumplea|torpe|accidentalmente|equivoc|gracios|chiste)")

    /** Género cuando el usuario elige «auto»: sólo por señales claras de la idea; si no, historia. */
    fun genreFor(idea: String, requested: String): String {
        if (requested in GENRES) return requested
        val n = idea.lowercase()
        return when {
            HYPOTHETICAL.containsMatchIn(n) -> "hipotetico"
            WHY_HOW.containsMatchIn(n) -> "curiosidad"
            SCARY.containsMatchIn(n) -> "terror"
            FUNNY.containsMatchIn(n) -> "humor"
            else -> "historia"
        }
    }

    /** Número de líneas: ≈ 5,5 s por línea de 10–20 palabras. */
    fun linesFor(seconds: Int) = Math.round(seconds / 5.5f).coerceIn(3, 14)

    private data class Candidate(val format: StoryFormat, val weight: Int, val why: String)

    private fun candidates(genre: String, idea: String): List<Candidate> {
        val n = idea.lowercase()
        val hypo = HYPOTHETICAL.containsMatchIn(n)
        val why = WHY_HOW.containsMatchIn(n)
        val cmp = COMPARE.containsMatchIn(n)
        val time = TIME.containsMatchIn(n)
        val out = ArrayList<Candidate>()
        fun add(f: StoryFormat, w: Int, r: String) { if (w > 0) out += Candidate(f, w, r) }
        when (genre) {
            "hipotetico" -> {
                add(StoryFormat.ESCENARIO_HIPOTETICO, 6, "idea hipotética: pregunta inicial y consecuencias narradas")
                add(StoryFormat.CAUSA_CONSECUENCIA, if (GLOBAL.containsMatchIn(n)) 3 else 1, "hipótesis de alcance amplio: cadena de consecuencias")
                add(StoryFormat.GIRO_INESPERADO, 1, "hipótesis contada como historia con giro")
            }
            "humor" -> {
                add(StoryFormat.SITUACION_COMICA, 5, "humor: planteamiento, contraste, escalada y remate")
                add(StoryFormat.GIRO_INESPERADO, 3, "humor con giro final")
                add(StoryFormat.COMPARACION, if (cmp) 4 else 1, "humor por contraste entre expectativa y realidad")
                add(StoryFormat.PROGRESION_TEMPORAL, if (time) 3 else 0, "la idea transcurre en el tiempo")
                add(StoryFormat.ESCENARIO_HIPOTETICO, if (hypo) 4 else 0, "hipótesis cómica")
            }
            "terror" -> {
                add(StoryFormat.MISTERIO_REVELACION, 5, "terror: tensión creciente y revelación al final")
                add(StoryFormat.DESCUBRIMIENTO_PROGRESIVO, 4, "terror por capas: cada línea descubre algo")
                add(StoryFormat.GIRO_INESPERADO, 2, "terror con giro final")
                add(StoryFormat.PROGRESION_TEMPORAL, if (time) 3 else 0, "la amenaza crece noche tras noche")
                add(StoryFormat.ESCENARIO_HIPOTETICO, if (hypo) 3 else 0, "hipótesis inquietante")
            }
            "curiosidad" -> {
                add(StoryFormat.EXPLICACION_CIENTIFICA, if (why) 5 else 3, "curiosidad: el mecanismo explicado paso a paso")
                add(StoryFormat.CAUSA_CONSECUENCIA, if (why) 4 else 3, "curiosidad: de la consecuencia visible a su causa")
                add(StoryFormat.COMPARACION, if (cmp) 5 else 1, "la idea compara dos cosas")
                add(StoryFormat.DESCUBRIMIENTO_PROGRESIVO, 2, "dato contado por capas")
                add(StoryFormat.ESCENARIO_HIPOTETICO, if (hypo) 5 else 0, "pregunta hipotética")
            }
            "educativo" -> {
                add(StoryFormat.EXPLICACION_CIENTIFICA, 5, "educativo: mecanismo paso a paso")
                add(StoryFormat.CAUSA_CONSECUENCIA, 4, "educativo: causa y consecuencia")
                add(StoryFormat.COMPARACION, if (cmp) 5 else 2, "educativo por comparación")
                add(StoryFormat.PROGRESION_TEMPORAL, if (time) 3 else 0, "proceso que ocurre en etapas")
            }
            else -> { // historia
                add(StoryFormat.GIRO_INESPERADO, 4, "historia con giro inesperado")
                add(StoryFormat.PROGRESION_TEMPORAL, if (time) 5 else 2, "historia que avanza en el tiempo")
                add(StoryFormat.DESCUBRIMIENTO_PROGRESIVO, 3, "historia que se descubre por capas")
                add(StoryFormat.ESCENARIO_HIPOTETICO, if (hypo) 5 else 0, "historia hipotética")
            }
        }
        return out
    }

    private fun hooksFor(format: StoryFormat, genre: String): List<HookType> = when (format) {
        StoryFormat.ESCENARIO_HIPOTETICO -> listOf(HookType.PREGUNTA) // pedido explícito: la pregunta es el gancho
        StoryFormat.SITUACION_COMICA -> listOf(HookType.SITUACION, HookType.IN_MEDIAS_RES, HookType.CONSECUENCIA)
        StoryFormat.MISTERIO_REVELACION -> listOf(HookType.IN_MEDIAS_RES, HookType.REVELACION_PARCIAL, HookType.SITUACION)
        StoryFormat.DESCUBRIMIENTO_PROGRESIVO -> listOf(HookType.REVELACION_PARCIAL, HookType.SITUACION, HookType.AFIRMACION)
        StoryFormat.GIRO_INESPERADO -> listOf(HookType.SITUACION, HookType.IN_MEDIAS_RES, HookType.REVELACION_PARCIAL)
        StoryFormat.EXPLICACION_CIENTIFICA -> listOf(HookType.CONTRADICCION, HookType.AFIRMACION, HookType.PREGUNTA)
        StoryFormat.CAUSA_CONSECUENCIA -> listOf(HookType.CONSECUENCIA, HookType.AFIRMACION, HookType.PREGUNTA)
        StoryFormat.COMPARACION -> listOf(HookType.CONTRADICCION, HookType.AFIRMACION)
        StoryFormat.PROGRESION_TEMPORAL -> if (genre == "terror") listOf(HookType.IN_MEDIAS_RES, HookType.REVELACION_PARCIAL) else listOf(HookType.SITUACION, HookType.CONSECUENCIA)
    }

    /** Escalas de tiempo: la hipotética la pidió el usuario tal cual. */
    val HYPOTHETICAL_TIMES = listOf("Segundo uno", "Primer minuto", "Primera hora", "Día uno", "Día siete", "Un mes después", "Un año después")
    private val LIFE_TIMES = listOf("Primera hora", "Primer día", "Primera semana", "Primer mes", "Seis meses después", "Un año después")
    private val NIGHT_TIMES = listOf("Primera noche", "Segunda noche", "Tercera noche", "Cuarta noche", "Quinta noche", "La última noche")

    /** [k] etiquetas repartidas a lo largo de [scale], en orden. */
    fun spread(scale: List<String>, k: Int): List<String> {
        if (k <= 0) return emptyList()
        if (k >= scale.size) return scale + List(k - scale.size) { scale.last() }
        return (0 until k).map { i -> scale[Math.round(i * (scale.size - 1f) / (k - 1).coerceAtLeast(1)).coerceIn(0, scale.size - 1)] }.let { l ->
            if (k == 1) listOf(scale.last()) else l
        }
    }

    private val FEMALE = listOf("Ana", "Valeria", "Camila", "Renata", "Julia", "Paula")
    private val MALE = listOf("Leo", "Mateo", "Diego", "Tomás", "Andrés", "Emilio")
    private val NAMES = listOf("Ana", "Leo", "Valeria", "Mateo", "Camila", "Diego", "Tomás", "Renata", "Andrés", "Julia", "Emilio", "Paula")
    private val MAN = Regex("\\b(hombre|señor|senor|chico|niño|nino|abuelo|padre|papá|papa|hermano|esposo|novio|vecino|jefe|doctor|joven que|muchacho)\\b")
    private val WOMAN = Regex("\\b(mujer|señora|senora|chica|niña|nina|abuela|madre|mamá|mama|hermana|esposa|novia|vecina|jefa|doctora|muchacha)\\b")

    /** Nombre coherente con la idea: «un hombre…» nunca se convierte en «Paula». */
    private fun nameFor(idea: String): List<String> {
        val l = idea.lowercase()
        return when {
            MAN.containsMatchIn(l) && !WOMAN.containsMatchIn(l) -> MALE
            WOMAN.containsMatchIn(l) && !MAN.containsMatchIn(l) -> FEMALE
            else -> NAMES
        }
    }

    private fun roles(format: StoryFormat, genre: String, n: Int): List<String> {
        val (middle, ending) = when (format) {
            StoryFormat.ESCENARIO_HIPOTETICO, StoryFormat.PROGRESION_TEMPORAL -> listOf(Roles.MOMENTO) to listOf(if (genre == "terror") Roles.REVELACION else Roles.GIRO)
            StoryFormat.CAUSA_CONSECUENCIA -> listOf(Roles.CAUSA, Roles.MECANISMO, Roles.CONSECUENCIA) to listOf(Roles.CIERRE)
            StoryFormat.GIRO_INESPERADO -> listOf(Roles.PLANTEAMIENTO, Roles.DESARROLLO, Roles.TENSION) to listOf(Roles.GIRO, if (genre == "humor") Roles.REMATE else Roles.CIERRE)
            StoryFormat.MISTERIO_REVELACION -> listOf(Roles.NORMALIDAD, Roles.PISTA, Roles.TENSION) to listOf(Roles.GIRO, Roles.REVELACION)
            StoryFormat.EXPLICACION_CIENTIFICA -> listOf(Roles.MECANISMO, Roles.DATO, Roles.DISCUSION) to listOf(Roles.CIERRE)
            StoryFormat.SITUACION_COMICA -> listOf(Roles.CONTRASTE, Roles.DESARROLLO, Roles.ESCALADA, Roles.IRONIA) to listOf(Roles.REMATE)
            StoryFormat.COMPARACION -> listOf(Roles.LADO_A, Roles.LADO_B) to listOf(Roles.CIERRE)
            StoryFormat.DESCUBRIMIENTO_PROGRESIVO -> listOf(Roles.DESCUBRIMIENTO) to listOf(Roles.GIRO, Roles.REVELACION)
        }
        val end = if (n - 1 - ending.size >= 1) ending else ending.takeLast(1)
        val k = (n - 1 - end.size).coerceAtLeast(0)
        val mid = when {
            middle.size == 1 || format == StoryFormat.COMPARACION -> List(k) { middle[it % middle.size] }
            k <= middle.size -> spread(middle, k)
            // Más líneas que papeles: cada papel se alarga en proporción (la escalada/tensión crece).
            else -> (0 until k).map { i -> middle[(i * middle.size) / k] }
        }
        return listOf(Roles.GANCHO) + mid + end
    }

    /**
     * Plan para una idea. [recent] = formatos ya usados en el lote (se evitan para no repetir la
     * misma estructura); [recentHooks] lo mismo para los ganchos.
     */
    fun plan(idea: String, genre: String, seconds: Int, seed: Int, recent: List<StoryFormat> = emptyList(), recentHooks: List<HookType> = emptyList()): StoryPlan {
        val g = genreFor(idea, genre)
        val n = linesFor(seconds)
        val cands = candidates(g, idea).sortedByDescending { it.weight }
        // Variedad: se descuentan los formatos recientes; el azar con semilla reparte entre los adecuados.
        val scored = cands.map { c -> c to (c.weight * 10 - recent.count { it == c.format } * 25 + Math.floorMod(seed * 31 + c.format.ordinal * 17, 7)) }
        val chosen = scored.maxByOrNull { it.second }!!.first
        val format = chosen.format
        val hooks = hooksFor(format, g)
        val hook = hooks.filter { it !in recentHooks.takeLast(2) }.ifEmpty { hooks }.let { it[Math.floorMod(seed, it.size)] }
        val lower = idea.lowercase()
        val labels: List<String?> = when {
            format == StoryFormat.ESCENARIO_HIPOTETICO && (PERSONAL.containsMatchIn(lower) || !GLOBAL.containsMatchIn(lower)) && n >= 4 ->
                listOf<String?>(null) + spread(HYPOTHETICAL_TIMES, n - 1)
            format == StoryFormat.PROGRESION_TEMPORAL -> listOf<String?>(null) + spread(if (g == "terror") NIGHT_TIMES else LIFE_TIMES, n - 1)
            else -> List(n) { null }
        }
        val fiction = g in setOf("hipotetico", "humor", "terror", "historia")
        val examples = StoryExamples.BY_FORMAT.getValue(format)
        val example = examples[Math.floorMod(seed / 3, examples.size)]
        val secondPerson = format == StoryFormat.ESCENARIO_HIPOTETICO
        val protagonist = if (secondPerson || g in setOf("curiosidad", "educativo")) null
            else nameFor(idea).filter { nm -> example.lines.none { nm in it } }.let { it[Math.floorMod(seed, it.size)] }
        val variant = if (format == StoryFormat.ESCENARIO_HIPOTETICO) (if (labels.any { it != null }) " (progresión temporal)" else " (consecuencias en cadena, sin forzar tiempos)") else ""
        return StoryPlan(format, hook, g, n, roles(format, g, n), labels, fiction, maxQuestions = 1, example = example, protagonist = protagonist,
            reason = chosen.why + variant + (if (recent.contains(format)) " · se repite formato porque es el único adecuado" else ""))
    }

    /**
     * Cambia la estructura del plan a la elegida por una skill narrativa (formato, gancho y si
     * avanza por momentos). Papeles y etiquetas se reparten de nuevo; en humor la última línea
     * siempre es el remate.
     */
    fun reshape(p: StoryPlan, format: StoryFormat, hook: HookType, temporal: Boolean, reason: String): StoryPlan {
        val n = p.lines
        val scale = when {
            p.genre == "terror" -> NIGHT_TIMES
            format == StoryFormat.ESCENARIO_HIPOTETICO -> HYPOTHETICAL_TIMES
            else -> LIFE_TIMES
        }
        val labels: List<String?> = if (temporal && n >= 4) listOf<String?>(null) + spread(scale, n - 1) else List(n) { null }
        var roles = roles(format, p.genre, n)
        if (p.genre == "humor" && roles.last() != Roles.REMATE) roles = roles.dropLast(1) + Roles.REMATE
        val examples = StoryExamples.BY_FORMAT.getValue(format)
        return p.copy(format = format, hook = hook, roles = roles, timeLabels = labels,
            example = if (format == p.format) p.example else examples.first(), reason = reason)
    }

    /** Ajusta el plan a las líneas realmente obtenidas (papeles y etiquetas se reparten de nuevo). */
    fun fit(p: StoryPlan, n: Int): StoryPlan {
        if (n == p.lines || n < 1) return p
        val first = p.timeLabels.firstOrNull { it != null }
        val labels: List<String?> = if (first == null || n < 2) List(n) { null }
            else listOf<String?>(null) + spread(listOf(HYPOTHETICAL_TIMES, LIFE_TIMES, NIGHT_TIMES).first { first in it }, n - 1)
        var roles = roles(p.format, p.genre, n)
        if (p.genre == "humor" && p.roles.lastOrNull() == Roles.REMATE && roles.last() != Roles.REMATE) roles = roles.dropLast(1) + Roles.REMATE
        return p.copy(lines = n, roles = roles, timeLabels = labels)
    }

    // ------------------------------------------------------------------ instrucciones compactas

    private fun genreRules(p: StoryPlan): List<String> = when (p.genre) {
        "humor" -> listOf("El humor está en lo que pasa y en el remate final: no digas que algo es gracioso ni uses «jaja».")
        "terror" -> listOf("La tensión crece poco a poco. No expliques el misterio antes de la última línea.")
        "hipotetico" -> listOf("Es ficción: no presentes datos científicos como hechos ni inventes cifras.")
        "curiosidad", "educativo" -> listOf("Solo hechos conocidos y sin cifras; si algo no está comprobado, di que es una hipótesis.")
        else -> listOf("Cada línea es un acontecimiento concreto: qué hace, qué ve o qué cambia.")
    }

    /**
     * Instrucciones para el modelo pequeño: un ejemplo de OTRO tema + reglas cortas. Unos
     * 300 tokens de entrada (los modelos de 1,5 B copian los rótulos abstractos y obedecen mejor
     * a un ejemplo; ver docs/NARRATIVA.md).
     */
    fun prompt(p: StoryPlan, idea: String, avoidTitles: List<String> = emptyList(), withExample: Boolean = true, extra: List<String> = emptyList()): Pair<String, String> {
        val system = "Eres guionista de videos de TikTok en español latinoamericano. Escribes frases concretas y visuales para narrar en voz alta. Nunca inventas cifras ni datos."
        val user = buildString {
            if (withExample) {
                appendLine("Ejemplo de ${p.format.label.lowercase()} (otro tema, no lo copies):")
                appendLine("TITULO: ${p.example.title}")
                p.example.lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
                appendLine()
                appendLine("Ahora escribe un guion nuevo sobre esta idea: ${idea.trim()}")
            } else {
                appendLine("Escribe un guion sobre esta idea: ${idea.trim()}")
                appendLine("Cada línea cuenta una consecuencia o un hecho PROPIO de esta idea; nada de otros temas.")
            }
            appendLine("Estructura: ${p.format.structure}.")
            appendLine(p.hook.instruction)
            p.protagonist?.let { appendLine("Protagonista: $it.") }
            if (p.temporal) appendLine("Desde la línea 2, cada línea empieza con su momento, en este orden: ${p.timeLabels.filterNotNull().joinToString(", ")}.")
            genreRules(p).forEach { appendLine(it) }
            extra.forEach { appendLine(it) }
            if (avoidTitles.isNotEmpty()) appendLine("No repitas estos títulos: ${avoidTitles.joinToString(" | ").take(200)}")
            appendLine("Escribe ${p.lines} líneas de 10 a 20 palabras; cada una cuenta algo nuevo. Como máximo una pregunta en todo el guion.")
            append("Responde solo con TITULO y ${p.lines} líneas numeradas.")
        }
        return system to user
    }

    fun isHypothetical(idea: String) = HYPOTHETICAL.containsMatchIn(idea.lowercase().trim())

    /** La idea como pregunta de gancho: «Qué pasaría si X» → «¿Qué pasaría si X?». */
    fun asQuestion(idea: String): String {
        val t = idea.trim().trim('¿', '?', '.', ' ')
        return "¿${t.replaceFirstChar { it.uppercase() }}?"
    }

    /** Todas las etiquetas de las escalas no hipotéticas (para reconocerlas al corregir). */
    val ALL_TIMES get() = LIFE_TIMES + NIGHT_TIMES

    /** Normaliza «Día uno: texto» → «Día uno. texto» (la etiqueta también se narra). */
    fun normalizeLabel(line: String, label: String?): String {
        if (label == null) return line
        val n = Guion.norm(line)
        val l = Guion.norm(label)
        return if (n.startsWith(l)) {
            val rest = line.substring(label.length.coerceAtMost(line.length)).trimStart(':', '.', ',', '-', '—', ' ')
            "$label. ${rest.replaceFirstChar { it.uppercase() }}"
        } else line
    }

    /** ¿La línea empieza con su etiqueta de tiempo? */
    fun hasLabel(line: String, label: String) = Guion.norm(line).startsWith(Guion.norm(label))
}
