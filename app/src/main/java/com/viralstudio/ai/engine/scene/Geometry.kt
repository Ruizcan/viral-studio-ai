package com.viralstudio.ai.engine.scene

import com.viralstudio.ai.core.timeline.SeededRandom
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Malla indexada en memoria (Kotlin puro), lista para subirse a un VBO. */
class MeshData(
    /** Atributos intercalados. */
    val vertices: FloatArray,
    val floatsPerVertex: Int,
    val indices: ShortArray?,
) {
    val vertexCount: Int get() = vertices.size / floatsPerVertex
}

/** Generadores procedurales de geometría. Todos deterministas por semilla. */
object Geometry {

    /** Esfera UV de radio 1: posición (3) + uv (2). La normal es la propia posición. */
    fun uvSphere(segments: Int = 128, rings: Int = 64): MeshData {
        require(segments >= 3 && rings >= 2)
        val verts = FloatArray((segments + 1) * (rings + 1) * 5)
        var o = 0
        for (r in 0..rings) {
            val v = r.toFloat() / rings
            val theta = v * PI
            for (s in 0..segments) {
                val u = s.toFloat() / segments
                val phi = u * 2.0 * PI
                verts[o++] = (sin(theta) * sin(phi)).toFloat()
                verts[o++] = cos(theta).toFloat()
                verts[o++] = (sin(theta) * cos(phi)).toFloat()
                verts[o++] = u
                verts[o++] = v
            }
        }
        val idx = ShortArray(segments * rings * 6)
        var k = 0
        val stride = segments + 1
        for (r in 0 until rings) for (s in 0 until segments) {
            val a = r * stride + s
            val b = a + stride
            idx[k++] = a.toShort(); idx[k++] = b.toShort(); idx[k++] = (a + 1).toShort()
            idx[k++] = (a + 1).toShort(); idx[k++] = b.toShort(); idx[k++] = (b + 1).toShort()
        }
        require((segments + 1) * (rings + 1) <= 65535) { "Demasiados vértices para índices de 16 bits" }
        return MeshData(verts, 5, idx)
    }

    /**
     * Campo de estrellas sobre una esfera lejana: posición (3) + brillo (1) + tamaño (1) + tinte (1).
     * Distribución de brillo sesgada (muchas débiles, pocas brillantes) como en el cielo real.
     */
    fun starfield(count: Int, radius: Float, seed: Long): MeshData {
        val rnd = SeededRandom(seed)
        val data = FloatArray(count * 6)
        var o = 0
        repeat(count) {
            val z = rnd.range(-1f, 1f)
            val phi = rnd.range(0f, (2 * PI).toFloat())
            val rr = sqrt(1f - z * z)
            data[o++] = rr * cos(phi) * radius
            data[o++] = z * radius
            data[o++] = rr * sin(phi) * radius
            val mag = rnd.nextFloat().pow(6f)
            data[o++] = 0.25f + 0.75f * mag
            data[o++] = mag
            data[o++] = rnd.nextFloat()
        }
        return MeshData(data, 6, null)
    }

    /**
     * Partículas de un anillo orbital. Cada partícula guarda sus parámetros de órbita
     * (radio, ángulo inicial, velocidad angular, altura) y (tamaño, mezcla de color); su
     * posición se calcula en el vertex shader a partir del tiempo ⇒ render determinista.
     */
    fun particleRing(
        count: Int,
        innerRadius: Float,
        outerRadius: Float,
        thickness: Float,
        speed: Float,
        seed: Long,
    ): MeshData {
        val rnd = SeededRandom(seed)
        val data = FloatArray(count * 6)
        var o = 0
        repeat(count) {
            // Densidad mayor hacia el centro del anillo (perfil gaussiano aproximado).
            val g = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat()) / 3f
            val r = innerRadius + (outerRadius - innerRadius) * g
            data[o++] = r
            data[o++] = rnd.range(0f, (2 * PI).toFloat())
            // Ley de Kepler simplificada: ω ∝ r^-1.5
            data[o++] = speed * (innerRadius / r).pow(1.5f) * rnd.range(0.9f, 1.1f)
            data[o++] = (rnd.nextFloat() - 0.5f) * 2f * thickness
            data[o++] = rnd.range(0.35f, 1f)
            data[o++] = rnd.nextFloat()
        }
        return MeshData(data, 6, null)
    }

    /** Quad a pantalla completa en NDC (2 triángulos en strip): posición (2). */
    val fullscreenQuad: FloatArray = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
}
