package com.viralstudio.ai.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.viralstudio.ai.engine.project.TextLook
import kotlin.math.ceil

/**
 * Rasteriza un [TextLook] a la anchura de referencia (1080 px) con la tipografía del sistema
 * (acentos y emojis incluidos). Mismos parámetros que el arnés WebGL2: interlineado, cajas,
 * halo de sombra en dos pasadas y subtítulo con color de acento.
 */
object TextRasterizer {
    const val REF = 1080

    private fun argb(c: FloatArray, a: Float = 1f): Int = Color.argb(
        ((c.getOrElse(3) { 1f }) * a * 255).toInt().coerceIn(0, 255),
        (c[0] * 255).toInt().coerceIn(0, 255), (c[1] * 255).toInt().coerceIn(0, 255), (c[2] * 255).toInt().coerceIn(0, 255),
    )

    private fun layout(text: String, paint: TextPaint, width: Int, align: Layout.Alignment, spacing: Float) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(align)
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()

    fun rasterize(look: TextLook): Bitmap {
        val maxW = (REF * look.maxWidth).toInt().coerceIn(64, REF)
        val align = when (look.align) { 1 -> Layout.Alignment.ALIGN_NORMAL; 2 -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_CENTER }
        val main = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = look.sizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, if (look.bold) Typeface.BOLD else Typeface.NORMAL)
            letterSpacing = look.letterSpacing
            color = argb(look.color)
        }
        val sub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = look.subtitleSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            color = argb(look.accent)
        }
        val mainL = layout(look.text, main, maxW, align, 1.0f)
        val subL = look.subtitle?.takeIf { it.isNotBlank() }?.let { layout(it, sub, maxW, align, 1.0f) }
        val gap = if (subL != null) look.sizePx * 0.25f else 0f
        val padX = if (look.box != null) look.sizePx * 0.5f else 24f
        val padY = if (look.box != null) look.sizePx * 0.32f else 20f
        val textH = mainL.height + gap + (subL?.height ?: 0)
        val h = ceil(textH + padY * 2 + 16).toInt()
        val bmp = Bitmap.createBitmap(REF, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val left = (REF - maxW) / 2f

        look.box?.let { box ->
            var bw = 0f
            for (i in 0 until mainL.lineCount) bw = maxOf(bw, mainL.getLineWidth(i))
            subL?.let { for (i in 0 until it.lineCount) bw = maxOf(bw, it.getLineWidth(i)) }
            val bx = when (look.align) { 1 -> left - padX; 2 -> left + maxW - bw - padX; else -> REF / 2f - bw / 2f - padX }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(box) }
            val r = look.sizePx * 0.35f
            canvas.drawRoundRect(RectF(bx, 8f, bx + bw + padX * 2, 8f + textH + padY * 2), r, r, p)
        }

        fun drawAll() {
            canvas.save(); canvas.translate(left, 8f + padY); mainL.draw(canvas); canvas.restore()
            if (subL != null) { canvas.save(); canvas.translate(left, 8f + padY + mainL.height + gap); subL.draw(canvas); canvas.restore() }
        }
        if (look.shadow) {
            // Halo difuso + sombra cercana: legible sobre nubes, cielos claros o fondos blancos.
            for ((blur, alpha) in listOf(0.45f to 217, 0.15f to 217)) {
                val sc = Color.argb(alpha, 0, 0, 0)
                main.setShadowLayer(look.sizePx * blur, 0f, look.sizePx * 0.04f, sc)
                sub.setShadowLayer(look.sizePx * blur, 0f, look.sizePx * 0.04f, sc)
                drawAll()
            }
            main.clearShadowLayer(); sub.clearShadowLayer()
        }
        drawAll()
        return bmp
    }
}
