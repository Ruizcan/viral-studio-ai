package com.viralstudio.ai.narrative.story

/** Evaluación de un remate (0–10 por criterio). */
data class PunchScore(
    val text: String,
    val originality: Double,
    val contrast: Double,
    val surprise: Double,
    val irony: Double,
    val coherence: Double,
    /** El remate explica el chiste («lo gracioso es que…», «porque…»). */
    val explains: Boolean,
    /** Remate genérico («y así aprendí la lección», «nunca más»…). */
    val generic: Boolean,
    val total: Double,
    /** Puntuación del modelo en línea, si la dio (0–10). */
    val judged: Double? = null,
) {
    fun summary() = "%.1f/10 (original %.0f · contraste %.0f · sorpresa %.0f · ironía %.0f · coherencia %.0f%s%s%s)".format(
        total, originality, contrast, surprise, irony, coherence,
        if (explains) " · EXPLICA EL CHISTE" else "", if (generic) " · GENÉRICO" else "", judged?.let { " · juez %.1f".format(it) } ?: "")
}

data class HumorReport(val chosen: PunchScore, val candidates: List<PunchScore>, val replaced: Boolean) {
    val weak get() = chosen.total < 5.0 || chosen.explains || chosen.generic
    fun lines(): List<String> = listOf("Remate elegido: «${chosen.text}» · ${chosen.summary()}" + if (replaced) " (sustituye al original)" else "") +
        candidates.filter { it.text != chosen.text }.map { "Alternativa: «${it.text}» · ${it.summary()}" } +
        (if (weak) listOf("AVISO: el mejor remate sigue siendo débil; conviene revisarlo en la prueba del guion.") else emptyList())
}

/**
 * Humor: un remate no basta con «planteamiento + remate». Se generan remates alternativos y se
 * evalúan por originalidad, contraste, sorpresa, ironía, coherencia y por NO explicar el chiste.
 * Las reglas son heurísticas medibles (palabras compartidas con el planteamiento, novedad,
 * marcas de contraste, parecido con remates genéricos…); con el modelo en línea se combinan con
 * su propia evaluación. No sustituyen a escuchar el video: se muestran como orientación.
 */
object ComedyEngine {
    private val EXPLAINS = Regex("\\b(lo gracioso|jaja|jeje|chiste|es decir|o sea|resulta gracioso|ir[oó]nicamente|qu[eé] iron[ií]a|lo divertido|lo chistoso)\\b|\\bporque\\b")
    private val GENERIC = listOf(
        "y así aprendí la lección", "nunca más", "moraleja", "así es la vida", "qué ironía", "plot twist", "y todos rieron",
        "colorín colorado", "fin de la historia", "no lo puedo creer", "la vida es así", "y vivieron felices", "nunca lo olvidaré",
        "lo que pasó después te sorprenderá", "y eso fue todo", "qué día",
    )
    private val CONTRAST = Regex("\\b(pero|en cambio|aunque|resulta que|en realidad|ni siquiera|sin embargo|mientras|lo [uú]nico|en vez de|al final|no era|era (solo|s[oó]lo)|sigue)\\b")
    private val IRONY = Regex("\\b(por fin|justo|claro|por supuesto|exactamente|perfect[oa]|ideal|feliz|gracias|tambi[eé]n cuenta|el [uú]nico|la [uú]nica|mejor que nunca|como siempre|ment[ií])\\b")

    private fun genericLike(t: String): Boolean {
        val l = TextMatch.plain(t)
        return GENERIC.any { TextMatch.plain(it) in l } || GENERIC.any { TextMatch.jaccard(TextMatch.stems(it), TextMatch.stems(t)) >= 0.5 }
    }

    /** Puntúa [punch] tras el [setup]; [others] = otras alternativas (para la originalidad). */
    fun score(setup: List<String>, punch: String, others: List<String> = emptyList(), judged: Double? = null): PunchScore {
        val ps = TextMatch.stems(punch)
        val ss = setup.flatMap { TextMatch.stems(it) }.toSet()
        val shared = ps.intersect(ss).size
        val fresh = ps.size - shared
        val words = punch.trim().split(Regex("\\s+")).size
        val coherence = (if (shared == 0) 2.0 else 4.0 + shared * 2.0).coerceAtMost(10.0)
        val surprise = if (ps.isEmpty()) 0.0 else (10.0 * fresh / ps.size).coerceIn(0.0, 10.0).let { if (shared == 0) it * 0.5 else it }
        val l = punch.lowercase()
        val twoBeats = punch.trim().trimEnd('.', '!').split(Regex("[.!]\\s+")).size >= 2
        val contrast = (if (CONTRAST.containsMatchIn(l)) 7.0 else 3.0) + (if (twoBeats) 2.0 else 0.0)
        val irony = (if (IRONY.containsMatchIn(l)) 7.0 else 3.0) + (if (shared > 0 && twoBeats) 1.0 else 0.0)
        val maxSim = others.filter { it != punch }.maxOfOrNull { TextMatch.jaccard(ps, TextMatch.stems(it)) } ?: 0.0
        val generic = genericLike(punch)
        val originality = (10.0 * (1 - maxSim) - if (generic) 6.0 else 0.0).coerceIn(0.0, 10.0)
        val explains = EXPLAINS.containsMatchIn(l)
        var total = 0.25 * coherence + 0.2 * surprise + 0.15 * contrast.coerceAtMost(10.0) + 0.15 * irony.coerceAtMost(10.0) + 0.25 * originality
        if (explains) total -= 3.0
        if (words > 18) total -= 1.5 else if (words <= 12) total += 0.5
        total = total.coerceIn(0.0, 10.0)
        if (judged != null) total = 0.5 * total + 0.5 * judged.coerceIn(0.0, 10.0)
        return PunchScore(punch.trim(), originality, contrast.coerceAtMost(10.0), surprise, irony.coerceAtMost(10.0), coherence, explains, generic, total, judged)
    }

    /** Elige el mejor remate entre el original y las alternativas. [judged]: nota del modelo por texto. */
    fun choose(setup: List<String>, original: String, alternatives: List<String>, judged: Map<String, Double> = emptyMap()): HumorReport {
        val all = (listOf(original) + alternatives).map { it.trim() }.filter { it.isNotBlank() }.distinctBy { TextMatch.plain(it) }
        val scores = all.map { score(setup, it, all, judged[it]) }
        val best = scores.maxByOrNull { it.total }!!
        // Sólo se cambia el original si la alternativa es claramente mejor (evita cambios por ruido).
        val orig = scores.first()
        val chosen = if (best !== orig && best.total >= orig.total + 0.5) best else orig
        return HumorReport(chosen, scores, chosen !== orig)
    }

    /** Petición de remates alternativos al modelo local (una llamada, [n] remates). */
    fun alternativesPrompt(lines: List<String>, n: Int = 3): Pair<String, String> {
        val sys = "Eres guionista de comedia en español latinoamericano. Escribes remates cortos, sorprendentes y coherentes."
        val user = buildString {
            appendLine("Historia (la última línea es el remate actual):")
            lines.forEachIndexed { i, l -> appendLine("${i + 1}. $l") }
            appendLine()
            appendLine("Escribe $n remates DISTINTOS para sustituir la última línea.")
            appendLine("Cada remate: menos de 14 palabras, retoma algo de la historia, sorprende y NO explica el chiste.")
            appendLine("Prohibido: «nunca más», «aprendí la lección», «jaja», «lo gracioso es».")
            append("Responde solo con $n líneas numeradas.")
        }
        return sys to user
    }

    fun parseAlternatives(text: String): List<String> = text.lines().map { it.trim() }
        .mapNotNull { Regex("^\\s*(\\d+)[.)-]\\s*(.+)$").find(it)?.groupValues?.get(2)?.trim()?.trim('"', '«', '»', '*') }
        .filter { it.split(' ').size in 2..24 }
}
