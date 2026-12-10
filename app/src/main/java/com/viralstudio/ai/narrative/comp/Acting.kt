package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.story.VoiceIntent

/**
 * Indicaciones de actuación que un guion puede llevar entre corchetes: `[mysterious, lowering voice]`.
 * NUNCA se pronuncian: el analizador las separa del texto y cada motor de voz recibe sólo lo
 * que de verdad sabe interpretar (ver [ActingDirection]).
 */
enum class ActingTag(
    val id: String,
    /** Formas aceptadas (inglés y español, sin mayúsculas). */
    val aliases: List<String>,
    val label: String,
    /** Indicación corta en inglés para Gemini TTS (`style`). Vacía si es sólo una pausa. */
    val gemini: String,
    val intent: VoiceIntent?,
    /** Silencio REAL antes de la frase siguiente (s). */
    val pauseBefore: Float = 0f,
    /** Android TTS: ajuste suave de velocidad y tono (controles reales del motor del sistema). */
    val rate: Float = 1f,
    val pitch: Float = 1f,
    /** Sonido no verbal (risa, suspiro): sólo un motor generativo puede producirlo. */
    val nonVerbal: Boolean = false,
) {
    MYSTERIOUS("mysterious", listOf("misterioso", "misteriosa", "mysterious"), "misterio", "mysterious", VoiceIntent.SUSPENSO, rate = 0.95f, pitch = 0.97f),
    LOWERING("lowering voice", listOf("lowering voice", "voz baja", "bajando la voz", "low voice"), "bajando la voz", "lowering the voice", VoiceIntent.SUSPENSO, rate = 0.95f, pitch = 0.95f),
    WHISPERS("whispers", listOf("whispers", "whisper", "whispering", "susurra", "susurrando"), "susurro", "whispering", VoiceIntent.SUSPENSO, rate = 0.94f, pitch = 0.96f),
    SUSPENSE("building suspense", listOf("building suspense", "suspense", "suspenso", "creciendo en suspenso"), "suspenso creciente", "building suspense", VoiceIntent.SUSPENSO, rate = 0.96f),
    SHOCKED("shocked", listOf("shocked", "impactado", "sorprendido", "surprised"), "impacto", "shocked", VoiceIntent.SORPRESA, rate = 1.03f, pitch = 1.05f),
    VERY_DRAMATIC("very dramatic", listOf("very dramatic", "dramatic", "muy dramático", "dramático", "dramatico"), "muy dramático", "very dramatic", VoiceIntent.REVELACION, rate = 0.94f, pitch = 0.98f),
    DRAMATIC_PAUSE("dramatic pause", listOf("dramatic pause", "pausa dramática", "pausa dramatica"), "pausa dramática", "", null, pauseBefore = 0.9f),
    PAUSE("pause", listOf("pause", "pausa"), "pausa", "", null, pauseBefore = 0.5f),
    LONG_PAUSE("long pause", listOf("long pause", "pausa larga"), "pausa larga", "", null, pauseBefore = 1.2f),
    DEADPAN("deadpan", listOf("deadpan", "inexpresivo", "seco", "impasible"), "inexpresivo", "deadpan", VoiceIntent.IRONIA, rate = 0.97f, pitch = 0.97f),
    SLOW_SERIOUS("slow and serious", listOf("slow and serious", "lento y serio", "serious", "serio"), "lento y serio", "slow and serious", VoiceIntent.SERIEDAD, rate = 0.92f, pitch = 0.96f),
    SARCASTIC("sarcastic", listOf("sarcastic", "sarcástico", "sarcastico", "irónico", "ironico"), "sarcástico", "sarcastic", VoiceIntent.IRONIA),
    CHUCKLES("chuckles", listOf("chuckles", "chuckle", "laughs", "laughing", "ríe", "se ríe", "risita"), "risa breve", "chuckles softly", VoiceIntent.HUMOR, nonVerbal = true),
    SIGHS("sighs", listOf("sighs", "sigh", "suspira"), "suspiro", "sighs", VoiceIntent.CALMA, nonVerbal = true),
    WARM("warm", listOf("warm", "cálido", "calido", "cálida"), "cálido", "warm", VoiceIntent.CALMA, rate = 0.98f, pitch = 1.01f),
    RELAXED("relaxed", listOf("relaxed", "relajado", "relajada", "calm", "calma"), "relajado", "relaxed", VoiceIntent.CALMA, rate = 0.97f),
    EXCITED("excited", listOf("excited", "emocionado", "entusiasmado", "energetic"), "entusiasmo", "excited", VoiceIntent.ENTUSIASMO, rate = 1.06f, pitch = 1.04f),
    SCARED("scared", listOf("scared", "afraid", "asustado", "con miedo", "terrified"), "miedo", "scared", VoiceIntent.MIEDO, rate = 0.97f, pitch = 1.02f),
    SAD("sad", listOf("sad", "triste", "melancholic", "melancólico"), "tristeza", "sad", VoiceIntent.TRISTEZA, rate = 0.93f, pitch = 0.96f),
    URGENT("urgent", listOf("urgent", "urgente", "fast", "rápido", "rapido"), "urgencia", "urgent", VoiceIntent.URGENCIA, rate = 1.08f),
    CURIOUS("curious", listOf("curious", "curioso", "intrigued", "intrigado"), "curiosidad", "curious", VoiceIntent.CURIOSIDAD, rate = 1.01f, pitch = 1.02f),
    SLOW("slow", listOf("slow", "lento", "slowly", "despacio"), "lento", "slowly", null, rate = 0.92f),
    EPIC("epic", listOf("epic", "épico", "epico", "grandioso"), "épico", "epic, grand", VoiceIntent.REVELACION, rate = 0.95f, pitch = 0.97f),
    ;

    companion object {
        private val byAlias: Map<String, ActingTag> = values().flatMap { t -> (t.aliases + t.id).map { norm(it) to t } }.toMap()
        fun of(s: String): ActingTag? = byAlias[norm(s)]
        val IDS = values().map { it.id }
        private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    }
}

/** Una línea de voz: unidad que se sintetiza por separado (por eso su duración es REAL). */
data class VoiceLine(
    /** Texto que se pronuncia (sin etiquetas). */
    val text: String,
    /** Etiquetas activas en esta línea. */
    val tags: List<ActingTag>,
    /** Posición del texto dentro de [ActingScript.spoken] (inicio incluido, fin excluido). */
    val start: Int,
    val end: Int,
    /** Silencio REAL antes y después (s). */
    val pauseBefore: Float,
    val pauseAfter: Float,
    /** Etiquetas no reconocidas o no verbales: se informan, nunca se leen. */
    val notes: List<String> = emptyList(),
)

/**
 * Guion analizado: texto hablado (limpio) + líneas de voz con su dirección.
 *
 * Las líneas se cortan en finales de frase y en los puntos suspensivos: así cada pausa cómica
 * es un silencio real entre dos síntesis, no algo que el motor «deba adivinar», y cada plano
 * empieza exactamente al comienzo de una línea (anclas por posición, no por palabras sueltas).
 */
class ActingScript(val source: String, val spoken: String, val lines: List<VoiceLine>, val unknownTags: List<String>) {

    /** Línea que contiene la posición [pos] del texto hablado. */
    fun lineAt(pos: Int): Int = lines.indexOfFirst { pos >= it.start && pos < it.end }.let { if (it >= 0) it else lines.indexOfLast { l -> l.start <= pos } }

    companion object {
        /** Pausa tras puntos suspensivos (pausa cómica / de suspenso). */
        const val ELLIPSIS_PAUSE = 0.5f
        /** Pausa tras un punto final. */
        const val SENTENCE_PAUSE = 0.22f

        fun parse(source: String): ActingScript {
            data class Run(val text: String, val tags: List<ActingTag>, val pauseBefore: Float, val notes: List<String>)
            val runs = ArrayList<Run>()
            val unknown = ArrayList<String>()
            var active = emptyList<ActingTag>()
            var pendingPause = 0f
            var pendingNotes = ArrayList<String>()
            var newGroup = true
            val re = Regex("\\[([^\\]]*)]")
            var last = 0
            fun flushText(t: String) {
                if (t.isBlank()) return
                runs += Run(t, active, pendingPause, pendingNotes.toList())
                pendingPause = 0f; pendingNotes = ArrayList(); newGroup = true
            }
            for (m in re.findAll(source)) {
                flushText(source.substring(last, m.range.first))
                last = m.range.last + 1
                val tags = m.groupValues[1].split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                // Etiquetas consecutivas se acumulan; un grupo nuevo tras texto reemplaza el anterior.
                if (newGroup) { active = emptyList(); newGroup = false }
                for (raw in tags) {
                    val t = ActingTag.of(raw)
                    when {
                        t == null -> { unknown += raw; pendingNotes += "etiqueta desconocida «$raw» (no se lee)" }
                        t.pauseBefore > 0f && t.gemini.isEmpty() -> pendingPause = maxOf(pendingPause, t.pauseBefore)
                        else -> active = active + t
                    }
                }
            }
            flushText(source.substring(last))

            // Texto hablado y líneas (cortes en . ? ! y en … / ...)
            val sb = StringBuilder()
            val lines = ArrayList<VoiceLine>()
            val cut = Regex("(\\.\\.\\.|…|[.!?]+)(?=\\s|$)")
            for (r in runs) {
                val text = r.text.replace(Regex("\\s+"), " ").trim()
                var pos = 0
                var first = true
                val pieces = ArrayList<Pair<String, Boolean>>() // texto, termina en suspensivos
                for (m in cut.findAll(text)) {
                    val piece = text.substring(pos, m.range.last + 1).trim()
                    if (piece.isNotEmpty()) pieces += piece to (m.value == "..." || m.value == "…")
                    pos = m.range.last + 1
                }
                text.substring(pos).trim().takeIf { it.isNotEmpty() }?.let { pieces += it to false }
                for ((piece, ellipsis) in pieces) {
                    if (sb.isNotEmpty()) sb.append(' ')
                    val start = sb.length
                    sb.append(piece)
                    lines += VoiceLine(piece, r.tags, start, sb.length,
                        pauseBefore = if (first) r.pauseBefore else 0f,
                        pauseAfter = if (ellipsis) ELLIPSIS_PAUSE else SENTENCE_PAUSE,
                        notes = if (first) r.notes + r.tags.filter { it.nonVerbal }.map { "«${it.id}»: sonido no verbal" } else emptyList())
                    first = false
                }
            }
            return ActingScript(source, sb.toString(), lines, unknown)
        }
    }
}

/**
 * Qué recibe cada motor de una línea con etiquetas. Sólo se usan controles que el motor tiene
 * de verdad; lo demás se informa en [limitations].
 */
data class ActingDirection(
    val geminiStyle: String,
    val androidRate: Float,
    val androidPitch: Float,
    val intent: VoiceIntent?,
    val pauseBefore: Float,
    val pauseAfter: Float,
    val limitations: List<String>,
) {
    companion object {
        fun of(line: VoiceLine): ActingDirection {
            val styled = line.tags.filter { it.gemini.isNotEmpty() }
            val rate = line.tags.fold(1f) { a, t -> a * t.rate }.coerceIn(0.85f, 1.12f)
            val pitch = line.tags.fold(1f) { a, t -> a * t.pitch }.coerceIn(0.9f, 1.08f)
            val lim = ArrayList<String>()
            if (styled.isNotEmpty()) lim += "Chatterbox LATAM: «${styled.joinToString { it.id }}» no tiene un control comprobado (la emoción medida no supera la variación entre semillas); se interpreta con pausas y puntuación."
            if (line.tags.any { it.nonVerbal }) lim += "«${line.tags.filter { it.nonVerbal }.joinToString { it.id }}»: sólo Gemini puede producir sonidos no verbales; Chatterbox y Android lo omiten (no se lee la etiqueta)."
            return ActingDirection(
                geminiStyle = styled.joinToString(", ") { it.gemini },
                androidRate = rate, androidPitch = pitch,
                intent = line.tags.firstNotNullOfOrNull { it.intent },
                pauseBefore = line.pauseBefore, pauseAfter = line.pauseAfter,
                limitations = lim + line.notes,
            )
        }
    }
}
