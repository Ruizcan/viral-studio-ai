package com.viralstudio.ai.narrative

import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.MultipleGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.geom.GeneralPath
import java.awt.geom.Point2D
import java.awt.image.BufferedImage

/** Implementación de [Gfx] con Java2D para verificar frames en la JVM (pruebas y CI). */
class AwtGfx(val image: BufferedImage) : Gfx {
    override val width = image.width
    override val height = image.height
    private val stack = ArrayDeque<Graphics2D>()
    private val layers = ArrayDeque<Triple<BufferedImage, Graphics2D, Float>>()
    private var g: Graphics2D = setup(image.createGraphics())

    private fun setup(x: Graphics2D): Graphics2D = x.apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }

    override fun save() { stack.addLast(g); g = g.create() as Graphics2D }
    override fun restore() { g.dispose(); g = stack.removeLast() }
    override fun translate(x: Float, y: Float) = g.translate(x.toDouble(), y.toDouble())
    override fun rotate(degrees: Float) = g.rotate(Math.toRadians(degrees.toDouble()))
    override fun scale(sx: Float, sy: Float) = g.scale(sx.toDouble(), sy.toDouble())

    private fun shape(p: VPath): GeneralPath {
        val gp = GeneralPath()
        p.forEach(
            { x, y -> gp.moveTo(x, y) }, { x, y -> gp.lineTo(x, y) },
            { a, b, c, d -> gp.quadTo(a, b, c, d) }, { a, b, c, d, e, f -> gp.curveTo(a, b, c, d, e, f) },
            { gp.closePath() },
        )
        return gp
    }

    private fun color(c: Int) = Color(Col.r(c), Col.g(c), Col.b(c), Col.a(c))

    private fun paint(p: Paint): java.awt.Paint = when (p) {
        is Paint.Solid -> color(p.color)
        is Paint.Linear -> {
            if (p.x0 == p.x1 && p.y0 == p.y1) color(p.colors.last())
            else LinearGradientPaint(Point2D.Float(p.x0, p.y0), Point2D.Float(p.x1, p.y1), fix(p.stops), p.colors.map(::color).toTypedArray(), MultipleGradientPaint.CycleMethod.NO_CYCLE)
        }
        is Paint.Radial -> RadialGradientPaint(Point2D.Float(p.cx, p.cy), maxOf(p.r, 0.01f), fix(p.stops), p.colors.map(::color).toTypedArray())
    }

    /** Java2D exige paradas estrictamente crecientes. */
    private fun fix(s: FloatArray): FloatArray {
        val o = s.copyOf()
        for (i in 1 until o.size) if (o[i] <= o[i - 1]) o[i] = minOf(1f, o[i - 1] + 1e-4f)
        if (o.size > 1 && o[o.size - 1] <= o[o.size - 2]) o[o.size - 2] = o[o.size - 1] - 1e-4f
        return o
    }

    override fun fill(path: VPath, paint: Paint) { g.paint = paint(paint); g.fill(shape(path)) }

    override fun stroke(path: VPath, paint: Paint, width: Float, round: Boolean) {
        g.paint = paint(paint)
        g.stroke = BasicStroke(width, if (round) BasicStroke.CAP_ROUND else BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
        g.draw(shape(path))
    }

    override fun beginLayer(alpha: Float) {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val lg = setup(img.createGraphics())
        lg.transform = g.transform
        g.clip?.let { lg.clip = it }
        layers.addLast(Triple(img, g, alpha))
        stack.addLast(g)
        g = lg
    }

    override fun endLayer() {
        val (img, parent, alpha) = layers.removeLast()
        g.dispose()
        g = stack.removeLast()
        val saved = parent.transform
        val comp = parent.composite
        parent.transform = AffineTransform()
        parent.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha.coerceIn(0f, 1f))
        parent.drawImage(img, 0, 0, null)
        parent.composite = comp
        parent.transform = saved
    }

    override fun clipRect(x: Float, y: Float, w: Float, h: Float) = g.clip(java.awt.geom.Rectangle2D.Float(x, y, w, h))
    override fun clipPath(path: VPath) = g.clip(shape(path))

    private fun font(st: TextStyle) = Font(Font.SANS_SERIF, if (st.bold) Font.BOLD else Font.PLAIN, 1).deriveFont(st.size)

    override fun measure(s: String, style: TextStyle): Float =
        if (s.isEmpty()) 0f else TextLayout(s, font(style), g.fontRenderContext).advance

    override fun text(s: String, x: Float, y: Float, style: TextStyle) {
        if (s.isEmpty()) return
        val tl = TextLayout(s, font(style), g.fontRenderContext)
        val x0 = x - tl.advance * style.align
        val outline = tl.getOutline(AffineTransform.getTranslateInstance(x0.toDouble(), y.toDouble()))
        if (Col.a(style.shadow) > 0) {
            val sh = tl.getOutline(AffineTransform.getTranslateInstance((x0 + style.size * 0.04f).toDouble(), (y + style.size * 0.07f).toDouble()))
            g.paint = color(style.shadow); g.fill(sh)
        }
        if (style.outlineWidth > 0f) {
            g.paint = color(style.outline)
            g.stroke = BasicStroke(style.outlineWidth * 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(outline)
        }
        g.paint = color(style.color)
        g.fill(outline)
    }

    fun dispose() { g.dispose() }
}
