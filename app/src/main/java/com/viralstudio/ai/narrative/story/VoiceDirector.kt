package com.viralstudio.ai.narrative.story

import com.viralstudio.ai.narrative.VoiceCueSpec
import com.viralstudio.ai.narrative.script.Guion

/** Intención emocional de un fragmento narrado. */
enum class VoiceIntent(val id: String, val label: String, val pace: String, val english: String) {
    CURIOSIDAD("curiosidad", "Curiosidad", "normal", "curious, intrigued"),
    SORPRESA("sorpresa", "Sorpresa", "normal", "genuinely surprised"),
    SUSPENSO("suspenso", "Suspenso", "lento", "hushed and suspenseful, holding tension"),
    MIEDO("miedo", "Miedo", "lento", "tense and frightened, almost whispering"),
    IRONIA("ironia", "Ironía", "normal", "dry and ironic, deadpan"),
    HUMOR("humor", "Humor", "normal", "amused, with comic timing and a smile in the voice"),
    SERIEDAD("seriedad", "Seriedad", "normal", "serious and grounded"),
    URGENCIA("urgencia", "Urgencia", "rapido", "urgent and fast"),
    CALMA("calma", "Calma", "lento", "calm and warm"),
    REVELACION("revelacion", "Revelación", "lento", "slow, weighty reveal"),
    TRISTEZA("tristeza", "Tristeza", "lento", "soft and melancholic"),
    ENTUSIASMO("entusiasmo", "Entusiasmo", "rapido", "excited and energetic");

    companion object {
        fun of(id: String?) = values().firstOrNull { it.id == id }
        val IDS = values().map { it.id }
    }
}

/**
 * Director emocional de la voz: asigna a cada fragmento intención, intensidad, ritmo, pausas y
 * palabras con énfasis, a partir de su papel en la historia, la categoría y el propio texto.
 * Es puro y determinista. Qué parte de esto llega al audio depende del motor: ver
 * `voice/NarrationDirector.kt` (sólo se aplica lo que cada motor admite de verdad).
 */
object VoiceDirector {

    private fun base(role: String?, genre: String, pos: Float, hook: HookType?): VoiceIntent = when (role) {
        Roles.GANCHO -> when {
            genre == "terror" -> VoiceIntent.SUSPENSO
            genre in setOf("curiosidad", "educativo") && hook in setOf(HookType.AFIRMACION, HookType.CONTRADICCION, HookType.CONSECUENCIA) -> VoiceIntent.SORPRESA
            genre == "humor" && hook == HookType.SITUACION -> VoiceIntent.IRONIA
            else -> VoiceIntent.CURIOSIDAD
        }
        Roles.MOMENTO -> when (genre) {
            "terror" -> if (pos < 0.5f) VoiceIntent.SUSPENSO else VoiceIntent.MIEDO
            "humor" -> if (pos < 0.5f) VoiceIntent.IRONIA else VoiceIntent.HUMOR
            else -> when {
                pos < 0.3f -> VoiceIntent.SORPRESA
                pos < 0.5f -> VoiceIntent.ENTUSIASMO
                pos < 0.7f -> VoiceIntent.CURIOSIDAD
                else -> VoiceIntent.SERIEDAD
            }
        }
        Roles.PLANTEAMIENTO, Roles.NORMALIDAD -> if (genre == "humor") VoiceIntent.IRONIA else VoiceIntent.CALMA
        Roles.CONTRASTE -> VoiceIntent.SORPRESA
        Roles.DESARROLLO -> when (genre) { "humor" -> VoiceIntent.HUMOR; "terror" -> VoiceIntent.SUSPENSO; else -> VoiceIntent.CURIOSIDAD }
        Roles.ESCALADA -> if (genre == "humor") VoiceIntent.HUMOR else VoiceIntent.URGENCIA
        Roles.IRONIA -> VoiceIntent.IRONIA
        Roles.REMATE -> VoiceIntent.HUMOR
        Roles.PISTA -> VoiceIntent.SUSPENSO
        Roles.TENSION -> if (genre == "terror") VoiceIntent.MIEDO else if (genre == "humor") VoiceIntent.URGENCIA else VoiceIntent.SUSPENSO
        Roles.GIRO -> if (genre == "terror") VoiceIntent.MIEDO else VoiceIntent.SORPRESA
        Roles.REVELACION -> VoiceIntent.REVELACION
        Roles.CAUSA -> VoiceIntent.SERIEDAD
        Roles.MECANISMO -> if (genre in setOf("educativo", "medico")) VoiceIntent.CALMA else VoiceIntent.CURIOSIDAD
        Roles.CONSECUENCIA -> if (genre == "medico") VoiceIntent.SERIEDAD else VoiceIntent.SORPRESA
        Roles.DATO -> VoiceIntent.SORPRESA
        Roles.DISCUSION -> VoiceIntent.CURIOSIDAD
        Roles.LADO_A -> VoiceIntent.CURIOSIDAD
        Roles.LADO_B -> VoiceIntent.SORPRESA
        Roles.DESCUBRIMIENTO -> if (genre == "terror") VoiceIntent.SUSPENSO else VoiceIntent.CURIOSIDAD
        Roles.CIERRE -> when (genre) { "terror" -> VoiceIntent.MIEDO; "curiosidad" -> VoiceIntent.ENTUSIASMO; else -> VoiceIntent.CALMA }
        else -> when (genre) { "terror" -> VoiceIntent.SUSPENSO; "humor" -> VoiceIntent.HUMOR; "medico", "educativo" -> VoiceIntent.CALMA; else -> VoiceIntent.CURIOSIDAD }
    }

    private val SAD = Regex("\\b(muri[oó]|perdi[oó]|llor|te extra[nñ]o|la extra[nñ]a|lo extra[nñ]a|adi[oó]s|nunca m[aá]s|sol[oa]s? para siempre|vac[ií]o)")
    private val URGENT = Regex("\\b(de repente|ahora mismo|corre|corri[oó]|grit|r[aá]pido|de golpe)")

    /** Médico: gancho → causa → mecanismo → consecuencia → cierre (explicación encadenada). */
    fun medicalRoles(n: Int): List<String> = List(n) { i ->
        val f = i.toFloat() / (n - 1).coerceAtLeast(1)
        when {
            i == 0 -> Roles.GANCHO
            i == n - 1 && n > 2 -> Roles.CIERRE
            f < 0.35f -> Roles.CAUSA
            f < 0.7f -> Roles.MECANISMO
            else -> Roles.CONSECUENCIA
        }
    }

    /** Papel genérico cuando el proyecto no trae plan (proyectos antiguos o importados). */
    fun defaultRoles(n: Int): List<String> = List(n) { i ->
        when {
            i == 0 -> Roles.GANCHO
            i == n - 1 && n > 2 -> Roles.CIERRE
            n >= 4 && i == (n * 2) / 3 -> Roles.GIRO
            else -> Roles.DESARROLLO
        }
    }

    fun cues(lines: List<String>, roles: List<String>?, genre: String, hook: HookType? = null, expressiveness: Float = 0.5f): List<VoiceCueSpec> {
        val n = lines.size
        val rs = roles?.takeIf { it.size == n } ?: if (genre == "medico") medicalRoles(n) else defaultRoles(n)
        val momentCount = rs.count { it == Roles.MOMENTO }.coerceAtLeast(1)
        var momentIdx = 0
        return lines.mapIndexed { i, raw ->
            val text = raw.trim()
            val role = rs[i]
            val pos = if (role == Roles.MOMENTO) (momentIdx++).toFloat() / momentCount else i.toFloat() / (n - 1).coerceAtLeast(1)
            var intent = base(role, genre, pos, hook)
            val low = text.lowercase()
            if (text.contains('?') && intent !in setOf(VoiceIntent.SUSPENSO, VoiceIntent.MIEDO, VoiceIntent.IRONIA) &&
                role !in setOf(Roles.REMATE, Roles.GIRO, Roles.REVELACION)) intent = VoiceIntent.CURIOSIDAD
            if (SAD.containsMatchIn(low) && role != Roles.REMATE && genre != "humor") intent = VoiceIntent.TRISTEZA
            if (URGENT.containsMatchIn(low) && intent in setOf(VoiceIntent.CURIOSIDAD, VoiceIntent.CALMA, VoiceIntent.SERIEDAD)) intent = VoiceIntent.URGENCIA
            // Intensidad: arco de la historia (crece hacia el final en terror/misterio) + papel.
            var intensity = when (role) {
                Roles.GANCHO -> 0.6f
                Roles.GIRO, Roles.REVELACION, Roles.REMATE -> 0.8f
                Roles.TENSION, Roles.ESCALADA -> 0.55f + 0.3f * pos
                Roles.CIERRE -> 0.45f
                Roles.PLANTEAMIENTO, Roles.NORMALIDAD, Roles.MECANISMO -> 0.4f
                else -> 0.5f + 0.15f * pos
            }
            if (genre == "terror") intensity += 0.15f * pos
            if (text.endsWith("!")) intensity += 0.1f
            intensity = (intensity + (expressiveness - 0.5f) * 0.4f).coerceIn(0.1f, 1f)
            val ellipsis = text.contains("…") || text.contains("...")
            val pauseBefore = when (role) {
                Roles.REMATE -> 0.45f   // pausa cómica antes del remate
                Roles.REVELACION -> 0.5f
                Roles.GIRO -> 0.3f
                else -> 0f
            }
            var pauseAfter = when (role) {
                Roles.GANCHO -> 0.3f
                Roles.REVELACION, Roles.REMATE -> 0.55f
                Roles.CIERRE -> 0.4f
                else -> 0.15f
            }
            if (ellipsis || intent == VoiceIntent.SUSPENSO) pauseAfter += 0.2f
            val pace = when {
                ellipsis -> "lento"
                role == Roles.ESCALADA -> "rapido"
                else -> intent.pace
            }
            VoiceCueSpec(intent.id, (intensity * 100).toInt() / 100f, pace, pauseBefore, (pauseAfter * 100).toInt() / 100f, emphasis(text))
        }
    }

    private val STOP = setOf("que", "para", "pero", "como", "cuando", "donde", "este", "esta", "esto", "estos", "estas", "ese", "esa", "eso",
        "una", "uno", "unos", "unas", "los", "las", "del", "con", "sin", "por", "sus", "tus", "mis", "muy", "más", "mas", "todo", "toda", "todos",
        "todas", "también", "tambien", "entonces", "después", "despues", "ahora", "hasta", "desde", "sobre", "entre", "cada", "otra", "otro",
        "nunca", "siempre", "algo", "nada", "porque", "aunque", "mientras", "había", "habia", "tiene", "tienen", "estaba", "están", "estan",
        "puede", "pueden", "solo", "sólo", "ella", "ellos", "nadie", "alguien", "mismo", "misma", "vez", "veces", "hace", "hacia", "tras")

    /** Palabras de la línea que cargan el sentido (máx. 2), tal como aparecen en el texto. */
    fun emphasis(text: String, max: Int = 2): List<String> {
        val raw = text.split(Regex("\\s+")).map { it.trim('.', ',', ';', ':', '¿', '?', '¡', '!', '«', '»', '"', '…', '(', ')') }.filter { it.isNotEmpty() }
        // La etiqueta de tiempo inicial («Día siete.») no es la palabra clave de la línea.
        val labelLen = NarrativeDirector.HYPOTHETICAL_TIMES.firstOrNull { text.startsWith(it) }?.split(' ')?.size ?: 0
        val words = raw.drop(labelLen)
        if (words.isEmpty()) return emptyList()
        val scored = words.mapIndexed { i, w ->
            val n = Guion.norm(w)
            var s = 0f
            if (n.length < 4 || n in STOP.map(Guion::norm)) s = -10f
            else {
                s += minOf(n.length, 10) * 0.2f
                if (i > 0 && w.first().isUpperCase()) s += 1f
                if (w.any(Char::isDigit)) s += 2f
                s += i.toFloat() / words.size // el foco suele ir al final de la frase en español
            }
            w to s
        }.filter { it.second > 0 }
        val k = if (words.size > 14) max else 1
        return scored.sortedByDescending { it.second }.take(k).map { it.first }.distinctBy { Guion.norm(it) }
    }
}
