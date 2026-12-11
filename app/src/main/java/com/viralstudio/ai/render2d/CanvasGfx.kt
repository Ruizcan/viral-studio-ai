package com.viralstudio.ai.render2d

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath

/** [Gfx] sobre android.graphics.Canvas (misma semántica que el AwtGfx de las pruebas). */
class CanvasGfx(var canvas: Canvas, override val width: Int, override val height: Int) : Gfx {
    private val path = Path()
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
    private val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    private val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG)
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

    override fun save() { canvas.save() }
    override fun restore() { canvas.restore() }
    override fun translate(x: Float, y: Float) = canvas.translate(x, y)
    override fun rotate(degrees: Float) = canvas.rotate(degrees)
    override fun scale(sx: Float, sy: Float) = canvas.scale(sx, sy)

    private fun build(p: VPath): Path {
        path.rewind()
        p.forEach(
            { x, y -> path.moveTo(x, y) }, { x, y -> path.lineTo(x, y) },
            { a, b, c, d -> path.quadTo(a, b, c, d) }, { a, b, c, d, e, f -> path.cubicTo(a, b, c, d, e, f) },
            { path.close() },
        )
        return path
    }

    private fun apply(p: Paint, target: android.graphics.Paint) {
        when (p) {
            is Paint.Solid -> { target.shader = null; target.color = p.color }
            is Paint.Linear -> { target.color = Col.WHITE; target.shader = LinearGradient(p.x0, p.y0, p.x1, p.y1, p.colors, p.stops, Shader.TileMode.CLAMP) }
            is Paint.Radial -> { target.color = Col.WHITE; target.shader = RadialGradient(p.cx, p.cy, maxOf(p.r, 0.01f), p.colors, p.stops, Shader.TileMode.CLAMP) }
        }
    }

    override fun fill(path: VPath, paint: Paint) { apply(paint, fill); canvas.drawPath(build(path), fill) }

    override fun stroke(path: VPath, paint: Paint, width: Float, round: Boolean) {
        apply(paint, stroke)
        stroke.strokeWidth = width
        stroke.strokeCap = if (round) android.graphics.Paint.Cap.ROUND else android.graphics.Paint.Cap.BUTT
        canvas.drawPath(build(path), stroke)
    }

    override fun beginLayer(alpha: Float) { canvas.saveLayerAlpha(null, (alpha.coerceIn(0f, 1f) * 255).toInt()) }
    override fun endLayer() = canvas.restore()
    override fun clipRect(x: Float, y: Float, w: Float, h: Float) { canvas.clipRect(x, y, x + w, y + h) }
    override fun clipPath(path: VPath) { canvas.clipPath(Path(build(path))) }

    private fun setup(st: TextStyle) {
        textPaint.typeface = if (st.bold) bold else Typeface.DEFAULT
        textPaint.textSize = st.size
        textPaint.shader = null
    }

    override fun measure(s: String, style: TextStyle): Float { setup(style); return textPaint.measureText(s) }

    override fun text(s: String, x: Float, y: Float, style: TextStyle) {
        if (s.isEmpty()) return
        setup(style)
        val x0 = x - textPaint.measureText(s) * style.align
        if (Col.a(style.shadow) > 0) {
            textPaint.style = android.graphics.Paint.Style.FILL; textPaint.color = style.shadow
            canvas.drawText(s, x0 + style.size * 0.04f, y + style.size * 0.07f, textPaint)
        }
        if (style.outlineWidth > 0f) {
            textPaint.style = android.graphics.Paint.Style.STROKE; textPaint.strokeJoin = android.graphics.Paint.Join.ROUND
            textPaint.strokeWidth = style.outlineWidth * 2f; textPaint.color = style.outline
            canvas.drawText(s, x0, y, textPaint)
        }
        textPaint.style = android.graphics.Paint.Style.FILL; textPaint.color = style.color
        canvas.drawText(s, x0, y, textPaint)
    }
}
