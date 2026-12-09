package com.viralstudio.ai.narrative

import com.viralstudio.ai.narrative.draw.Gfx

/**
 * Subtítulos de un video completo: escenas consecutivas que empiezan en [starts] (s) con las
 * palabras de cada una en tiempo de escena. Sirve para superponer subtítulos sincronizados
 * con la voz real sobre cualquier motor (2D narrativo o 3D médico).
 */
class CaptionTrack(
    val starts: List<Float>,
    val words: List<List<WordTiming>>,
    val style: String,
    val yFrac: Float,
) {
    init { require(starts.size == words.size) { "Una lista de palabras por escena" } }

    /** Escena cuyo subtítulo corresponde a [t] (s de video): la última que ya empezó. */
    fun sceneAt(t: Float): Int {
        var i = starts.size - 1
        while (i > 0 && t < starts[i]) i--
        return i
    }

    /** ¿Hay algún texto visible en [t]? (permite no redibujar ni subir la capa). */
    fun visibleAt(t: Float): Boolean {
        if (style == "ninguno" || starts.isEmpty()) return false
        val i = sceneAt(t)
        val ws = words[i]
        if (ws.isEmpty()) return false
        val lt = t - starts[i]
        return lt >= ws.first().start - 0.05f && lt <= ws.last().end + 0.6f
    }

    fun draw(g: Gfx, t: Float) {
        if (!visibleAt(t)) return
        val i = sceneAt(t)
        Subtitles.draw(g, style, yFrac, words[i], t - starts[i])
    }
}
