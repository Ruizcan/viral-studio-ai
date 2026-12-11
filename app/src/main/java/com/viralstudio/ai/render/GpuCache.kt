package com.viralstudio.ai.render

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import com.viralstudio.ai.engine.gl.GlException
import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.project.MeshFactory
import com.viralstudio.ai.engine.project.ParticleFactory
import com.viralstudio.ai.engine.project.TextLook
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Malla en GPU: un VBO/IBO compartido y dos VAO (normal e instanciado, este último bajo demanda). */
class GpuMesh(mesh: Mesh) {
    val count = mesh.indices.size
    val skinned = mesh.skinned
    private val stride = mesh.stride
    private val vbo = genBuffer()
    private val ibo = genBuffer()
    val vao: Int
    private var instVao = 0
    private var instVbo = 0
    private var instCapacity = 0

    init {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, floatBuffer(mesh.vertices), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4, intBuffer(mesh.indices), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        vao = makeVao(false)
    }

    private fun makeVao(instanced: Boolean): Int {
        val v = genVao()
        GLES30.glBindVertexArray(v)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        fun attr(loc: Int, n: Int, off: Int) {
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, n, GLES30.GL_FLOAT, false, stride * 4, off * 4)
        }
        attr(0, 3, 0); attr(1, 3, 3); attr(2, 2, 6)
        if (skinned) { attr(3, 4, 8); attr(4, 4, 12) }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        if (instanced) {
            instVbo = genBuffer()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
            for (c in 0 until 4) {
                GLES30.glEnableVertexAttribArray(5 + c)
                GLES30.glVertexAttribPointer(5 + c, 4, GLES30.GL_FLOAT, false, 64, c * 16)
                GLES30.glVertexAttribDivisor(5 + c, 1)
            }
        }
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return v
    }

    /** Dibuja; con [instances] (16 floats por instancia) reutiliza un único buffer dinámico. */
    fun draw(instances: FloatArray?, scratch: () -> FloatBuffer) {
        if (instances == null) {
            GLES30.glBindVertexArray(vao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0)
        } else {
            if (instVao == 0) instVao = makeVao(true)
            GLES30.glBindVertexArray(instVao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
            val fb = scratch(); fb.clear(); fb.put(instances); fb.flip()
            if (instances.size > instCapacity) {
                instCapacity = instances.size
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, instCapacity * 4, fb, GLES30.GL_DYNAMIC_DRAW)
            } else {
                GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, instances.size * 4, fb)
            }
            GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0, instances.size / 16)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        }
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(2, intArrayOf(vao, instVao), 0)
        GLES30.glDeleteBuffers(3, intArrayOf(vbo, ibo, instVbo), 0)
    }
}

class GpuParticles(data: FloatArray) {
    val count = data.size / ParticleFactory.FLOATS
    private val vbo = genBuffer()
    val vao = genVao()

    init {
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, floatBuffer(data), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
    }
}

class TextTexture(val tex: Int, val w: Int, val h: Int)

/**
 * Caché de recursos de GPU del motor v2. Las mallas y partículas se identifican por clave
 * determinista (misma geometría ⇒ mismo VBO); las texturas de texto usan LRU porque los
 * contadores animados generan textos nuevos cada frame.
 */
class GpuCache(private val assets: ProjectAssets) {
    private val meshes = HashMap<String, GpuMesh>()
    private val particles = HashMap<String, GpuParticles>()
    private val images = HashMap<String, Int>()
    private val texts = object : LinkedHashMap<String, TextTexture>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TextTexture>): Boolean {
            if (size <= MAX_TEXTS) return false
            GLES30.glDeleteTextures(1, intArrayOf(eldest.value.tex), 0)
            return true
        }
    }
    private var scratch: FloatBuffer = ByteBuffer.allocateDirect(16 * 4 * 256).order(ByteOrder.nativeOrder()).asFloatBuffer()

    val meshCount get() = meshes.size

    fun scratch(size: Int): FloatBuffer {
        if (scratch.capacity() < size) scratch = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        return scratch
    }

    fun mesh(key: String): GpuMesh = meshes.getOrPut(key) {
        val m = if (MeshFactory.isGeometryKey(key)) MeshFactory.build(key) else {
            val (path, mi, pi) = MeshFactory.parseModelKey(key)
            assets.models.model(path)?.meshes?.getOrNull(mi)?.getOrNull(pi) ?: throw GlException("Modelo no disponible: $path")
        }
        GpuMesh(m)
    }

    fun particles(key: String): GpuParticles = particles.getOrPut(key) { GpuParticles(ParticleFactory.build(key)) }

    /** Textura de imagen (0 si no se puede leer: el material se dibuja sin ella). */
    fun image(ref: String): Int = images.getOrPut(ref) {
        val bmp = assets.decodeImage(ref) ?: return@getOrPut 0
        uploadBitmap(bmp, mipmaps = true, repeat = true).also { bmp.recycle() }
    }

    /** Relación de aspecto de una imagen ya cargada (para el fondo "cover"). */
    private val aspects = HashMap<String, Float>()
    fun imageAspect(ref: String): Float = aspects.getOrPut(ref) {
        val b = assets.decodeImage(ref, 64) ?: return@getOrPut 1f
        (b.width.toFloat() / b.height).also { b.recycle() }
    }

    fun text(look: TextLook): TextTexture = texts.getOrPut(look.key) {
        val bmp = TextRasterizer.rasterize(look)
        TextTexture(uploadBitmap(bmp, mipmaps = false, repeat = false), bmp.width, bmp.height).also { bmp.recycle() }
    }

    private fun uploadBitmap(bmp: Bitmap, mipmaps: Boolean, repeat: Boolean): Int {
        val t = genTexture()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        texParams(if (mipmaps) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR, wrap, wrap)
        if (mipmaps) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        return t
    }

    fun release() {
        meshes.values.forEach { it.release() }; meshes.clear()
        particles.values.forEach { it.release() }; particles.clear()
        images.values.filter { it != 0 }.forEach { GLES30.glDeleteTextures(1, intArrayOf(it), 0) }; images.clear()
        texts.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it.tex), 0) }; texts.clear()
    }

    companion object { const val MAX_TEXTS = 48 }
}
