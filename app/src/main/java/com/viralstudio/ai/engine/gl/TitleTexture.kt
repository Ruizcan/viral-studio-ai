package com.viralstudio.ai.engine.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.viralstudio.ai.engine.scene.SceneElement

/**
 * Rasteriza un [SceneElement.Title] con Canvas (tipografía del sistema, soporta acentos y
 * emojis) y lo sube como textura. El bitmap se genera a la anchura de referencia (1080 px)
 * para que su tamaño relativo en pantalla sea idéntico en la vista previa y en el MP4.
 */
class TitleTexture(title: SceneElement.Title, val referenceWidth: Int = 1080) {
    val textureId: Int
    val widthPx: Int
    val heightPx: Int

    init {
        val maxTextWidth = (referenceWidth * 0.86f).toInt()
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 96f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.06f
            setShadowLayer(18f, 0f, 4f, Color.argb(200, 0, 0, 0))
        }
        val c = title.accent
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb((c.r * 255).toInt(), (c.g * 255).toInt(), (c.b * 255).toInt())
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            letterSpacing = 0.18f
            setShadowLayer(12f, 0f, 3f, Color.argb(200, 0, 0, 0))
        }
        val titleLayout = layout(title.text.uppercase(), titlePaint, maxTextWidth)
        val subLayout = if (title.subtitle.isNotBlank()) layout(title.subtitle.uppercase(), subPaint, maxTextWidth) else null
        val pad = 32
        val gap = if (subLayout != null) 24 else 0
        widthPx = referenceWidth
        heightPx = pad * 2 + titleLayout.height + gap + (subLayout?.height ?: 0)

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.save()
        canvas.translate((widthPx - maxTextWidth) / 2f, pad.toFloat())
        titleLayout.draw(canvas)
        canvas.restore()
        if (subLayout != null) {
            canvas.save()
            canvas.translate((widthPx - maxTextWidth) / 2f, (pad + titleLayout.height + gap).toFloat())
            subLayout.draw(canvas)
            canvas.restore()
        }

        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        textureId = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
    }

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.05f)
            .build()

    fun release() = GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
}
