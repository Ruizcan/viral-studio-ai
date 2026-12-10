package com.viralstudio.ai.narrative.story

/** Tipo de afirmación de una línea del guion. */
enum class ClaimKind(val id: String, val label: String) {
    HECHO("hecho", "hecho verificable"),
    HIPOTESIS("hipotesis", "hipótesis"),
    FICCION("ficcion", "ficción"),
    HUMOR("humor", "humor"),
    OPINION("opinion", "opinión"),
    NINGUNA("ninguna", "sin afirmación");

    companion object { fun of(id: String?) = values().firstOrNull { it.id == id?.trim()?.lowercase() } }
}

/** Fuente encontrada por la búsqueda de Google del modelo en línea (grounding). */
data class WebSource(val uri: String, val title: String)

data class Claim(
    val line: Int,
    val text: String,
    val kind: ClaimKind,
    val supported: Boolean,
    val factId: String? = null,
    val source: String? = null,
    val problem: String? = null,
    /** Quién clasificó la línea: el modelo («modelo») o las reglas de la app («reglas»). */
    val by: String = "reglas",
)

data class ClaimReport(val claims: List<Claim>) {
    val unsupported: List<Claim> get() = claims.filter { it.kind == ClaimKind.HECHO && !it.supported }
    /** Con afirmaciones sin respaldo NO se exporta automáticamente (sólo con aprobación manual). */
    val blocked: Boolean get() = unsupported.isNotEmpty()
    fun summary(): String {
        val by = claims.groupingBy { it.kind }.eachCount()
        val counts = ClaimKind.values().filter { (by[it] ?: 0) > 0 }.joinToString(" · ") { "${by[it]} ${it.label}" }
        return if (blocked) "$counts · ${unsupported.size} sin respaldo (bloquea la exportación automática)" else "$counts · todo hecho tiene respaldo"
    }
    fun lines(): List<String> = claims.map { c ->
        "Línea ${c.line + 1} [${c.kind.label}${if (c.by == "modelo") ", según el modelo" else ""}]: " + when {
            c.kind != ClaimKind.HECHO -> "no se presenta como dato"
            c.supported -> "respaldado por ${c.factId ?: "búsqueda"} · ${c.source ?: ""}".trimEnd(' ', '·')
            else -> "SIN RESPALDO — ${c.problem ?: "no coincide con ningún hecho verificado"}"
        }
    }
}

/**
 * Control de información inventada para TODAS las categorías: clasifica cada línea (hecho,
 * hipótesis, ficción, humor, opinión) y exige respaldo a los hechos: un hecho verificado de la
 * base de la app ([SkillLibrary.facts], con fuente) o una fuente de la búsqueda de Google del
 * modelo en línea. Un hecho sin respaldo se intenta corregir; si no se puede, el guion queda
 * bloqueado para la exportación automática. Un aviso no basta para aprobarlo.
 *
 * Las reglas son conservadoras: ante la duda, una frase declarativa en divulgación se trata
 * como hecho (y necesita respaldo); en ficción, sólo las frases con señales científicas claras
 * (cifras con unidades, «los científicos», «estudios», términos biológicos…) se tratan como hecho.
 */
object ClaimGuard {
    private val HEDGE = Regex("\\b(se cree|creen|podr[ií]a|podr[ií]an|quiz[aá]s?|tal vez|probablemente|se piensa|hip[oó]tesis|se estudia|se sigue estudiando|no se sabe|todav[ií]a no se sabe|seg[uú]n algunos|parece que|es posible que|sugiere|sugieren|se sospecha|una de las ideas|no est[aá] demostrado|aproximadamente se estima)\\b")
    private val OPINION = Regex("\\b(creo que|me parece|para m[ií]|lo mejor|deber[ií]as|vale la pena|es incre[ií]ble|es fascinante|hermos[oa]|maravillos[oa]|me encanta|en mi opini[oó]n|de lo que parece|de lo que imaginas|m[aá]s raro|m[aá]s extra[nñ]o|lo m[aá]s bonito)\\b")
    private val IMPERATIVE = Regex("^(mira|imagina|piensa|compru[eé]balo|prueba|consulta|recuerda|f[ií]jate|ponte|busca|lee|escucha|cierra|abre|toca|regla f[aá]cil)\\b")
    private val FICTION_MARK = Regex("\\b(imagina|imagin[aá]|en esta historia|so[nñ]aste|suponte|sup[oó]n que)\\b")
    /** Señales de que una frase presenta información científica. */
    private val SCIENCE = Regex("(\\d|%|por ciento|cient[ií]fic|estudio|investigaci|seg[uú]n|est[aá] demostrado|se ha demostrado|la ciencia|c[eé]lula|prote[ií]na|hormona|neurona|bacteria|virus|[oó]rgano|gen\\b|genes|mol[eé]cula|[aá]tomo|bacterias|enzima|sangre|cerebro|coraz[oó]n|pulm[oó]n|h[ií]gado|ri[nñ]|hueso|m[uú]sculo|piel\\b|ox[ií]geno|gravedad|atm[oó]sfera|temperatura|grados|kil[oó]metro|metros|cent[ií]metro|millones|a[nñ]os luz|velocidad|especie|evoluci[oó]n|planeta|galaxia|sistema solar)")
    private val STRONG_SCIENCE = Regex("(\\d\\s*(%|°|grados|km|kil[oó]metros|metros|cent[ií]metros|mil[ií]metros|a[nñ]os|horas|minutos|segundos|veces)|cient[ií]ficos (descubrieron|demostraron|dicen|confirmaron)|estudios? (demuestra|demuestran|muestra|muestran|revel)|est[aá] (cient[ií]ficamente )?demostrado|seg[uú]n la ciencia|la ciencia (dice|demuestra)" +
        "|\\d\\s*(por ciento|d[ií]as|semanas|meses|kilos?|kg|calor[ií]as|litros?|vasos)" +
        // efectos sobre la salud dichos como algo seguro (curar, eliminar toxinas, prevenir…)
        "|\\b(cura|curan|sana|sanan|elimina|eliminan|previene|previenen|desintoxica|desintoxican|depura|depuran|revierte|revierten|quema grasa|reduce el riesgo|aumenta el riesgo|provoca c[aá]ncer|causa c[aá]ncer)\\b[^.]*\\b(toxinas|c[aá]ncer|enfermedad|diabetes|infecci|grasa|h[ií]gado|ri[nñ]ones|sangre|coraz[oó]n|cerebro|presi[oó]n|colesterol|az[uú]car|v[ií]rus|bacteria|inflamaci))")
    private val SECOND_PERSON_STORY = Regex("\\b(te |tu |tus |t[uú] |despiertas|descubres|sientes|ves |oyes|caminas)")
    val NONFICTION = setOf("curiosidad", "educativo", "medico")

    /** Clasificación por reglas (para el modelo local, o para revisar la del modelo en línea). */
    fun classify(text: String, genre: String): ClaimKind {
        val t = text.trim()
        val l = t.lowercase()
        val words = t.split(Regex("\\s+")).size
        if (t.endsWith("?") || t.startsWith("¿")) return ClaimKind.NINGUNA
        if (IMPERATIVE.containsMatchIn(l) || "consulta a un profesional" in l) return ClaimKind.NINGUNA
        if (OPINION.containsMatchIn(l)) return ClaimKind.OPINION
        if (HEDGE.containsMatchIn(l)) return ClaimKind.HIPOTESIS
        if (FICTION_MARK.containsMatchIn(l)) return ClaimKind.FICCION
        return if (genre in NONFICTION) {
            if (words < 5 && !SCIENCE.containsMatchIn(l)) ClaimKind.NINGUNA else ClaimKind.HECHO
        } else {
            when {
                STRONG_SCIENCE.containsMatchIn(l) -> ClaimKind.HECHO
                SCIENCE.containsMatchIn(l) && !SECOND_PERSON_STORY.containsMatchIn(l) && genre == "hipotetico" && Regex("\\b(es|son|tiene|tienen|produce|producen|hace que)\\b").containsMatchIn(l) -> ClaimKind.HECHO
                genre == "humor" -> ClaimKind.HUMOR
                else -> ClaimKind.FICCION
            }
        }
    }

    /** ¿Lo respalda algún hecho? Devuelve el hecho o el motivo por el que no. */
    fun support(text: String, facts: List<VerifiedFact>, hinted: VerifiedFact? = null): Pair<VerifiedFact?, String?> {
        val cs = TextMatch.stems(text)
        if (cs.isEmpty()) return null to "frase sin contenido comprobable"
        val nums = TextMatch.numbers(text)
        // El hecho debe cubrir casi todo el contenido de la frase: compartir palabras no basta
        // («el cielo es azul porque refleja el mar» comparte «cielo» y «azul» con el hecho real).
        var best: VerifiedFact? = null; var bestMissing = Int.MAX_VALUE; var bestShared = 0
        for (f in (listOfNotNull(hinted) + facts).distinctBy { it.id }) {
            val fs = TextMatch.stems(f.texto) + f.claves.flatMap { TextMatch.stems(it) }
            val shared = cs.intersect(fs).size
            val missing = cs.size - shared
            if (shared > 0 && (missing < bestMissing || (missing == bestMissing && f == hinted))) { best = f; bestMissing = missing; bestShared = shared }
        }
        val allowed = maxOf(1, (cs.size * 0.4).toInt())
        val minShared = if (cs.size <= 2) 1 else 2
        if (best == null || bestShared < minShared || bestMissing > allowed) {
            return null to (if (best != null && bestShared >= minShared) "se parece a «${best.texto.take(70)}» pero añade información que el hecho no dice" else "no coincide con ningún hecho verificado")
        }
        val missing = nums - TextMatch.numbers(best.texto, all = true)
        if (missing.isNotEmpty()) return null to "cifra «${missing.joinToString()}» que no figura en el hecho verificado ${best.id}"
        return best to null
    }

    /**
     * Revisa el guion. [modelKinds]/[modelFacts]: lo que declaró el modelo en línea por línea (se
     * revisa: si dice «opinión» pero la frase tiene señales científicas fuertes, se trata como
     * hecho). [web]: fuentes de la búsqueda de Google que respaldan cada línea (si se usó).
     */
    fun check(lines: List<String>, genre: String, facts: List<VerifiedFact>, byId: (String?) -> VerifiedFact? = { null },
              modelKinds: List<String?> = emptyList(), modelFacts: List<String?> = emptyList(), web: List<List<WebSource>> = emptyList()): ClaimReport =
        ClaimReport(lines.mapIndexed { i, t ->
            val rule = classify(t, genre)
            val declared = ClaimKind.of(modelKinds.getOrNull(i))
            val kind = when {
                declared == null -> rule
                declared != ClaimKind.HECHO && STRONG_SCIENCE.containsMatchIn(t.lowercase()) && !HEDGE.containsMatchIn(t.lowercase()) -> ClaimKind.HECHO
                declared != ClaimKind.HECHO && genre in NONFICTION && rule == ClaimKind.HECHO && declared == ClaimKind.OPINION && SCIENCE.containsMatchIn(t.lowercase()) -> ClaimKind.HECHO
                else -> declared
            }
            val by = if (declared != null && kind == declared) "modelo" else "reglas"
            if (kind != ClaimKind.HECHO) return@mapIndexed Claim(i, t, kind, true, by = by)
            val (f, why) = support(t, facts, byId(modelFacts.getOrNull(i)))
            when {
                f != null -> Claim(i, t, kind, true, f.id, f.fuente, by = by)
                web.getOrNull(i).orEmpty().isNotEmpty() -> web[i].let { s -> Claim(i, t, kind, true, null, s.joinToString("; ") { "${it.title} (${it.uri})" }, by = by) }
                else -> Claim(i, t, kind, false, problem = why, by = by)
            }
        })

    /** Petición de corrección SÓLO de las líneas sin respaldo, con los hechos disponibles. */
    fun repairPrompt(lines: List<String>, report: ClaimReport, facts: List<VerifiedFact>, fiction: Boolean): Pair<String, String> {
        val sys = "Eres editor de datos de un guion en español latinoamericano. Corriges afirmaciones sin respaldo sin inventar datos nuevos."
        val user = buildString {
            appendLine("Guion completo:")
            lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
            appendLine()
            appendLine("Estas líneas presentan como hecho algo que no está respaldado:")
            report.unsupported.forEach { appendLine("${it.line + 1}. ${it.text} (${it.problem})") }
            if (facts.isNotEmpty()) { appendLine("Hechos verificados que SÍ puedes usar:"); facts.take(6).forEach { appendLine("- ${it.texto}") } }
            appendLine(if (fiction) "Reescribe cada línea como ficción clara (sin datos científicos) o usando solo un hecho verificado."
                else "Reescribe cada línea usando solo un hecho verificado, o conviértela en hipótesis explícita («los científicos creen…») si es una idea razonable; nunca inventes cifras.")
            append("Responde SOLO con esas líneas, con su número, punto y la frase nueva.")
        }
        return sys to user
    }

    /**
     * Última corrección sin modelo: si un hecho verificado trata claramente lo mismo, la línea se
     * sustituye por ese hecho (se informa). Devuelve las líneas y las notas.
     */
    fun correctWithFacts(lines: List<String>, report: ClaimReport, facts: List<VerifiedFact>): Pair<List<String>, List<String>> {
        val out = lines.toMutableList(); val notes = ArrayList<String>()
        val used = HashSet<String>()
        for (c in report.unsupported) {
            val cs = TextMatch.stems(c.text)
            val best = facts.filter { it.id !in used }.maxByOrNull { TextMatch.stems(it.texto + " " + it.claves.joinToString(" ")).intersect(cs).size }
            val shared = best?.let { TextMatch.stems(it.texto + " " + it.claves.joinToString(" ")).intersect(cs).size } ?: 0
            if (best != null && shared >= 2 && out.none { it == best.texto }) {
                out[c.line] = best.texto; used += best.id
                notes += "Línea ${c.line + 1}: afirmación sin respaldo sustituida por el hecho verificado ${best.id} («${best.texto.take(60)}…»)."
            }
        }
        return out to notes
    }
}
