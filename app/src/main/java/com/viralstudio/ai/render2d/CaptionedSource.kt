package com.viralstudio.ai.render2d

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLUtils
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.export.FrameRenderer
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.narrative.CaptionTrack
import com.viralstudio.ai.render.Program
import com.viralstudio.ai.render.floatBuffer
import com.viralstudio.ai.render.genBuffer
import com.viralstudio.ai.render.genTexture
import com.viralstudio.ai.render.genVao

/**
 * Añade subtítulos sincronizados a otra fuente (el proyecto 3D médico). Sólo se dibuja una
 * franja horizontal alrededor de la línea del subtítulo y sólo cuando hay texto visible, de
 * modo que el coste por frame es pequeño frente al render 3D.
 */
class CaptionedSource(private val base: FrameSource, private val track: CaptionTrack) : FrameSource {
    override val config: VideoConfig get() = base.config
    override val label: String get() = base.label
    override fun validate(): List<String> = base.validate()
    override fun open(assets: AssetManager): FrameRenderer = CaptionedRenderer(base.open(assets), track, config.fps)
}

private class CaptionedRenderer(private val inner: FrameRenderer, private val track: CaptionTrack, private val fps: Int) : FrameRenderer {
    private var bitmap: Bitmap? = null
    private var gfx: CanvasGfx? = null
    private var canvas: Canvas? = null
    private var tex = 0
    private var vao = 0
    private var vbo = 0
    private var program: Program? = null
    private var bandTop = 0f
    private var bandH = 0f
    override val evalNanos: Long get() = inner.evalNanos

    private fun ensure(w: Int, h: Int) {
        val bh = (h * BAND).toInt() and 1.inv()
        val b = bitmap
        if (b == null || b.width != w || b.height != bh) {
            b?.recycle()
            val nb = Bitmap.createBitmap(w, bh, Bitmap.Config.ARGB_8888)
            bitmap = nb
            val c = Canvas(nb)
            canvas = c
            gfx = CanvasGfx(c, w, h)
            if (tex == 0) tex = genTexture()
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, nb, 0)
            bandH = bh.toFloat()
            bandTop = (h * track.yFrac - bh / 2f).coerceIn(0f, h - bandH)
        }
        if (program == null) {
            program = Program(VS, FS, "subtitulos")
            vao = genVao(); vbo = genBuffer()
            GLES30.glBindVertexArray(vao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, floatBuffer(quad), GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
            GLES30.glBindVertexArray(0)
        }
    }

    override fun render(frame: Int, width: Int, height: Int) {
        inner.render(frame, width, height)
        val t = frame.toFloat() / fps
        if (!track.visibleAt(t)) return
        ensure(width, height)
        val b = bitmap!!
        b.eraseColor(Color.TRANSPARENT)
        val c = canvas!!
        c.save()
        c.translate(0f, -bandTop)
        track.draw(gfx!!, t)
        c.restore()
        // Franja en coordenadas de pantalla (GL: y hacia arriba).
        val y0 = height - bandTop - bandH
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, currentFbo())
        GLES30.glViewport(0, y0.toInt(), width, bandH.toInt())
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA) // Bitmap premultiplicado
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, b)
        val p = program!!
        p.use(); p.i1("uTex", 0)
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glViewport(0, 0, width, height)
    }

    private val fboQuery = IntArray(1)
    private fun currentFbo(): Int { GLES30.glGetIntegerv(GLES30.GL_DRAW_FRAMEBUFFER_BINDING, fboQuery, 0); return fboQuery[0] }

    override fun release() {
        inner.release()
        program?.release(); program = null
        if (tex != 0) GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        tex = 0; vbo = 0; vao = 0
        bitmap?.recycle(); bitmap = null; gfx = null; canvas = null
    }

    companion object {
        /** Alto de la franja de subtítulos (fracción de la pantalla): hasta 3 líneas. */
        private const val BAND = 0.2f
        private const val VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() { vUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5); gl_Position = vec4(aPos, 0.0, 1.0); }"""
        private const val FS = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
void main() { fragColor = texture(uTex, vUv); }"""
    }
}
