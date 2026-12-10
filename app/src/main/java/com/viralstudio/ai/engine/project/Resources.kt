package com.viralstudio.ai.engine.project

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.engine.gltf.GltfModel
import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.mesh.Shapes
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Acceso a los modelos (biblioteca, proyecto o importados) — Android y JVM implementan la lectura. */
fun interface ModelProvider {
    /** Devuelve el modelo cargado (con caché) o null si no existe / no es válido. */
    fun model(path: String): GltfModel?
}

/**
 * Claves de malla deterministas y su construcción. La clave codifica la especificación
 * completa: dos nodos con la misma geometría comparten VBO (reutilización de buffers).
 */
object MeshFactory {
    private val json = Json { encodeDefaults = false }
    private val cache = object : LinkedHashMap<String, Mesh>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Mesh>?) = size > 96
    }

    fun key(g: GeometrySpec, detail: Float): String =
        "g:" + json.encodeToString(GeometrySpec.serializer(), g) + "@" + detail

    fun isGeometryKey(key: String) = key.startsWith("g:")

    /** Construye (o devuelve de caché) la malla de una clave "g:". */
    @Synchronized
    fun build(key: String): Mesh = cache.getOrPut(key) {
        require(isGeometryKey(key)) { "Clave de malla no procedural: $key" }
        val at = key.lastIndexOf('@')
        val spec = json.decodeFromString(GeometrySpec.serializer(), key.substring(2, at))
        Shapes.build(spec, key.substring(at + 1).toFloat())
    }

    fun modelKey(path: String, mesh: Int, prim: Int) = "m:$path#$mesh/$prim"

    /** Interpreta una clave "m:" → (ruta, malla, primitiva). */
    fun parseModelKey(key: String): Triple<String, Int, Int> {
        val body = key.removePrefix("m:")
        val path = body.substringBeforeLast('#')
        val (m, p) = body.substringAfterLast('#').split('/').map { it.toInt() }
        return Triple(path, m, p)
    }
}

/**
 * Partículas deterministas: cada partícula guarda origen, velocidad, instante de nacimiento
 * y semilla; el shader calcula la posición con la física analítica para cualquier tiempo.
 * 8 floats por partícula.
 */
object ParticleFactory {
    private val json = Json { encodeDefaults = true }
    const val FLOATS = 8

    fun key(s: ParticleSpec): String {
        // Sólo los campos que afectan al buffer (el resto son uniforms).
        val k = s.copy(size = 0f, color = "", color2 = null, gravity = emptyList(), swirl = 0f, additive = true, opacity = 1f, lifetime = s.lifetime)
        return "p:" + json.encodeToString(ParticleSpec.serializer(), k)
    }

    fun build(key: String): FloatArray = build(json.decodeFromString(ParticleSpec.serializer(), key.removePrefix("p:")))

    fun build(s: ParticleSpec): FloatArray {
        val rnd = SeededRandom(s.seed * 7919 + 13)
        val out = FloatArray(s.count * FLOATS)
        val dir = Shapes.norm(floatArrayOf(s.direction.getOrElse(0) { 0f }, s.direction.getOrElse(1) { 1f }, s.direction.getOrElse(2) { 0f }))
        val spreadCos = cos(Math.toRadians(s.spread.coerceIn(0f, 180f).toDouble())).toFloat()
        for (i in 0 until s.count) {
            val o = i * FLOATS
            val p = when (s.emitter) {
                "point" -> floatArrayOf(0f, 0f, 0f)
                "ring" -> { val a = rnd.nextFloat() * 2 * PI.toFloat(); floatArrayOf(cos(a) * s.radius, (rnd.nextFloat() - 0.5f) * s.radius * 0.05f, sin(a) * s.radius) }
                "disk" -> { val a = rnd.nextFloat() * 2 * PI.toFloat(); val r = sqrt(rnd.nextFloat()) * s.radius; floatArrayOf(cos(a) * r, 0f, sin(a) * r) }
                "box" -> floatArrayOf((rnd.nextFloat() - 0.5f) * 2 * s.radius, (rnd.nextFloat() - 0.5f) * 2 * s.radius, (rnd.nextFloat() - 0.5f) * 2 * s.radius)
                else -> { val v = randomUnit(rnd); val r = s.radius * Math.cbrt(rnd.nextFloat().toDouble()).toFloat(); floatArrayOf(v[0] * r, v[1] * r, v[2] * r) }
            }
            // dirección dentro del cono alrededor de "direction"
            val v = randomInCone(rnd, dir, spreadCos)
            val sp = s.speed * (0.6f + 0.8f * rnd.nextFloat())
            out[o] = p[0]; out[o + 1] = p[1]; out[o + 2] = p[2]
            out[o + 3] = v[0] * sp; out[o + 4] = v[1] * sp; out[o + 5] = v[2] * sp
            out[o + 6] = rnd.nextFloat() * s.lifetime
            out[o + 7] = rnd.nextFloat()
        }
        return out
    }

    private fun randomUnit(rnd: SeededRandom): FloatArray {
        val z = rnd.nextFloat() * 2 - 1
        val a = rnd.nextFloat() * 2 * PI.toFloat()
        val r = sqrt(1 - z * z)
        return floatArrayOf(cos(a) * r, z, sin(a) * r)
    }

    private fun randomInCone(rnd: SeededRandom, axis: FloatArray, cosMax: Float): FloatArray {
        val z = 1f - rnd.nextFloat() * (1f - cosMax)
        val a = rnd.nextFloat() * 2 * PI.toFloat()
        val r = sqrt((1 - z * z).coerceAtLeast(0f))
        val local = floatArrayOf(cos(a) * r, sin(a) * r, z)
        // base ortonormal alrededor del eje
        val t = if (kotlin.math.abs(axis[1]) < 0.9f) Shapes.norm(Shapes.cross(axis, floatArrayOf(0f, 1f, 0f))) else Shapes.norm(Shapes.cross(axis, floatArrayOf(1f, 0f, 0f)))
        val b = Shapes.cross(axis, t)
        return floatArrayOf(
            t[0] * local[0] + b[0] * local[1] + axis[0] * local[2],
            t[1] * local[0] + b[1] * local[1] + axis[1] * local[2],
            t[2] * local[0] + b[2] * local[1] + axis[2] * local[2],
        )
    }
}

/** Matrices locales de instancias (estáticas, deterministas por semilla). */
object InstanceFactory {
    class Layout(val positions: FloatArray, val scales: FloatArray, val axes: FloatArray, val phases: FloatArray, val speeds: FloatArray)

    fun layout(s: InstanceSpec): Layout {
        val rnd = SeededRandom(s.seed * 104729 + 7)
        val n = s.count
        val pos = FloatArray(n * 3); val sc = FloatArray(n); val axes = FloatArray(n * 3); val ph = FloatArray(n); val sp = FloatArray(n)
        val grid = kotlin.math.ceil(sqrt(n.toDouble())).toInt()
        for (i in 0 until n) {
            val p: FloatArray = when (s.distribution) {
                "ring" -> {
                    val a = rnd.nextFloat() * 2 * PI.toFloat()
                    val r = s.innerRadius + (s.radius - s.innerRadius) * rnd.nextFloat()
                    floatArrayOf(cos(a) * r, (rnd.nextFloat() - 0.5f) * s.thickness, sin(a) * r)
                }
                "disk" -> {
                    val a = rnd.nextFloat() * 2 * PI.toFloat()
                    val r = sqrt(rnd.nextFloat()) * s.radius
                    floatArrayOf(cos(a) * r, 0f, sin(a) * r)
                }
                "circle" -> {
                    // equiespaciadas en un círculo (pétalos, columnas, relojes…)
                    val a = i.toFloat() / n * 2 * PI.toFloat()
                    floatArrayOf(cos(a) * s.radius, 0f, sin(a) * s.radius)
                }
                // Pila: copias idénticas a intervalos regulares (size = paso x, y, z). Sin azar.
                "pila" -> floatArrayOf(i * s.size[0], i * s.size[1], i * s.size[2])
                "box" -> floatArrayOf((rnd.nextFloat() - 0.5f) * s.size[0], (rnd.nextFloat() - 0.5f) * s.size[1], (rnd.nextFloat() - 0.5f) * s.size[2])
                "grid" -> {
                    val gx = i % grid; val gz = i / grid
                    floatArrayOf((gx / (grid - 1f).coerceAtLeast(1f) - 0.5f) * s.size[0], 0f, (gz / (grid - 1f).coerceAtLeast(1f) - 0.5f) * s.size[2])
                }
                "cluster" -> {
                    // racimo: esferas apiladas en un cono invertido (uvas, piñas…)
                    val layer = rnd.nextFloat()
                    val a = rnd.nextFloat() * 2 * PI.toFloat()
                    val r = s.radius * (1f - layer * 0.8f) * sqrt(rnd.nextFloat())
                    floatArrayOf(cos(a) * r, -layer * s.radius * 2f, sin(a) * r)
                }
                else -> {
                    val z = rnd.nextFloat() * 2 - 1; val a = rnd.nextFloat() * 2 * PI.toFloat(); val rr = sqrt(1 - z * z)
                    val r = s.innerRadius + (s.radius - s.innerRadius) * Math.cbrt(rnd.nextFloat().toDouble()).toFloat()
                    floatArrayOf(cos(a) * rr * r, z * r, sin(a) * rr * r)
                }
            }
            p.copyInto(pos, i * 3)
            sc[i] = s.scaleMin + (s.scaleMax - s.scaleMin) * rnd.nextFloat()
            val z = rnd.nextFloat() * 2 - 1; val a = rnd.nextFloat() * 2 * PI.toFloat(); val rr = sqrt(1 - z * z)
            axes[i * 3] = cos(a) * rr; axes[i * 3 + 1] = z; axes[i * 3 + 2] = sin(a) * rr
            ph[i] = rnd.nextFloat() * 360f
            sp[i] = (rnd.nextFloat() * 2 - 1) * s.spin
            if (s.distribution == "pila") { sc[i] = 1f; ph[i] = 0f; sp[i] = 0f }
        }
        return Layout(pos, sc, axes, ph, sp)
    }
}
