package com.viralstudio.ai.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import com.viralstudio.ai.engine.project.MotionGraphics
import com.viralstudio.ai.engine.project.OverlayOp
import com.viralstudio.ai.engine.project.TextRun
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dibuja las primitivas de motion graphics ([OverlayOp], px de un lienzo 1080×1920) en un
 * Bitmap del tamaño de salida. El arnés WebGL2 (tools/render-preview/harness-v2.js) aplica
 * exactamente las mismas reglas con Canvas2D: maquetación por palabras, interlineado 1,18,
 * contorno, sombra, resaltado y puntas de flecha.
 */
class OverlayRasterizer {
    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var lastKey = 0
    private var lastSize = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val regular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

    /** Devuelve el bitmap y si cambió desde la última llamada (para no volver a subirlo). */
    fun draw(ops: List<OverlayOp>, w: Int, h: Int): Pair<Bitmap, Boolean> {
        val key = ops.hashCode()
        var bmp = bitmap
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap = bmp; canvas = Canvas(bmp); lastSize = 0
        }
        if (key == lastKey && lastSize == w * h) return bmp to false
        lastKey = key; lastSize = w * h
        val c = canvas!!
        c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        c.save()
        c.scale(w / MotionGraphics.W, h / MotionGraphics.H)
        for (op in ops) when (op.op) {
            0 -> rect(c, op)
            1 -> polyline(c, op)
            2 -> arc(c, op)
            3 -> text(c, op)
            4 -> { c.save(); c.clipRect(op.x, op.y, op.x + op.w, op.y + op.h) }
            5 -> c.restore()
            6 -> circle(c, op)
        }
        c.restore()
        return bmp to true
    }

    private fun color(argb: Int, alpha: Float): Int = Color.argb(((argb ushr 24) * alpha.coerceIn(0f, 1f)).toInt(), (argb shr 16) and 255, (argb shr 8) and 255, argb and 255)

    private fun rect(c: Canvas, op: OverlayOp) {
        val r = RectF(op.x, op.y, op.x + op.w, op.y + op.h)
        if (op.fill != 0) { fill.color = color(op.fill, op.alpha); c.drawRoundRect(r, op.r, op.r, fill) }
        if (op.stroke != 0 && op.sw > 0f) { stroke.color = color(op.stroke, op.alpha); stroke.strokeWidth = op.sw; stroke.pathEffect = null; c.drawRoundRect(r, op.r, op.r, stroke) }
    }

    private fun circle(c: Canvas, op: OverlayOp) {
        if (op.fill != 0) { fill.color = color(op.fill, op.alpha); c.drawCircle(op.x, op.y, op.r, fill) }
        if (op.stroke != 0 && op.sw > 0f) { stroke.color = color(op.stroke, op.alpha); stroke.strokeWidth = op.sw; stroke.pathEffect = null; c.drawCircle(op.x, op.y, op.r, stroke) }
    }

    private fun arc(c: Canvas, op: OverlayOp) {
        if (op.a1 == 0f) return
        stroke.color = color(op.stroke, op.alpha); stroke.strokeWidth = op.sw; stroke.pathEffect = null
        c.drawArc(RectF(op.x - op.r, op.y - op.r, op.x + op.r, op.y + op.r), op.a0, op.a1, false, stroke)
    }

    private fun polyline(c: Canvas, op: OverlayOp) {
        val p = op.pts ?: return
        if (p.size < 4) return
        val path = Path().apply { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]) }
        stroke.color = color(op.stroke, op.alpha); stroke.strokeWidth = op.sw
        stroke.pathEffect = if (op.dash > 0f) DashPathEffect(floatArrayOf(op.dash, op.dash * 0.8f), 0f) else null
        c.drawPath(path, stroke)
        stroke.pathEffect = null
        if (op.arrow > 0f) {
            val n = p.size
            val ang = atan2(p[n - 1] - p[n - 3], p[n - 2] - p[n - 4])
            val a = op.arrow
            val tri = Path().apply {
                moveTo(p[n - 2] + cos(ang) * a * 0.5f, p[n - 1] + sin(ang) * a * 0.5f)
                lineTo(p[n - 2] + cos(ang + 2.5f) * a, p[n - 1] + sin(ang + 2.5f) * a)
                lineTo(p[n - 2] + cos(ang - 2.5f) * a, p[n - 1] + sin(ang - 2.5f) * a)
                close()
            }
            fill.color = color(op.stroke, op.alpha); c.drawPath(tri, fill)
        }
    }

    private fun measure(r: TextRun, size: Float, op: OverlayOp): Float {
        textPaint.typeface = if (op.bold) bold else regular
        textPaint.textSize = size * r.s
        textPaint.letterSpacing = op.spacing
        return textPaint.measureText(r.t)
    }

    /** Maquetación por palabras: mismas reglas que el arnés (ver harness-v2.js). */
    private fun text(c: Canvas, op: OverlayOp) {
        val runs = op.runs ?: return
        if (runs.isEmpty()) return
        val size = op.size
        textPaint.typeface = if (op.bold) bold else regular
        textPaint.textSize = size; textPaint.letterSpacing = op.spacing
        val space = textPaint.measureText(" ")
        val lines = ArrayList<MutableList<Pair<TextRun, Float>>>()
        var cur = ArrayList<Pair<TextRun, Float>>(); var curW = 0f
        for (r in runs) {
            val w = measure(r, size, op)
            if (cur.isNotEmpty() && curW + space + w > op.maxW) { lines += cur; cur = ArrayList(); curW = 0f }
            curW += (if (cur.isEmpty()) 0f else space) + w
            cur += r to w
        }
        if (cur.isNotEmpty()) lines += cur
        val lh = size * 1.18f
        var top = op.y - lines.size * lh / 2f
        for (line in lines) {
            val lw = line.sumOf { it.second.toDouble() }.toFloat() + space * (line.size - 1)
            var x = when (op.align) { 1 -> op.x; 2 -> op.x - lw; else -> op.x - lw / 2f }
            val base = top + lh * 0.8f
            for ((r, w) in line) {
                val alpha = op.alpha * r.a
                if (alpha > 0.003f) {
                    textPaint.typeface = if (op.bold) bold else regular
                    textPaint.textSize = size * r.s; textPaint.letterSpacing = op.spacing
                    val y = base + r.dy
                    if (r.bg != 0) {
                        fill.color = color(r.bg, alpha)
                        val pad = size * 0.12f
                        c.drawRoundRect(RectF(x - pad, y - size * r.s * 0.86f, x + w + pad, y + size * r.s * 0.24f), size * 0.18f, size * 0.18f, fill)
                    }
                    // Con caja de resalte, la caja da el contraste: sin sombra ni contorno (evita el borrón).
                    if (op.shadow && r.bg == 0) {
                        textPaint.style = Paint.Style.FILL
                        textPaint.color = color(0xB3000000.toInt(), alpha)
                        textPaint.setShadowLayer(size * 0.25f, 0f, size * 0.05f, color(0xB3000000.toInt(), alpha))
                        c.drawText(r.t, x, y, textPaint)
                        textPaint.clearShadowLayer()
                    }
                    if (op.outline != 0 && op.ow > 0f && r.bg == 0) {
                        textPaint.style = Paint.Style.STROKE; textPaint.strokeWidth = op.ow * 2f; textPaint.strokeJoin = Paint.Join.ROUND
                        textPaint.color = color(op.outline, alpha)
                        c.drawText(r.t, x, y, textPaint)
                    }
                    textPaint.style = Paint.Style.FILL
                    textPaint.color = color(r.c, alpha)
                    c.drawText(r.t, x, y, textPaint)
                }
                x += w + space
            }
            top += lh
        }
    }

    fun release() { bitmap?.recycle(); bitmap = null; canvas = null }
}
