package com.viralstudio.ai.engine.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

class GlException(message: String) : RuntimeException(message)

/** Programa GLSL ES 3.00 con caché de ubicaciones de uniforms. */
class GlProgram(vertexSrc: String, fragmentSrc: String, private val name: String) {
    val id: Int
    private val uniforms = HashMap<String, Int>()

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vs)
        GLES30.glAttachShader(id, fs)
        GLES30.glLinkProgram(id)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(id)
            GLES30.glDeleteProgram(id)
            throw GlException("Error al enlazar el programa '$name': $log")
        }
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val status = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(s)
            GLES30.glDeleteShader(s)
            throw GlException("Error al compilar shader de '$name': $log")
        }
        return s
    }

    fun use() = GLES30.glUseProgram(id)

    fun loc(uniform: String): Int = uniforms.getOrPut(uniform) { GLES30.glGetUniformLocation(id, uniform) }

    fun set1f(u: String, v: Float) = GLES30.glUniform1f(loc(u), v)
    fun set1i(u: String, v: Int) = GLES30.glUniform1i(loc(u), v)
    fun set2f(u: String, x: Float, y: Float) = GLES30.glUniform2f(loc(u), x, y)
    fun set3f(u: String, v: FloatArray) = GLES30.glUniform3f(loc(u), v[0], v[1], v[2])
    fun setMat4(u: String, m: FloatArray) = GLES30.glUniformMatrix4fv(loc(u), 1, false, m, 0)
    fun setMat3(u: String, m: FloatArray) = GLES30.glUniformMatrix3fv(loc(u), 1, false, m, 0)

    fun release() = GLES30.glDeleteProgram(id)

    companion object {
        fun fromAssets(assets: AssetManager, vert: String, frag: String): GlProgram {
            fun read(n: String) = assets.open("shaders/$n").bufferedReader().use { it.readText() }
            return GlProgram(read(vert), read(frag), "$vert+$frag")
        }
    }
}

/** VAO + VBO (+ IBO opcional) con atributos float intercalados. */
class GlMesh(
    vertices: FloatArray,
    /** Tamaño de cada atributo, en floats, por orden de location. */
    attributeSizes: IntArray,
    indices: ShortArray? = null,
) {
    val vao: Int
    private val vbo: Int
    private val ibo: Int
    val vertexCount: Int
    val indexCount: Int = indices?.size ?: 0

    init {
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0); vao = ids[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glGenBuffers(1, ids, 0); vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val fb = floatBuffer(vertices)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, fb, GLES30.GL_STATIC_DRAW)
        val stride = attributeSizes.sum()
        vertexCount = vertices.size / stride
        var offset = 0
        attributeSizes.forEachIndexed { loc, size ->
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, size, GLES30.GL_FLOAT, false, stride * 4, offset * 4)
            offset += size
        }
        if (indices != null) {
            GLES30.glGenBuffers(1, ids, 0); ibo = ids[0]
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, shortBuffer(indices), GLES30.GL_STATIC_DRAW)
        } else {
            ibo = 0
        }
        GLES30.glBindVertexArray(0)
    }

    fun draw(mode: Int) {
        GLES30.glBindVertexArray(vao)
        if (indexCount > 0) {
            GLES30.glDrawElements(mode, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        } else {
            GLES30.glDrawArrays(mode, 0, vertexCount)
        }
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        if (ibo != 0) GLES30.glDeleteBuffers(1, intArrayOf(ibo), 0)
    }

    companion object {
        fun floatBuffer(a: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(a).also { it.position(0) }

        fun shortBuffer(a: ShortArray): ShortBuffer =
            ByteBuffer.allocateDirect(a.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(a).also { it.position(0) }
    }
}

fun checkGl(op: String) {
    val err = GLES30.glGetError()
    if (err != GLES30.GL_NO_ERROR) throw GlException("Error OpenGL 0x${Integer.toHexString(err)} en $op")
}
