package com.viralstudio.ai.render2d

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES30
import android.opengl.GLUtils
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.export.FrameRenderer
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeRenderer
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.render.Program
import com.viralstudio.ai.render.floatBuffer
import com.viralstudio.ai.render.genBuffer
import com.viralstudio.ai.render.genTexture
import com.viralstudio.ai.render.genVao

/**
 * Animación narrativa 2D como [FrameSource]. Cada frame se dibuja con Canvas en un Bitmap
 * (gráficos vectoriales y capas: mucho más barato que una escena 3D) y se sube a una textura
 * que se pinta a pantalla completa en el framebuffer de la vista previa o del codificador.
 */
class NarrativeSource(
    val timeline: NarrativeTimeline,
    override val label: String = timeline.project.id,
    /** Resolución interna del dibujo (la vista previa usa menos para ir fluida). */
    private val drawScale: Float = 1f,
) : FrameSource {
    override val config: VideoConfig get() = VideoConfig(1080, 1920, timeline.fps, timeline.totalFrames)

    override fun validate(): List<String> = NarrativeCatalog.validate(timeline.project)

    override fun open(assets: AssetManager): FrameRenderer = NarrativeFrameRenderer(NarrativeRenderer(timeline), drawScale)

    override fun reuse(previous: FrameRenderer): FrameRenderer? {
        val p = previous as? NarrativeFrameRenderer ?: return null
        if (p.scale != drawScale) return null
        p.renderer = NarrativeRenderer(timeline)
        return p
    }
}

class NarrativeFrameRenderer(var renderer: NarrativeRenderer, val scale: Float) : FrameRenderer {
    private var bitmap: Bitmap? = null
    private var gfx: CanvasGfx? = null
    private var tex = 0
    private var vao = 0
    private var vbo = 0
    private var program: Program? = null
    private var eval = 0L
    override val evalNanos: Long get() = eval

    private fun ensure(w: Int, h: Int) {
        val bw = (w * scale).toInt().coerceAtLeast(2) and 1.inv()
        val bh = (h * scale).toInt().coerceAtLeast(2) and 1.inv()
        val b = bitmap
        if (b == null || b.width != bw || b.height != bh) {
            b?.recycle()
            val nb = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bitmap = nb
            gfx = CanvasGfx(Canvas(nb), bw, bh)
            if (tex == 0) tex = genTexture()
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, nb, 0)
        }
        if (program == null) {
            program = Program(VS, FS, "narrativo-blit")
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
        ensure(width, height)
        val b = bitmap!!
        val t0 = System.nanoTime()
        renderer.render(gfx!!, frame.coerceIn(0, renderer.timeline.totalFrames - 1))
        eval += System.nanoTime() - t0
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, b)
        val p = program!!
        p.use(); p.i1("uTex", 0)
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    override fun release() {
        program?.release(); program = null
        if (tex != 0) GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        tex = 0; vbo = 0; vao = 0
        bitmap?.recycle(); bitmap = null; gfx = null
    }

    companion object {
        private const val VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() { vUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5); gl_Position = vec4(aPos, 0.0, 1.0); }"""
        // El Bitmap usa alfa premultiplicado; el frame es opaco.
        private const val FS = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
void main() { fragColor = vec4(texture(uTex, vUv).rgb, 1.0); }"""
    }
}
