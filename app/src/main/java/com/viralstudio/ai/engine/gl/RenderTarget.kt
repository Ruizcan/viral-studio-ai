package com.viralstudio.ai.engine.gl

import android.content.res.AssetManager
import android.opengl.GLES30

/**
 * Framebuffer offscreen (color RGBA8 + depth 24). Se usa cuando el codificador sólo acepta
 * video horizontal: la escena vertical se dibuja aquí y luego se copia girada 90°.
 */
class RenderTarget(val width: Int, val height: Int) {
    val framebuffer: Int
    val colorTexture: Int
    private val depthBuffer: Int

    init {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0); colorTexture = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTexture)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glGenRenderbuffers(1, ids, 0); depthBuffer = ids[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthBuffer)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, width, height)
        GLES30.glGenFramebuffers(1, ids, 0); framebuffer = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, colorTexture, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthBuffer)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            release()
            throw GlException("Framebuffer incompleto: 0x${Integer.toHexString(status)}")
        }
        checkGl("RenderTarget")
    }

    fun bind() = GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
        GLES30.glDeleteRenderbuffers(1, intArrayOf(depthBuffer), 0)
        GLES30.glDeleteTextures(1, intArrayOf(colorTexture), 0)
    }
}

/**
 * Copia una textura vertical (W×H) al framebuffer actual (H×W) girada 90° en sentido
 * antihorario. Con la marca de orientación MP4 de 90° (horaria) el reproductor la muestra
 * de nuevo vertical y sin deformar.
 */
class RotatedBlit(assets: AssetManager) {
    private val program = GlProgram.fromAssets(assets, "fullscreen.vert", "blit_rotate.frag")
    private val quad = GlMesh(com.viralstudio.ai.engine.scene.Geometry.fullscreenQuad, intArrayOf(2))

    fun draw(source: RenderTarget, outWidth: Int, outHeight: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, outWidth, outHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        program.use()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, source.colorTexture)
        program.set1i("uTex", 0)
        quad.draw(GLES30.GL_TRIANGLE_STRIP)
        checkGl("RotatedBlit")
    }

    fun release() {
        program.release()
        quad.release()
    }
}
