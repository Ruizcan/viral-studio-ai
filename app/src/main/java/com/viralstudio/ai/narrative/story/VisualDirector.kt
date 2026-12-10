package com.viralstudio.ai.narrative.story

import com.viralstudio.ai.narrative.VoiceCueSpec
import com.viralstudio.ai.narrative.script.Guion

/**
 * Dirección visual ligada al guion: a partir del papel de la escena, la intención de voz y la
 * palabra con énfasis decide plano, movimiento, transición, acento de efecto, expresión por
 * defecto y el instante en que ocurre el cambio visible (sincronizado con esa palabra).
 *
 * Sólo usa valores que ya existen en el motor 2D/2.5D (no cambia los motores gráficos). Código
 * puro (JVM).
 */
object VisualDirector {
    data class Shot(
        val plano: String,
        val mov: String,
        val trans: String?,
        val fx: List<String>,
        /** Expresión por defecto si el modelo no eligió una. */
        val face: String?,
        /** Cambio a mitad de escena («0.62 sorpresa») sincronizado con la palabra clave, o null. */
        val beat: String?,
        /** Fracción de la escena en la que aparece el objeto (palabra que lo nombra o énfasis). */
        val appear: Float,
        /** Rótulo (estilo, texto) o null. */
        val caption: Pair<String, String>?,
        /** Por qué (auditoría y pantalla de prueba). */
        val why: String,
    )

    /** Posición aproximada (0..1) de [word] en la narración: el audio avanza con el texto. */
    fun fraction(text: String, word: String?): Float? {
        if (word.isNullOrBlank()) return null
        val n = Guion.norm(text)
        val i = n.indexOf(Guion.norm(word)).takeIf { it >= 0 } ?: return null
        // LEAD de 0,25 s y una ligera anticipación: la imagen cambia justo cuando se oye la palabra.
        return ((i.toFloat() / n.length.coerceAtLeast(1)) * 0.92f + 0.04f).coerceIn(0.08f, 0.9f)
    }

    private fun faceFor(intent: VoiceIntent): String? = when (intent) {
        VoiceIntent.MIEDO -> "miedo"
        VoiceIntent.SORPRESA, VoiceIntent.REVELACION -> "sorpresa"
        VoiceIntent.TRISTEZA -> "triste"
        VoiceIntent.ENTUSIASMO, VoiceIntent.HUMOR -> "feliz"
        VoiceIntent.CURIOSIDAD -> "curioso"
        VoiceIntent.SUSPENSO, VoiceIntent.SERIEDAD -> "pensativo"
        VoiceIntent.URGENCIA -> "sorpresa"
        VoiceIntent.IRONIA, VoiceIntent.CALMA -> null
    }

    fun shot(i: Int, n: Int, role: String?, cue: VoiceCueSpec?, genre: String, text: String, timeLabel: String?, fiction: Boolean,
             prevMoves: List<String>, propWord: String? = null): Shot {
        val intent = VoiceIntent.of(cue?.intent) ?: VoiceIntent.CURIOSIDAD
        val pos = i.toFloat() / (n - 1).coerceAtLeast(1)
        val plano = when (role) {
            Roles.GANCHO, Roles.GIRO, Roles.REVELACION, Roles.REMATE -> "primer_plano"
            Roles.MECANISMO, Roles.CAUSA, Roles.DATO, Roles.PISTA -> "detalle"
            Roles.PLANTEAMIENTO, Roles.NORMALIDAD, Roles.CIERRE, Roles.LADO_A, Roles.LADO_B -> "general"
            Roles.TENSION -> if (pos > 0.6f) "primer_plano" else "medio"
            Roles.MOMENTO -> if (i % 2 == 0) "medio" else "general"
            else -> listOf("medio", "general", "medio", "detalle")[i % 4]
        }
        var mov = when (intent) {
            VoiceIntent.SUSPENSO, VoiceIntent.MIEDO, VoiceIntent.SORPRESA, VoiceIntent.REVELACION -> "acercar"
            VoiceIntent.URGENCIA -> if (genre == "terror") "temblor" else "paneo_der"
            VoiceIntent.CALMA, VoiceIntent.TRISTEZA -> "alejar"
            VoiceIntent.HUMOR, VoiceIntent.IRONIA -> if (role == Roles.REMATE) "fijo" else "paneo_izq"
            VoiceIntent.CURIOSIDAD -> "subir"
            VoiceIntent.ENTUSIASMO -> "paneo_izq"
            VoiceIntent.SERIEDAD -> "fijo"
        }
        // Sin movimientos repetidos tres veces seguidas: el movimiento genérico cansa.
        if (prevMoves.size >= 2 && prevMoves.takeLast(2).all { it == mov }) mov = listOf("paneo_der", "alejar", "acercar", "subir", "paneo_izq").first { it != mov }
        val trans = if (i == 0) null else when (role) {
            Roles.GIRO, Roles.REVELACION -> if (genre == "terror") "negro" else "destello"
            Roles.REMATE -> "corte"
            Roles.LADO_B, Roles.CONTRASTE -> "barrido"
            Roles.MOMENTO -> "fundido"
            else -> if (genre == "terror") "negro" else if (genre == "humor") "corte" else "fundido"
        }
        val fx = when {
            genre == "terror" && role == Roles.TENSION -> listOf("sombra")
            genre == "terror" && role in setOf(Roles.GIRO, Roles.REVELACION) -> listOf("relampago")
            role == Roles.REVELACION || role == Roles.DESCUBRIMIENTO -> listOf("chispas")
            else -> emptyList()
        }
        val emph = cue?.emphasis?.firstOrNull()
        val at = fraction(text, emph)
        val beat = if (at != null && (role in setOf(Roles.GIRO, Roles.REVELACION, Roles.REMATE, Roles.CONTRASTE) || intent in setOf(VoiceIntent.SORPRESA, VoiceIntent.MIEDO)))
            "${"%.2f".format(java.util.Locale.ROOT, at)} ${faceFor(intent) ?: "sorpresa"}" else null
        val appear = fraction(text, propWord) ?: at ?: 0.15f
        val caption = when {
            timeLabel != null -> "etiqueta" to (if (fiction && genre == "hipotetico" && i == n - 1) "$timeLabel · ficción" else timeLabel)
            genre == "hipotetico" && i == n - 1 -> "etiqueta" to "Escenario ficticio"
            else -> null
        }
        val why = "plano $plano por papel «${role ?: "-"}», movimiento $mov por intención «${intent.id}»" +
            (beat?.let { "; cambio de expresión en «$emph» ($it)" } ?: "")
        return Shot(plano, mov, trans, fx, faceFor(intent), beat, appear, caption, why)
    }
}
