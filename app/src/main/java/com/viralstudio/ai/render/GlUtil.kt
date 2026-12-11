package com.viralstudio.ai.render

import android.opengl.GLES30
import com.viralstudio.ai.engine.gl.GlException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

/** Programa GLSL del motor v2 con caché de uniforms y ayudas para arrays. */
class Program(vs: String, fs: String, private val name: String) {
    val id: Int
    private val locs = HashMap<String, Int>()

    init {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { val log = GLES30.glGetShaderInfoLog(s); GLES30.glDeleteShader(s); throw GlException("Shader '$name': $log") }
            return s
        }
        val v = compile(GLES30.GL_VERTEX_SHADER, vs); val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, v); GLES30.glAttachShader(id, f); GLES30.glLinkProgram(id)
        GLES30.glDeleteShader(v); GLES30.glDeleteShader(f)
        val ok = IntArray(1); GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) { val log = GLES30.glGetProgramInfoLog(id); GLES30.glDeleteProgram(id); throw GlException("Programa '$name': $log") }
    }

    fun use() = GLES30.glUseProgram(id)
    private fun loc(n: String) = locs.getOrPut(n) { GLES30.glGetUniformLocation(id, n) }
    fun f1(n: String, v: Float) = GLES30.glUniform1f(loc(n), v)
    fun i1(n: String, v: Int) = GLES30.glUniform1i(loc(n), v)
    fun f2(n: String, x: Float, y: Float) = GLES30.glUniform2f(loc(n), x, y)
    fun f3(n: String, v: FloatArray, o: Int = 0) = GLES30.glUniform3f(loc(n), v[o], v[o + 1], v[o + 2])
    fun f4(n: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(loc(n), x, y, z, w)
    fun f3v(n: String, v: FloatArray, count: Int) = GLES30.glUniform3fv(loc(n), count, v, 0)
    fun f4v(n: String, v: FloatArray, count: Int) = GLES30.glUniform4fv(loc(n), count, v, 0)
    fun m4(n: String, m: FloatArray) = GLES30.glUniformMatrix4fv(loc(n), 1, false, m, 0)
    fun m4v(n: String, m: FloatArray, count: Int) = GLES30.glUniformMatrix4fv(loc(n), count, false, m, 0)
    fun m3(n: String, m: FloatArray) = GLES30.glUniformMatrix3fv(loc(n), 1, false, m, 0)
    fun release() = GLES30.glDeleteProgram(id)
}

/** Textura de color + framebuffer (y profundidad opcional). */
class Target(val w: Int, val h: Int, depth: Boolean) {
    val tex: Int = genTexture()
    val fb: Int
    private val rb: Int

    init {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h)
        texParams(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_CLAMP_TO_EDGE)
        fb = genFramebuffer()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
        rb = if (depth) {
            val ids = IntArray(1); GLES30.glGenRenderbuffers(1, ids, 0)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, ids[0])
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, ids[0])
            ids[0]
        } else 0
        checkComplete("Target ${w}x$h")
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(fb), 0)
        GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        if (rb != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(rb), 0)
    }
}

internal fun genTexture(): Int { val a = IntArray(1); GLES30.glGenTextures(1, a, 0); return a[0] }
internal fun genFramebuffer(): Int { val a = IntArray(1); GLES30.glGenFramebuffers(1, a, 0); return a[0] }
internal fun genBuffer(): Int { val a = IntArray(1); GLES30.glGenBuffers(1, a, 0); return a[0] }
internal fun genVao(): Int { val a = IntArray(1); GLES30.glGenVertexArrays(1, a, 0); return a[0] }

internal fun texParams(minFilter: Int, wrapS: Int, wrapT: Int) {
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, minFilter)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrapS)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrapT)
}

internal fun checkComplete(what: String) {
    val st = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    if (st != GLES30.GL_FRAMEBUFFER_COMPLETE) throw GlException("Framebuffer incompleto ($what): 0x${Integer.toHexString(st)}")
}

internal fun floatBuffer(a: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.position(0) }

internal fun intBuffer(a: IntArray): IntBuffer =
    ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(a).also { it.position(0) }
