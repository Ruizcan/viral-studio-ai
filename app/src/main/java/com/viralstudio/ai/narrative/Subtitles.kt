package com.viralstudio.ai.narrative

import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.TextStyle
import kotlin.math.min

/**
 * Subtítulos dinámicos sincronizados con [WordTiming].
 *
 * - **narrativo**: texto blanco, palabras clave resaltadas en amarillo, aparición palabra a
 *   palabra con un pequeño salto; hasta 2 líneas de ~5 palabras.
 * - **medico**: blanco en negrita con contorno negro, frases cortas (≤ 4 palabras), en la
 *   zona inferior central fuera de la interfaz de TikTok (y ≈ 0,72; márgenes laterales 12 %).
 */
object Subtitles {
    private val KEY_COLOR = Col.hex("#ffd23f")

    data class Chunk(val words: List<WordTiming>) {
        val start get() = words.first().start
        val end get() = words.last().end
    }

    fun chunks(words: List<WordTiming>, maxWords: Int): List<Chunk> {
        val out = mutableListOf<Chunk>()
        var cur = mutableListOf<WordTiming>()
        for (w in words) {
            cur += w
            val brk = w.text.last() in ".!?…,;:" && cur.size >= 2
            if (cur.size >= maxWords || brk) { out += Chunk(cur); cur = mutableListOf() }
        }
        if (cur.isNotEmpty()) out += Chunk(cur)
        return out
    }

    /** Dibuja el subtítulo activo en [t] (segundos de escena). Coordenadas de pantalla. */
    fun draw(g: Gfx, style: String, yFrac: Float, words: List<WordTiming>, t: Float) {
        if (style == "ninguno" || words.isEmpty()) return
        val medical = style == "medico"
        val list = chunks(words, if (medical) 4 else 6)
        val chunk = list.lastOrNull { t >= it.start - 0.05f } ?: return
        val nextStart = list.getOrNull(list.indexOf(chunk) + 1)?.start ?: Float.MAX_VALUE
        if (t > min(chunk.end + 0.6f, nextStart)) return
        val u = g.width / 1080f
        val size = (if (medical) 76f else 70f) * u
        val base = TextStyle(size, Col.WHITE, bold = true, align = 0f, outline = Col.BLACK, outlineWidth = (if (medical) 10f else 7f) * u, shadow = Col.withA(Col.BLACK, 0.6f))
        val maxW = g.width * (if (medical) 0.76f else 0.8f)
        // Maquetación en líneas
        val space = g.measure(" ", base)
        val lines = mutableListOf<MutableList<Pair<WordTiming, Float>>>()
        var line = mutableListOf<Pair<WordTiming, Float>>(); var lw = 0f
        for (w in chunk.words) {
            val txt = if (medical) w.text.uppercase() else w.text
            val ww = g.measure(txt, base)
            if (line.isNotEmpty() && lw + space + ww > maxW) { lines += line; line = mutableListOf(); lw = 0f }
            lw += (if (line.isEmpty()) 0f else space) + ww
            line += w to ww
        }
        if (line.isNotEmpty()) lines += line
        val lh = size * 1.18f
        val cy = g.height * yFrac - (lines.size - 1) * lh / 2
        lines.forEachIndexed { li, ln ->
            val total = ln.sumOf { it.second.toDouble() }.toFloat() + space * (ln.size - 1)
            var x = (g.width - total) / 2
            val y = cy + li * lh
            for ((w, ww) in ln) {
                val txt = if (medical) w.text.uppercase() else w.text
                val shown = medical || t >= w.start - 0.04f
                if (shown) {
                    val age = t - w.start
                    val pop = if (medical) 1f else (1f + 0.08f * (1f - (age / 0.16f).coerceIn(0f, 1f))).coerceAtLeast(1f)
                    val active = t in w.start..w.end
                    val col = when { w.key -> KEY_COLOR; medical -> Col.WHITE; active -> Col.WHITE; else -> Col.hex("#f4f4f4") }
                    g.save()
                    g.translate(x + ww / 2, y - size * 0.35f)
                    g.scale(pop, pop)
                    g.text(txt, -ww / 2, size * 0.35f, base.copy(color = col))
                    g.restore()
                }
                x += ww + space
            }
        }
    }
}
