package com.viralstudio.ai.engine.mesh

import kotlin.math.sqrt

/**
 * Malla estándar del motor v2 (Kotlin puro). Formato intercalado por vértice:
 * posición (3) · normal (3) · uv (2) [· joints (4) · weights (4) si es "skinned"].
 * Índices de 32 bits (GL_UNSIGNED_INT, admitido por OpenGL ES 3.0).
 */
class Mesh(
    val vertices: FloatArray,
    val indices: IntArray,
    val skinned: Boolean = false,
    /** Color por primitiva (glTF): se combina con el material del nodo. */
    val baseColor: FloatArray? = null,
    val baseColorTexture: Int = -1,
    val metallic: Float = -1f,
    val roughness: Float = -1f,
) {
    val stride: Int get() = if (skinned) SKINNED_STRIDE else STRIDE
    val vertexCount: Int get() = vertices.size / stride

    /** Esfera envolvente centrada en el origen local: radio máximo. */
    val boundsRadius: Float by lazy {
        var r = 0f
        var i = 0
        while (i < vertices.size) {
            val x = vertices[i]; val y = vertices[i + 1]; val z = vertices[i + 2]
            r = maxOf(r, x * x + y * y + z * z)
            i += stride
        }
        sqrt(r)
    }

    companion object {
        const val STRIDE = 8
        const val SKINNED_STRIDE = 16
    }
}

/** Constructor incremental de mallas. */
class MeshBuilder(private val skinned: Boolean = false) {
    private val v = FloatList()
    private val idx = IntList()
    val vertexCount: Int get() = v.size / (if (skinned) Mesh.SKINNED_STRIDE else Mesh.STRIDE)

    fun vertex(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, u: Float, w: Float): Int {
        val i = vertexCount
        v.add(px); v.add(py); v.add(pz); v.add(nx); v.add(ny); v.add(nz); v.add(u); v.add(w)
        if (skinned) repeat(8) { v.add(0f) }
        return i
    }

    fun skin(vertex: Int, joints: IntArray, weights: FloatArray) {
        require(skinned)
        val base = vertex * Mesh.SKINNED_STRIDE + 8
        for (k in 0 until 4) {
            v.set(base + k, (joints.getOrElse(k) { 0 }).toFloat())
            v.set(base + 4 + k, weights.getOrElse(k) { 0f })
        }
    }

    fun tri(a: Int, b: Int, c: Int) { idx.add(a); idx.add(b); idx.add(c) }
    fun quad(a: Int, b: Int, c: Int, d: Int) { tri(a, b, c); tri(a, c, d) }

    fun build(): Mesh = Mesh(v.toArray(), idx.toArray(), skinned)
}

class FloatList(cap: Int = 1024) {
    private var a = FloatArray(cap)
    var size = 0
        private set
    fun add(x: Float) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = x }
    fun set(i: Int, x: Float) { a[i] = x }
    fun toArray(): FloatArray = a.copyOf(size)
}

class IntList(cap: Int = 1024) {
    private var a = IntArray(cap)
    var size = 0
        private set
    fun add(x: Int) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = x }
    fun toArray(): IntArray = a.copyOf(size)
}

/** Ruido de valor 3D determinista (semilla) para geometría procedural. */
class ValueNoise(seed: Long) {
    private val perm = IntArray(512)

    init {
        val p = IntArray(256) { it }
        val rnd = com.viralstudio.ai.core.timeline.SeededRandom(seed)
        for (i in 255 downTo 1) {
            val j = (rnd.nextFloat() * (i + 1)).toInt().coerceAtMost(i)
            val t = p[i]; p[i] = p[j]; p[j] = t
        }
        for (i in 0 until 512) perm[i] = p[i and 255]
    }

    private fun h(x: Int, y: Int, z: Int): Float = perm[perm[perm[x and 255] + (y and 255)] + (z and 255)] / 255f

    fun noise(x: Float, y: Float, z: Float): Float {
        val xi = kotlin.math.floor(x).toInt(); val yi = kotlin.math.floor(y).toInt(); val zi = kotlin.math.floor(z).toInt()
        val xf = x - xi; val yf = y - yi; val zf = z - zi
        val u = xf * xf * (3 - 2 * xf); val v = yf * yf * (3 - 2 * yf); val w = zf * zf * (3 - 2 * zf)
        fun l(a: Float, b: Float, t: Float) = a + (b - a) * t
        return l(
            l(l(h(xi, yi, zi), h(xi + 1, yi, zi), u), l(h(xi, yi + 1, zi), h(xi + 1, yi + 1, zi), u), v),
            l(l(h(xi, yi, zi + 1), h(xi + 1, yi, zi + 1), u), l(h(xi, yi + 1, zi + 1), h(xi + 1, yi + 1, zi + 1), u), v),
            w,
        )
    }

    /** fbm en [0,1] aproximadamente. */
    fun fbm(x: Float, y: Float, z: Float, octaves: Int = 5): Float {
        var s = 0f; var a = 0.5f; var f = 1f; var norm = 0f
        for (i in 0 until octaves) {
            s += a * noise(x * f + i * 17.3f, y * f + i * 5.1f, z * f + i * 9.7f)
            norm += a; a *= 0.5f; f *= 2.02f
        }
        return s / norm
    }
}
