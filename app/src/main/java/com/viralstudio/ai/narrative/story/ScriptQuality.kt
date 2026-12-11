package com.viralstudio.ai.narrative.story

import com.viralstudio.ai.narrative.VoiceCueSpec
import com.viralstudio.ai.narrative.script.Guion

/** Un problema del guion. [line] es 0-based; -1 = afecta al guion entero. */
data class QcIssue(val line: Int, val code: String, val message: String, val repairable: Boolean = true) {
    override fun toString() = (if (line >= 0) "Línea ${line + 1}: " else "Guion: ") + message
}

data class QcReport(val issues: List<QcIssue>) {
    /** Líneas que se pueden reescribir una a una (lo demás son avisos). */
    val flagged: Set<Int> get() = issues.filter { it.repairable && it.line >= 0 }.map { it.line }.toSet()
    val ok get() = issues.isEmpty()
    fun forLine(i: Int) = issues.filter { it.line == i }
}

/**
 * Control de calidad del guion ANTES de sintetizar la voz.
 *
 * Detecta problemas concretos (preguntas de más, frases repetidas, líneas que no avanzan,
 * copia del ejemplo, relleno, cierres genéricos, etiquetas de tiempo, revelaciones prematuras,
 * cifras sin verificar, humor «explicado», duración, variedad de intención, dirección visual).
 * NO impone una plantilla: sólo marca líneas; la reparación reescribe exclusivamente esas
 * líneas y conserva las demás palabra por palabra. Código puro (pruebas en JVM).
 */
object ScriptQuality {
    /** Palabras por segundo de una narración en español a ritmo normal. */
    const val WORDS_PER_SECOND = 2.6f

    private val STOP = setOf("que", "para", "pero", "como", "cuando", "donde", "este", "esta", "esto", "estos", "estas", "ese", "esa", "eso",
        "una", "uno", "unos", "unas", "los", "las", "del", "con", "sin", "por", "sus", "tus", "mis", "muy", "mas", "todo", "toda", "todos",
        "todas", "tambien", "entonces", "despues", "ahora", "hasta", "desde", "sobre", "entre", "cada", "otra", "otro", "algo", "nada",
        "porque", "aunque", "mientras", "habia", "tiene", "tienen", "estaba", "estan", "puede", "pueden", "solo", "ella", "ellos", "mismo",
        "misma", "vez", "veces", "hace", "hacia", "tras", "eres", "estas", "seria", "serian", "fue", "son", "sera", "tan", "tu", "te", "se",
        "lo", "le", "les", "su", "mi", "al", "el", "la", "en", "de", "y", "a", "un", "es", "no", "si", "ya", "hay", "pasaria", "imagina")

    private val GENERIC = Regex("(en conclusi[oó]n|en resumen|es incre[ií]ble|sin duda alguna|nunca lo olvidar|y as[ií] fue como|lo cambiar[ií]a todo|" +
        "esto es solo el comienzo|solo el principio|qu[eé] opinas|d[eé]jalo en los comentarios|s[ií]gueme|dale like|comenta|la vida es as[ií]|" +
        "nada volver[aá] a ser igual|todo cambi[oó] para siempre|una experiencia [uú]nica|fue algo inolvidable)")
    private val ROLE_WORDS = Regex("\\b(gancho|planteamiento|remate|desarrollo c[oó]mico|giro inesperado|escalada|revelaci[oó]n final|l[ií]nea \\d)\\b")
    private val CLICHE_HOOK = Regex("^¿?\\s*sab[ií]as que")
    private val HUMOR_META = Regex("\\b(gracios[oa]s?|divertid[oa]s?|chistos[oa]s?|c[oó]mic[oa]s?|jaja\\w*|jeje\\w*|hilarante|risa)\\b")
    private val REVEAL = Regex("(en realidad|result[oó] (ser|que)|era solo|solo era|todo era|la verdad era|siempre hab[ií]a sido|descubri[oó] que)")
    private val FIGURE = Regex("(\\d|%|\\bmil\\b|\\bmillones?\\b|\\bmillares\\b|por ciento|\\bbillones?\\b)")
    private val DARK = Regex("(sombra|oscur|noche|silencio|puerta|grit|susurr|fr[ií]o|miedo|pasos|ruido|luz|mirada|nadie|vac[ií]|sangre|espejo|golpe)")

    fun words(s: String) = s.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    fun content(s: String) = words(s).map(Guion::norm).filter { it.length >= 4 && it !in STOP }.toSet()
    private fun trigrams(s: String) = words(s).map(Guion::norm).windowed(3).map { it.joinToString(" ") }.toSet()
    private fun jaccard(a: Set<String>, b: Set<String>) = if (a.isEmpty() || b.isEmpty()) 0f else a.intersect(b).size.toFloat() / a.union(b).size

    /** Texto sin la etiqueta de tiempo inicial (para comparar contenido). */
    fun body(line: String, label: String?) = if (label != null && NarrativeDirector.hasLabel(line, label))
        line.substring(label.length.coerceAtMost(line.length)).trimStart(':', '.', ',', '-', '—', ' ') else line

    fun estimateSeconds(lines: List<String>, cues: List<VoiceCueSpec>? = null): Float =
        lines.sumOf { words(it).size } / WORDS_PER_SECOND + (cues?.sumOf { (it.pauseBefore + it.pauseAfter).toDouble() }?.toFloat() ?: lines.size * 0.3f)

    /**
     * Revisa el guion. [visual] = descripción corta de lo que se ve en cada línea («lugar/acción»)
     * para comprobar correspondencia y variedad visual; [cues] = intenciones de voz.
     */
    fun check(lines: List<String>, plan: StoryPlan, seconds: Int, cues: List<VoiceCueSpec>? = null, visual: List<String>? = null): QcReport {
        val out = ArrayList<QcIssue>()
        val labels = plan.timeLabels.let { l -> List(lines.size) { l.getOrNull(it) } }
        val bodies = lines.mapIndexed { i, l -> body(l, labels[i]) }
        val low = bodies.map { it.lowercase() }

        // Preguntas: la del gancho cuenta; las demás sobran.
        val q = lines.indices.filter { '?' in lines[it] }
        val allowed = plan.maxQuestions
        q.drop(allowed).let { extra -> if (q.size > allowed) extra.forEach { out += QcIssue(it, "pregunta", "pregunta de más (máximo $allowed en todo el guion): conviértela en una afirmación o un hecho") } }

        // Repeticiones y avance.
        val cs = bodies.map(::content)
        val seen = HashSet<String>()
        lines.indices.forEach { i ->
            val dup = (0 until i).firstOrNull { j -> jaccard(cs[i], cs[j]) >= 0.6f }
            if (dup != null) out += QcIssue(i, "repetida", "repite lo dicho en la línea ${dup + 1}")
            else if (i > 0 && (cs[i] - seen).size < 2 && cs[i].isNotEmpty()) out += QcIssue(i, "sin_avance", "no aporta información nueva")
            seen += cs[i]
        }
        // Arranques repetidos («Imagina que…», «De repente…») en 3+ líneas.
        val openings = bodies.map { words(it).take(2).joinToString(" ") { w -> Guion.norm(w) } }
        openings.withIndex().groupBy { it.value }.filter { it.key.isNotBlank() && it.value.size >= 3 }.values.forEach { g ->
            g.drop(1).forEach { out += QcIssue(it.index, "arranque", "empieza igual que otras ${g.size - 1} líneas («${it.value}»)") }
        }

        // Copia del ejemplo.
        val exTri = plan.example.lines.flatMap { trigrams(it) }.toSet()
        val exContent = plan.example.lines.map(::content)
        lines.indices.forEach { i ->
            val shared = trigrams(bodies[i]).intersect(exTri).size
            if (shared >= 3 || exContent.any { jaccard(cs[i], it) >= 0.5f }) out += QcIssue(i, "copia", "copia el ejemplo de otro tema")
        }

        // Relleno, rótulos copiados, longitud.
        lines.indices.forEach { i ->
            if (GENERIC.containsMatchIn(low[i])) out += QcIssue(i, "relleno", "frase genérica o de relleno")
            if (ROLE_WORDS.containsMatchIn(low[i])) out += QcIssue(i, "rotulo", "copia una instrucción en vez de contar la historia")
            val wc = words(bodies[i]).size
            if (wc < (if (i == 0) 5 else 8)) out += QcIssue(i, "corta", "demasiado corta ($wc palabras): falta lo que pasa")
            if (wc > 32) out += QcIssue(i, "larga", "demasiado larga ($wc palabras) para una escena")
        }

        // Gancho.
        if (lines.isNotEmpty()) {
            val h = low[0]
            if (plan.hook == HookType.PREGUNTA && '?' !in h) out += QcIssue(0, "gancho", "el gancho debía ser una pregunta")
            if (plan.hook != HookType.PREGUNTA && '?' in h) out += QcIssue(0, "gancho", "el gancho debía ser «${plan.hook.label.lowercase()}», no una pregunta")
            lines.indices.filter { CLICHE_HOOK.containsMatchIn(low[it].trimStart('¿', ' ')) }.forEach { out += QcIssue(it, "cliche", "«¿Sabías que…?» es un gancho gastado") }
        }

        // Cierre.
        if (lines.size >= 3) {
            val last = lines.lastIndex
            if ('?' in lines[last] && plan.format != StoryFormat.ESCENARIO_HIPOTETICO) out += QcIssue(last, "cierre", "termina con una pregunta en lugar de un cierre")
        }

        // Etiquetas de tiempo (sólo si el plan las tiene): se corrigen sin modelo en [fixLabels].
        labels.forEachIndexed { i, l -> if (l != null && i < lines.size && !NarrativeDirector.hasLabel(lines[i], l)) out += QcIssue(i, "etiqueta", "falta el momento «$l»", repairable = false) }

        // Reglas de cada categoría.
        when (plan.genre) {
            "terror" -> {
                lines.indices.filter { it < lines.size - 2 && REVEAL.containsMatchIn(low[it]) }.forEach { out += QcIssue(it, "revelacion", "revela el misterio demasiado pronto") }
                if (lines.none { DARK.containsMatchIn(it.lowercase()) }) out += QcIssue(-1, "categoria", "no hay ningún elemento de tensión (sonido, sombra, silencio…) para un guion de terror", false)
            }
            "humor" -> lines.indices.filter { HUMOR_META.containsMatchIn(low[it]) }.forEach { out += QcIssue(it, "humor", "dice que algo es gracioso en vez de mostrarlo") }
            "curiosidad", "educativo", "medico" -> lines.indices.filter { FIGURE.containsMatchIn(bodies[it]) }.forEach { out += QcIssue(it, "cifra", "contiene una cifra que no está verificada") }
            "hipotetico" -> lines.indices.filter { FIGURE.containsMatchIn(bodies[it]) && Regex("(cient[ií]fic|estudio|seg[uú]n)").containsMatchIn(low[it]) }
                .forEach { out += QcIssue(it, "cifra", "presenta como dato científico algo que es ficción") }
        }

        // Divulgación: el modelo local puede equivocarse en datos; se avisa siempre (no se oculta).
        if (!plan.fiction) out += QcIssue(-1, "verificar", "divulgación generada por un modelo local pequeño: comprueba los datos antes de publicar", false)

        // Duración.
        val est = estimateSeconds(lines, cues)
        if (est < seconds * 0.6f) {
            out += QcIssue(-1, "duracion", "dura unos ${est.toInt()} s; el objetivo es $seconds s", false)
            // Se alargan las líneas más cortas (máx. 3) en lugar de añadir relleno.
            lines.indices.drop(1).sortedBy { words(bodies[it]).size }.take(3).forEach { out += QcIssue(it, "corta", "amplíala con un detalle concreto: el video queda corto") }
        }
        if (est > seconds * 1.4f) out += QcIssue(-1, "duracion", "dura unos ${est.toInt()} s; el objetivo es $seconds s", false)

        // Intenciones de voz.
        cues?.let { c ->
            if (c.size >= 4 && c.map { it.intent }.distinct().size == 1) out += QcIssue(-1, "intencion", "todas las líneas tienen la misma intención de voz («${c[0].intent}»)", false)
            c.forEachIndexed { i, v -> v.emphasis.filterNot { w -> Guion.norm(lines.getOrNull(i) ?: "").contains(Guion.norm(w)) }.forEach { w -> out += QcIssue(i, "enfasis", "énfasis «$w» no aparece en el texto", false) } }
        }

        // Dirección visual: variedad y correspondencia.
        visual?.let { v ->
            v.indices.drop(2).filter { v[it] == v[it - 1] && v[it] == v[it - 2] }.forEach { out += QcIssue(it, "visual", "tres escenas seguidas con el mismo lugar y la misma acción", false) }
        }
        return QcReport(out.distinctBy { Triple(it.line, it.code, it.message) })
    }

    /** Correcciones deterministas (sin modelo): etiquetas de tiempo y su formato. */
    fun fixLabels(lines: List<String>, plan: StoryPlan): List<String> = lines.mapIndexed { i, l ->
        val label = plan.timeLabels.getOrNull(i) ?: return@mapIndexed l
        if (NarrativeDirector.hasLabel(l, label)) return@mapIndexed NarrativeDirector.normalizeLabel(l, label)
        // ¿Empieza por otra etiqueta de la escala? Se sustituye; si no, se antepone.
        val other = (NarrativeDirector.HYPOTHETICAL_TIMES + NarrativeDirector.ALL_TIMES).firstOrNull { NarrativeDirector.hasLabel(l, it) }
        val rest = if (other != null) body(l, other) else l
        "$label. ${stripTimes(rest).replaceFirstChar { it.uppercase() }}"
    }.mapIndexed { i, l ->
        // «Primer minuto. Día tres. …» → «Primer minuto. …»: una sola marca de tiempo por línea.
        val label = plan.timeLabels.getOrNull(i) ?: return@mapIndexed l
        if (!NarrativeDirector.hasLabel(l, label)) l else "$label. ${stripTimes(body(l, label)).replaceFirstChar { it.uppercase() }}"
    }

    private val LEADING_TIME = Regex("^\\s*((primer[oa]?|segund[oa]|tercer[oa]?|[uú]ltim[oa]|un[oa]?|dos|tres|cuatro|cinco|seis|siete|diez|medio|y medio|un año y medio|" +
        "d[ií]a|noche|hora|minuto|segundo|semana|mes|año)( (d[ií]as?|noches?|horas?|minutos?|segundos?|semanas?|mes(es)?|años?|uno|dos|tres|siete|y medio))*( despu[eé]s)?)\\s*[.:,]\\s+",
        RegexOption.IGNORE_CASE)

    /** Quita marcas de tiempo sobrantes al inicio («Día tres.», «Primero.», «Un año y medio después.»). */
    fun stripTimes(s: String): String {
        var t = s.trim()
        repeat(3) { val m = LEADING_TIME.find(t) ?: return t.ifBlank { s.trim() }; val rest = t.substring(m.range.last + 1); if (rest.isBlank()) return t; t = rest }
        return t
    }

    /** Prompt de reparación: el guion entero como contexto, sólo las líneas marcadas a reescribir. */
    fun repairPrompt(lines: List<String>, report: QcReport, plan: StoryPlan, idea: String): Pair<String, String> {
        val f = report.flagged.sorted()
        val system = "Eres editor de guiones de TikTok en español latinoamericano. Corriges solo las líneas que te piden."
        val user = buildString {
            appendLine("Idea: ${idea.trim()}")
            appendLine("Guion actual:")
            lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
            appendLine()
            appendLine("Problemas:")
            f.forEach { i -> appendLine("Línea ${i + 1}: " + report.forLine(i).filter { it.repairable }.joinToString("; ") { it.message }) }
            plan.timeLabels.let { tl -> f.mapNotNull { i -> tl.getOrNull(i)?.let { i to it } } }.takeIf { it.isNotEmpty() }
                ?.let { appendLine("Conserva el momento al inicio: " + it.joinToString(", ") { (i, l) -> "línea ${i + 1} «$l»" } + ".") }
            appendLine("Reescribe SOLO las líneas ${f.joinToString(", ") { "${it + 1}" }}, de 10 a 20 palabras, con algo nuevo y concreto que siga la historia.")
            append("Responde solo con esas líneas numeradas.")
        }
        return system to user
    }

    /**
     * Aplica la respuesta de reparación: sólo reemplaza las líneas marcadas, y sólo si la nueva
     * versión tiene menos problemas que la original. Devuelve el guion y las notas de auditoría.
     */
    fun applyRepair(lines: List<String>, report: QcReport, response: String, plan: StoryPlan, seconds: Int, force: Boolean = false): Pair<List<String>, List<String>> {
        val notes = ArrayList<String>()
        val got = HashMap<Int, String>()
        Regex("^\\s*(\\d{1,2})\\s*[.):-]\\s*(.+)$").let { rx ->
            response.lines().forEach { l -> rx.find(l)?.let { m -> m.groupValues[1].toInt().minus(1).let { k -> if (k !in got) got[k] = m.groupValues[2].trim().trim('"', '«', '»') } } }
        }
        val out = lines.toMutableList()
        report.flagged.sorted().forEach { i ->
            val cand = got[i]
            if (cand.isNullOrBlank()) { notes += "Línea ${i + 1}: la reparación no la devolvió; se conserva."; return@forEach }
            val trial = fixLabels(out.toMutableList().also { it[i] = cand }, plan)
            // Se compara el guion ENTERO: una línea «arreglada» que repite otra no cuenta como mejora.
            val before = check(out, plan, seconds).issues.count { it.repairable }
            val after = check(trial, plan, seconds).issues.count { it.repairable }
            val dup = trial.indices.any { j -> j != i && jaccard(content(trial[j]), content(trial[i])) >= 0.6f }
            if (!dup && (after < before || (force && after <= before && trial[i] != out[i]))) { out[i] = trial[i]; notes += "Línea ${i + 1} reescrita ($before → $after problemas): ${trial[i]}" }
            else notes += "Línea ${i + 1}: la versión nueva no mejoraba ($before → $after); se conserva la original."
        }
        got.keys.filter { it !in report.flagged }.takeIf { it.isNotEmpty() }?.let { notes += "Se ignoraron líneas no pedidas: ${it.joinToString { k -> "${k + 1}" }}." }
        return out to notes
    }
}
