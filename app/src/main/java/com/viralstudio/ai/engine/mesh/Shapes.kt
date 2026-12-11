package com.viralstudio.ai.engine.mesh

import com.viralstudio.ai.engine.project.GeometrySpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generadores de geometría procedural. Todas las mallas siguen la convención OpenGL:
 * triángulos en sentido antihorario vistos desde fuera, Y hacia arriba.
 */
object Shapes {

    val TYPES = setOf(
        "sphere", "box", "roundedBox", "cylinder", "cone", "capsule", "torus", "plane", "disk",
        "ring", "lathe", "tube", "helix", "terrain", "rock", "blob",
        // anatomía (fase 3)
        "tissue", "branch", "bundle",
    )

    /** Construye la malla de una especificación (ver [GeometrySpec]). */
    fun build(g: GeometrySpec, detail: Float = 1f): Mesh {
        val seg = max(6, (g.segments * detail).toInt())
        val rings = max(4, (g.rings * detail).toInt())
        val mesh = when (g.type) {
            "sphere" -> sphere(g.radius, seg, rings)
            "box" -> box(g.width, g.height, g.depth)
            "roundedBox" -> roundedBox(g.width, g.height, g.depth, g.cornerRadius, max(2, (4 * detail).toInt()))
            "cylinder" -> cylinder(g.radiusTop ?: g.radius, g.radiusBottom ?: g.radius, g.height, seg)
            "cone" -> cylinder(g.radiusTop ?: 0f, g.radiusBottom ?: g.radius, g.height, seg)
            "capsule" -> capsule(g.radius, g.height, seg, max(4, rings / 2))
            "torus" -> torus(g.radius, g.tube, seg, max(8, rings))
            "plane" -> plane(g.width, g.depth, max(1, g.segments.coerceAtMost(256)))
            "disk" -> ring(0f, g.radius, seg)
            "ring" -> ring(g.innerRadius, g.radius, seg)
            "lathe" -> lathe(g.profile.map { it[0] to it[1] }, seg)
            "tube" -> tube(g.path.map { floatArrayOf(it[0], it[1], it[2]) }, g.radius, seg / 2 + 4, max(8, g.rings * 2), g.radiusTop)
            "helix" -> tube(helixPath(g.radius, g.height, g.turns, max(32, (g.turns * 32).toInt())), g.tube, max(8, seg / 3), max(32, (g.turns * 32 * detail).toInt()), null)
            "terrain" -> terrain(g.width, g.depth, g.segments.coerceIn(8, 256), g.amplitude, g.frequency, g.seed)
            "rock" -> displacedSphere(g.radius, g.amplitude, g.frequency, g.seed, max(2, (3 * detail).toInt()), flat = true)
            "blob" -> displacedSphere(g.radius, g.amplitude, g.frequency, g.seed, max(3, (4 * detail).toInt()), flat = false)
            "tissue" -> tissue(g.width, g.height, g.depth, g.amplitude, g.amplitudeBottom, g.frequency, g.seed, g.seedBottom ?: g.seed,
                max(8, (g.segments * detail).toInt().coerceAtMost(160)))
            "branch" -> branch(g.path.map { floatArrayOf(it[0], it[1], it[2]) }, g.radius, g.radiusTop ?: g.radius * 0.45f,
                g.count.coerceIn(0, 6), g.levels.coerceIn(0, 3), g.seed, max(6, seg / 4), max(8, (rings * 2)), g.branchLength, g.planar)
            "bundle" -> bundle(g.width, g.radius, g.tube, g.count.coerceIn(1, 64), g.amplitude, g.frequency, g.seed, max(6, seg / 6), max(12, rings * 2))
            else -> throw IllegalArgumentException("Geometría desconocida: ${g.type}")
        }
        val shaped = if (g.flat && g.type != "rock") flatten(mesh) else mesh
        return if (g.cut) cutHalf(shaped) else shaped
    }

    /**
     * Bloque de tejido en corte (piel, mucosa, músculo…): caja de [w]×[h]×[d] con la cara
     * superior e inferior onduladas por ruido suave (papilas dérmicas, pliegues). Dos capas
     * encajan si la inferior de una usa la misma amplitud/frecuencia/semilla que la superior
     * de la siguiente. La cara frontal (z = d/2) es el plano de corte.
     */
    fun tissue(w: Float, h: Float, d: Float, ampTop: Float, ampBottom: Float, freq: Float, seedTop: Long, seedBottom: Long, n: Int): Mesh {
        val nt = ValueNoise(seedTop); val nb = ValueNoise(seedBottom)
        fun wave(no: ValueNoise, amp: Float, x: Float, z: Float): Float {
            if (amp == 0f) return 0f
            val f = no.fbm(x * freq + 31f, 0.37f, z * freq + 17f, 3)
            // crestas redondeadas tipo papila: realza los máximos
            return (f - 0.5f) * 2f * amp + amp * 0.35f * kotlin.math.sin(x * freq * 6.2832f * 0.5f + f * 3f)
        }
        fun top(x: Float, z: Float) = h / 2 + wave(nt, ampTop, x, z)
        fun bot(x: Float, z: Float) = -h / 2 + wave(nb, ampBottom, x, z)
        val b = MeshBuilder()
        val nz = max(4, (n * d / w).toInt().coerceAtMost(n))
        val e = w / n * 0.5f
        // caras superior (normal +y) e inferior (normal -y)
        for (side in 0..1) {
            val base = b.vertexCount
            for (j in 0..nz) for (i in 0..n) {
                val u = i.toFloat() / n; val v = j.toFloat() / nz
                val x = (u - 0.5f) * w; val z = (v - 0.5f) * d
                if (side == 0) {
                    val nn = norm(floatArrayOf(top(x - e, z) - top(x + e, z), 2 * e, top(x, z - e) - top(x, z + e)))
                    b.vertex(x, top(x, z), z, nn[0], nn[1], nn[2], u, v)
                } else {
                    val nn = norm(floatArrayOf(-(bot(x - e, z) - bot(x + e, z)), -2 * e, -(bot(x, z - e) - bot(x, z + e))))
                    b.vertex(x, bot(x, z), z, nn[0], nn[1], nn[2], u, v)
                }
            }
            val st = n + 1
            for (j in 0 until nz) for (i in 0 until n) {
                val a = base + j * st + i
                if (side == 0) b.quad(a, a + st, a + st + 1, a + 1) else b.quad(a, a + 1, a + st + 1, a + st)
            }
        }
        // paredes: frente (+z), fondo (-z), derecha (+x), izquierda (-x); u a lo largo, v = altura
        fun wall(cnt: Int, at: (Int) -> Pair<Float, Float>, nx: Float, nzz: Float, flip: Boolean) {
            val base = b.vertexCount
            for (i in 0..cnt) {
                val (x, z) = at(i)
                val u = i.toFloat() / cnt
                val yt = top(x, z); val yb = bot(x, z)
                b.vertex(x, yt, z, nx, 0f, nzz, u, 0f)
                b.vertex(x, yb, z, nx, 0f, nzz, u, (yt - yb) / w)
            }
            for (i in 0 until cnt) {
                val a = base + i * 2
                if (flip) b.quad(a, a + 2, a + 3, a + 1) else b.quad(a, a + 1, a + 3, a + 2)
            }
        }
        wall(n, { i -> (i.toFloat() / n - 0.5f) * w to d / 2 }, 0f, 1f, false)
        wall(n, { i -> (i.toFloat() / n - 0.5f) * w to -d / 2 }, 0f, -1f, true)
        wall(nz, { i -> w / 2 to (i.toFloat() / nz - 0.5f) * d }, 1f, 0f, true)
        wall(nz, { i -> -w / 2 to (i.toFloat() / nz - 0.5f) * d }, -1f, 0f, false)
        return b.build()
    }

    /**
     * Árbol ramificado (vasos sanguíneos, nervios, dendritas, bronquios): el tronco sigue
     * [path]; en cada nivel salen [count] ramas más finas y cortas en direcciones deterministas.
     */
    fun branch(path: List<FloatArray>, r0: Float, r1: Float, count: Int, levels: Int, seed: Long, radial: Int, samples: Int, lengthRatio: Float = 0.4f, planar: Boolean = false): Mesh {
        require(path.size >= 2) { "branch necesita al menos 2 puntos en path" }
        val rnd = com.viralstudio.ai.core.timeline.SeededRandom(seed * 7717 + 3)
        val parts = ArrayList<Mesh>()
        fun grow(pts: List<FloatArray>, ra: Float, rb: Float, level: Int, rad: Int, smp: Int) {
            parts += tube(pts, ra, rad, smp, rb)
            if (level >= levels || count == 0) return
            val curve = catmull(pts, 32)
            var len = 0f
            for (i in 1 until curve.size) len += kotlin.math.sqrt(sub(curve[i], curve[i - 1]).let { it[0] * it[0] + it[1] * it[1] + it[2] * it[2] })
            for (k in 0 until count) {
                val t = 0.25f + 0.65f * (k + rnd.nextFloat() * 0.8f) / count
                val idx = (t * (curve.size - 1)).toInt().coerceIn(1, curve.size - 2)
                val p = curve[idx]
                val tan = norm(sub(curve[idx + 1], curve[idx - 1]))
                val rv = floatArrayOf(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f)
                // planar: las ramas quedan en el plano XY (p. ej. a ras de la cara de corte de un tejido)
                val side = if (planar) norm(cross(floatArrayOf(0f, 0f, if (k % 2 == 0) 1f else -1f), tan)) else norm(cross(tan, rv))
                val ang = 0.55f + rnd.nextFloat() * 0.5f
                val dir = norm(floatArrayOf(tan[0] * kotlin.math.cos(ang) + side[0] * kotlin.math.sin(ang), tan[1] * kotlin.math.cos(ang) + side[1] * kotlin.math.sin(ang), tan[2] * kotlin.math.cos(ang) + side[2] * kotlin.math.sin(ang)))
                val l = len * lengthRatio * (0.8f + 0.45f * rnd.nextFloat())
                val bend = if (planar) side else norm(cross(dir, side))
                val wob = 0.15f * l * (rnd.nextFloat() - 0.5f)
                val pts2 = listOf(
                    p,
                    floatArrayOf(p[0] + dir[0] * l * 0.5f + bend[0] * wob, p[1] + dir[1] * l * 0.5f + bend[1] * wob, p[2] + dir[2] * l * 0.5f + bend[2] * wob),
                    floatArrayOf(p[0] + dir[0] * l, p[1] + dir[1] * l, p[2] + dir[2] * l),
                )
                val ra2 = (ra + (rb - ra) * t) * 0.62f
                grow(pts2, ra2, ra2 * 0.4f, level + 1, max(5, rad - 2), max(8, smp / 2))
            }
        }
        grow(path, r0, r1, 0, radial, samples)
        return merge(parts)
    }

    /**
     * Haz de fibras paralelas onduladas a lo largo de X (colágeno, fibras musculares,
     * fascículos nerviosos): [count] tubos de radio [fiber] dentro de un cilindro de radio [r].
     */
    fun bundle(len: Float, r: Float, fiber: Float, count: Int, amp: Float, freq: Float, seed: Long, radial: Int, samples: Int): Mesh {
        val rnd = com.viralstudio.ai.core.timeline.SeededRandom(seed * 4421 + 9)
        val parts = ArrayList<Mesh>()
        val golden = 2.39996f
        for (k in 0 until count) {
            val rr = r * kotlin.math.sqrt((k + 0.5f) / count)
            val a = k * golden
            val y0 = kotlin.math.sin(a) * rr; val z0 = kotlin.math.cos(a) * rr
            val ph = rnd.nextFloat() * 6.2832f
            val pts = (0..8).map { i ->
                val x = (i / 8f - 0.5f) * len
                floatArrayOf(x, y0 + amp * kotlin.math.sin(x * freq + ph), z0 + amp * 0.6f * kotlin.math.cos(x * freq * 0.7f + ph))
            }
            parts += tube(pts, fiber * (0.8f + 0.4f * rnd.nextFloat()), radial, samples, null)
        }
        return merge(parts)
    }

    /** Une varias mallas (mismo formato, sin esqueleto) en una sola. */
    fun merge(parts: List<Mesh>): Mesh {
        val b = MeshBuilder()
        for (m in parts) {
            val base = b.vertexCount
            val v = m.vertices; val s = m.stride
            for (i in 0 until m.vertexCount) b.vertex(v[i * s], v[i * s + 1], v[i * s + 2], v[i * s + 3], v[i * s + 4], v[i * s + 5], v[i * s + 6], v[i * s + 7])
            var i = 0
            while (i < m.indices.size) { b.tri(base + m.indices[i], base + m.indices[i + 1], base + m.indices[i + 2]); i += 3 }
        }
        return b.build()
    }

    /**
     * Corte transversal: aplana la mitad z > 0 sobre el plano z = 0 (normal +z). El resultado
     * es la pieza vista "abierta" por la mitad; las capas internas se añaden como nodos hijos.
     */
    fun cutHalf(m: Mesh): Mesh {
        val v = m.vertices.copyOf(); val s = m.stride
        for (i in 0 until m.vertexCount) {
            val o = i * s
            if (v[o + 2] > 0f) {
                v[o + 2] = 0f
                v[o + 3] = 0f; v[o + 4] = 0f; v[o + 5] = 1f
                // UV planar del corte para que la textura se vea en la cara abierta
                v[o + 6] = v[o] * 0.5f + 0.5f; v[o + 7] = 0.5f - v[o + 1] * 0.5f
            }
        }
        // los triángulos completamente aplanados que miran hacia -z se descartan
        val idx = ArrayList<Int>(m.indices.size)
        var i = 0
        while (i < m.indices.size) {
            val a = m.indices[i]; val b = m.indices[i + 1]; val c = m.indices[i + 2]
            val flatTri = v[a * s + 2] == 0f && v[b * s + 2] == 0f && v[c * s + 2] == 0f
            if (flatTri) {
                val pa = floatArrayOf(v[a * s], v[a * s + 1], 0f); val pb = floatArrayOf(v[b * s], v[b * s + 1], 0f); val pc = floatArrayOf(v[c * s], v[c * s + 1], 0f)
                val nz = cross(sub(pb, pa), sub(pc, pa))[2]
                if (nz < 0f) { idx += c; idx += b; idx += a } else { idx += a; idx += b; idx += c }
            } else { idx += a; idx += b; idx += c }
            i += 3
        }
        return Mesh(v, idx.toIntArray(), m.skinned, m.baseColor, m.baseColorTexture, m.metallic, m.roughness)
    }

    fun sphere(r: Float, seg: Int, rings: Int): Mesh {
        val b = MeshBuilder()
        for (i in 0..rings) {
            val v = i.toFloat() / rings
            val th = v * PI
            for (j in 0..seg) {
                val u = j.toFloat() / seg
                val ph = u * 2 * PI
                val x = (sin(th) * sin(ph)).toFloat(); val y = cos(th).toFloat(); val z = (sin(th) * cos(ph)).toFloat()
                b.vertex(x * r, y * r, z * r, x, y, z, u, v)
            }
        }
        val st = seg + 1
        for (i in 0 until rings) for (j in 0 until seg) {
            val a = i * st + j; val c = a + st
            b.tri(a, c, a + 1); b.tri(a + 1, c, c + 1)
        }
        return b.build()
    }

    fun box(w: Float, h: Float, d: Float): Mesh {
        val b = MeshBuilder()
        val hx = w / 2; val hy = h / 2; val hz = d / 2
        // (normal, eje u, eje v)
        val faces = arrayOf(
            floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f), floatArrayOf(-1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f),
            floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, -1f), floatArrayOf(0f, -1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f),
            floatArrayOf(0f, 0f, 1f, 1f, 0f, 0f, 0f, 1f, 0f), floatArrayOf(0f, 0f, -1f, -1f, 0f, 0f, 0f, 1f, 0f),
        )
        for (f in faces) {
            val base = b.vertexCount
            for ((su, sv) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                val x = f[0] * hx + su * f[3] * hx + sv * f[6] * hx
                val y = f[1] * hy + su * f[4] * hy + sv * f[7] * hy
                val z = f[2] * hz + su * f[5] * hz + sv * f[8] * hz
                b.vertex(x, y, z, f[0], f[1], f[2], (su + 1) / 2, (1 - sv) / 2)
            }
            b.quad(base, base + 1, base + 2, base + 3)
        }
        return b.build()
    }

    /** Caja con esquinas redondeadas: cada cara se subdivide y se proyecta sobre esquinas esféricas. */
    fun roundedBox(w: Float, h: Float, d: Float, radius: Float, k: Int): Mesh {
        val r = radius.coerceIn(0.001f, minOf(w, h, d) / 2 * 0.999f)
        val half = floatArrayOf(w / 2, h / 2, d / 2)
        val inner = floatArrayOf(half[0] - r, half[1] - r, half[2] - r)
        fun coords(axis: Int): FloatArray {
            val list = ArrayList<Float>()
            for (i in 0..k) list += -half[axis] + (half[axis] - inner[axis]) * i / k
            for (i in 0..k) list += inner[axis] + (half[axis] - inner[axis]) * i / k
            return list.toFloatArray()
        }
        val b = MeshBuilder()
        // normal axis n, u axis, v axis, sign
        val faces = listOf(
            intArrayOf(0, 2, 1, 1), intArrayOf(0, 2, 1, -1), intArrayOf(1, 0, 2, 1),
            intArrayOf(1, 0, 2, -1), intArrayOf(2, 0, 1, 1), intArrayOf(2, 0, 1, -1),
        )
        for (f in faces) {
            val n = f[0]; val ua = f[1]; val va = f[2]; val s = f[3].toFloat()
            val cu = coords(ua); val cv = coords(va)
            val base = b.vertexCount
            for (j in cv.indices) for (i in cu.indices) {
                val p = FloatArray(3)
                p[n] = s * half[n]; p[ua] = cu[i]; p[va] = cv[j]
                val c = FloatArray(3) { p[it].coerceIn(-inner[it], inner[it]) }
                var dx = p[0] - c[0]; var dy = p[1] - c[1]; var dz = p[2] - c[2]
                val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f)
                dx /= l; dy /= l; dz /= l
                b.vertex(c[0] + dx * r, c[1] + dy * r, c[2] + dz * r, dx, dy, dz, i.toFloat() / (cu.size - 1), j.toFloat() / (cv.size - 1))
            }
            val cols = cu.size
            for (j in 0 until cv.size - 1) for (i in 0 until cols - 1) {
                val a = base + j * cols + i
                // Orientación según el signo y el orden de ejes para que la cara mire hacia fuera.
                val nrm = crossSign(n, ua, va) * s
                if (nrm > 0) b.quad(a, a + 1, a + cols + 1, a + cols) else b.quad(a, a + cols, a + cols + 1, a + 1)
            }
        }
        return b.build()
    }

    private fun crossSign(n: Int, u: Int, v: Int): Float {
        // signo de (e_u × e_v)·e_n
        val eu = FloatArray(3).also { it[u] = 1f }; val ev = FloatArray(3).also { it[v] = 1f }
        val c = floatArrayOf(eu[1] * ev[2] - eu[2] * ev[1], eu[2] * ev[0] - eu[0] * ev[2], eu[0] * ev[1] - eu[1] * ev[0])
        return c[n]
    }

    fun cylinder(rTop: Float, rBottom: Float, h: Float, seg: Int): Mesh {
        val b = MeshBuilder()
        val hy = h / 2
        val slope = (rBottom - rTop) / h
        val nl = sqrt(1 + slope * slope)
        for (i in 0..1) {
            val y = if (i == 0) hy else -hy
            val r = if (i == 0) rTop else rBottom
            for (j in 0..seg) {
                val u = j.toFloat() / seg
                val a = u * 2 * PI
                val sx = sin(a).toFloat(); val cz = cos(a).toFloat()
                b.vertex(sx * r, y, cz * r, sx / nl, slope / nl, cz / nl, u, i.toFloat())
            }
        }
        val st = seg + 1
        for (j in 0 until seg) b.quad(j, st + j, st + j + 1, j + 1)
        cap(b, rTop, hy, seg, true)
        cap(b, rBottom, -hy, seg, false)
        return b.build()
    }

    private fun cap(b: MeshBuilder, r: Float, y: Float, seg: Int, top: Boolean) {
        if (r <= 0f) return
        val ny = if (top) 1f else -1f
        val c = b.vertex(0f, y, 0f, 0f, ny, 0f, 0.5f, 0.5f)
        val first = b.vertexCount
        for (j in 0..seg) {
            val a = j.toFloat() / seg * 2 * PI
            val sx = sin(a).toFloat(); val cz = cos(a).toFloat()
            b.vertex(sx * r, y, cz * r, 0f, ny, 0f, 0.5f + sx / 2, 0.5f + cz / 2)
        }
        for (j in 0 until seg) if (top) b.tri(c, first + j, first + j + 1) else b.tri(c, first + j + 1, first + j)
    }

    fun capsule(r: Float, h: Float, seg: Int, halfRings: Int): Mesh {
        val prof = ArrayList<Pair<Float, Float>>()
        for (i in 0..halfRings) {
            val a = PI / 2 * i / halfRings
            prof += (sin(a) * r).toFloat() to (h / 2 + cos(a) * r).toFloat()
        }
        for (i in 0..halfRings) {
            val a = PI / 2 + PI / 2 * i / halfRings
            prof += (sin(a) * r).toFloat() to (-h / 2 + cos(a) * r).toFloat()
        }
        return lathe(prof, seg)
    }

    fun torus(r: Float, tube: Float, seg: Int, rings: Int): Mesh {
        val b = MeshBuilder()
        for (i in 0..seg) {
            val u = i.toFloat() / seg
            val a = u * 2 * PI
            for (j in 0..rings) {
                val v = j.toFloat() / rings
                val c = v * 2 * PI
                val nx = (cos(c) * sin(a)).toFloat(); val ny = sin(c).toFloat(); val nz = (cos(c) * cos(a)).toFloat()
                val cx = (sin(a) * r).toFloat(); val cz = (cos(a) * r).toFloat()
                b.vertex(cx + nx * tube, ny * tube, cz + nz * tube, nx, ny, nz, u, v)
            }
        }
        val st = rings + 1
        for (i in 0 until seg) for (j in 0 until rings) {
            val a = i * st + j; val c = a + st
            b.quad(a, c, c + 1, a + 1)
        }
        return b.build()
    }

    fun plane(w: Float, d: Float, n: Int): Mesh {
        val b = MeshBuilder()
        for (j in 0..n) for (i in 0..n) {
            val u = i.toFloat() / n; val v = j.toFloat() / n
            b.vertex((u - 0.5f) * w, 0f, (v - 0.5f) * d, 0f, 1f, 0f, u, v)
        }
        val st = n + 1
        for (j in 0 until n) for (i in 0 until n) {
            val a = j * st + i
            b.quad(a, a + st, a + st + 1, a + 1)
        }
        return b.build()
    }

    /** Anillo plano mirando a +Y. uv.x = posición radial (0 interior → 1 exterior). */
    fun ring(inner: Float, outer: Float, seg: Int): Mesh {
        val b = MeshBuilder()
        for (j in 0..seg) {
            val a = j.toFloat() / seg * 2 * PI
            val sx = sin(a).toFloat(); val cz = cos(a).toFloat()
            b.vertex(sx * inner, 0f, cz * inner, 0f, 1f, 0f, 0f, j.toFloat() / seg)
            b.vertex(sx * outer, 0f, cz * outer, 0f, 1f, 0f, 1f, j.toFloat() / seg)
        }
        for (j in 0 until seg) {
            val a = j * 2
            b.quad(a, a + 1, a + 3, a + 2)
        }
        return b.build()
    }

    /** Superficie de revolución alrededor de Y a partir de un perfil [(radio, y)] de arriba abajo. */
    fun lathe(profile: List<Pair<Float, Float>>, seg: Int): Mesh {
        require(profile.size >= 2) { "lathe necesita al menos 2 puntos de perfil" }
        val b = MeshBuilder()
        val n = profile.size
        // normales 2D del perfil (perpendicular a la tangente, hacia fuera)
        val n2 = Array(n) { i ->
            val p0 = profile[maxOf(0, i - 1)]; val p1 = profile[minOf(n - 1, i + 1)]
            val tr = p1.first - p0.first; val ty = p1.second - p0.second
            // tangente (tr, ty) recorrida hacia abajo ⇒ normal = (-ty, tr) apunta hacia fuera
            var nr = -ty; var ny = tr
            val l = sqrt(nr * nr + ny * ny).coerceAtLeast(1e-6f)
            nr /= l; ny /= l
            nr to ny
        }
        // Orientación global (no por punto): así los perfiles cóncavos (glóbulo rojo, copas)
        // conservan sus normales hacia dentro en las zonas hundidas.
        if (n2.sumOf { it.first.toDouble() } < 0) for (i in 0 until n) n2[i] = -n2[i].first to -n2[i].second
        // longitud acumulada para la coordenada v
        val acc = FloatArray(n)
        for (i in 1 until n) {
            val dr = profile[i].first - profile[i - 1].first; val dy = profile[i].second - profile[i - 1].second
            acc[i] = acc[i - 1] + sqrt(dr * dr + dy * dy)
        }
        val total = acc[n - 1].coerceAtLeast(1e-6f)
        for (i in 0 until n) {
            val (r, y) = profile[i]
            val (nr, ny) = n2[i]
            for (j in 0..seg) {
                val u = j.toFloat() / seg
                val a = u * 2 * PI
                val sx = sin(a).toFloat(); val cz = cos(a).toFloat()
                b.vertex(sx * r, y, cz * r, sx * nr, ny, cz * nr, u, acc[i] / total)
            }
        }
        val st = seg + 1
        for (i in 0 until n - 1) for (j in 0 until seg) {
            val a = i * st + j; val c = a + st
            b.quad(a, c, c + 1, a + 1)
        }
        return b.build()
    }

    fun helixPath(r: Float, h: Float, turns: Float, samples: Int): List<FloatArray> = (0..samples).map { i ->
        val t = i.toFloat() / samples
        val a = t * turns * 2 * PI
        floatArrayOf((cos(a) * r).toFloat(), (t - 0.5f) * h, (sin(a) * r).toFloat())
    }

    /** Tubo a lo largo de una curva Catmull-Rom con marcos de transporte paralelo. */
    fun tube(points: List<FloatArray>, radius: Float, radial: Int, samples: Int, endRadius: Float?): Mesh {
        require(points.size >= 2) { "tube necesita al menos 2 puntos" }
        val path = catmull(points, samples)
        val n = path.size
        val tangents = Array(n) { i ->
            val a = path[maxOf(0, i - 1)]; val c = path[minOf(n - 1, i + 1)]
            norm(floatArrayOf(c[0] - a[0], c[1] - a[1], c[2] - a[2]))
        }
        var normal = anyPerp(tangents[0])
        val b = MeshBuilder()
        for (i in 0 until n) {
            val t = tangents[i]
            // transporte paralelo: proyectar la normal anterior en el plano perpendicular
            val d = normal[0] * t[0] + normal[1] * t[1] + normal[2] * t[2]
            normal = norm(floatArrayOf(normal[0] - d * t[0], normal[1] - d * t[1], normal[2] - d * t[2]))
            val bin = cross(t, normal)
            val v = i.toFloat() / (n - 1)
            val r = if (endRadius != null) radius + (endRadius - radius) * v else radius
            for (j in 0..radial) {
                val a = j.toFloat() / radial * 2 * PI
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                val nx = normal[0] * ca + bin[0] * sa; val ny = normal[1] * ca + bin[1] * sa; val nz = normal[2] * ca + bin[2] * sa
                b.vertex(path[i][0] + nx * r, path[i][1] + ny * r, path[i][2] + nz * r, nx, ny, nz, j.toFloat() / radial, v)
            }
        }
        val st = radial + 1
        for (i in 0 until n - 1) for (j in 0 until radial) {
            val a = i * st + j; val c = a + st
            b.quad(a, a + 1, c + 1, c)
        }
        return b.build()
    }

    internal fun catmull(p: List<FloatArray>, samples: Int): List<FloatArray> {
        if (p.size == 2) return (0..samples).map { i -> val t = i.toFloat() / samples; FloatArray(3) { p[0][it] + (p[1][it] - p[0][it]) * t } }
        val out = ArrayList<FloatArray>()
        val segs = p.size - 1
        for (i in 0..samples) {
            val g = i.toFloat() / samples * segs
            val s = minOf(segs - 1, g.toInt())
            val t = g - s
            val p0 = p[maxOf(0, s - 1)]; val p1 = p[s]; val p2 = p[s + 1]; val p3 = p[minOf(p.size - 1, s + 2)]
            out += FloatArray(3) { k ->
                val t2 = t * t; val t3 = t2 * t
                0.5f * (2 * p1[k] + (-p0[k] + p2[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2 + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3)
            }
        }
        return out
    }

    fun terrain(w: Float, d: Float, n: Int, amp: Float, freq: Float, seed: Long): Mesh {
        val noise = ValueNoise(seed)
        fun height(x: Float, z: Float): Float {
            val f = noise.fbm(x * freq / 10f + 100f, 0.5f, z * freq / 10f + 100f, 5)
            // crestas suaves: valles más planos y picos marcados
            return (f - 0.45f) * 2f * amp * (0.6f + 0.4f * f)
        }
        val b = MeshBuilder()
        val e = w / n * 0.5f
        for (j in 0..n) for (i in 0..n) {
            val u = i.toFloat() / n; val v = j.toFloat() / n
            val x = (u - 0.5f) * w; val z = (v - 0.5f) * d
            val y = height(x, z)
            val nx = height(x - e, z) - height(x + e, z); val nz = height(x, z - e) - height(x, z + e)
            val nn = norm(floatArrayOf(nx, 2 * e, nz))
            b.vertex(x, y, z, nn[0], nn[1], nn[2], u, v)
        }
        val st = n + 1
        for (j in 0 until n) for (i in 0 until n) {
            val a = j * st + i
            b.quad(a, a + st, a + st + 1, a + 1)
        }
        return b.build()
    }

    /** Icosfera subdividida y desplazada por ruido: rocas (facetadas) u órganos (suaves). */
    fun displacedSphere(r: Float, amp: Float, freq: Float, seed: Long, subdiv: Int, flat: Boolean): Mesh {
        val (verts, faces) = icosphere(subdiv)
        val noise = ValueNoise(seed)
        val disp = verts.map { p ->
            val n = noise.fbm(p[0] * freq + 7f, p[1] * freq + 3f, p[2] * freq + 11f, 4)
            val k = r * (1f + (n - 0.5f) * 2f * amp)
            floatArrayOf(p[0] * k, p[1] * k, p[2] * k)
        }
        val b = MeshBuilder()
        if (flat) {
            for (f in faces) {
                val a = disp[f[0]]; val c = disp[f[1]]; val d = disp[f[2]]
                val nn = norm(cross(sub(c, a), sub(d, a)))
                for (p in listOf(a, c, d)) b.vertex(p[0], p[1], p[2], nn[0], nn[1], nn[2], sphU(p), sphV(p))
                val base = b.vertexCount - 3
                b.tri(base, base + 1, base + 2)
            }
        } else {
            val normals = Array(disp.size) { FloatArray(3) }
            for (f in faces) {
                val a = disp[f[0]]; val c = disp[f[1]]; val d = disp[f[2]]
                val fn = cross(sub(c, a), sub(d, a))
                for (k in f) { normals[k][0] += fn[0]; normals[k][1] += fn[1]; normals[k][2] += fn[2] }
            }
            disp.forEachIndexed { i, p ->
                val nn = norm(normals[i])
                b.vertex(p[0], p[1], p[2], nn[0], nn[1], nn[2], sphU(verts[i]), sphV(verts[i]))
            }
            for (f in faces) b.tri(f[0], f[1], f[2])
        }
        return b.build()
    }

    private fun sphU(p: FloatArray) = (atan2(p[0], p[2]) / (2 * PI) + 0.5).toFloat()
    private fun sphV(p: FloatArray): Float {
        val l = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]).coerceAtLeast(1e-6f)
        return (kotlin.math.acos((p[1] / l).coerceIn(-1f, 1f)) / PI).toFloat()
    }

    fun icosphere(subdiv: Int): Pair<List<FloatArray>, List<IntArray>> {
        val t = ((1 + sqrt(5.0)) / 2).toFloat()
        val verts = arrayListOf(
            floatArrayOf(-1f, t, 0f), floatArrayOf(1f, t, 0f), floatArrayOf(-1f, -t, 0f), floatArrayOf(1f, -t, 0f),
            floatArrayOf(0f, -1f, t), floatArrayOf(0f, 1f, t), floatArrayOf(0f, -1f, -t), floatArrayOf(0f, 1f, -t),
            floatArrayOf(t, 0f, -1f), floatArrayOf(t, 0f, 1f), floatArrayOf(-t, 0f, -1f), floatArrayOf(-t, 0f, 1f),
        ).map { norm(it) }.toMutableList()
        var faces = listOf(
            intArrayOf(0, 11, 5), intArrayOf(0, 5, 1), intArrayOf(0, 1, 7), intArrayOf(0, 7, 10), intArrayOf(0, 10, 11),
            intArrayOf(1, 5, 9), intArrayOf(5, 11, 4), intArrayOf(11, 10, 2), intArrayOf(10, 7, 6), intArrayOf(7, 1, 8),
            intArrayOf(3, 9, 4), intArrayOf(3, 4, 2), intArrayOf(3, 2, 6), intArrayOf(3, 6, 8), intArrayOf(3, 8, 9),
            intArrayOf(4, 9, 5), intArrayOf(2, 4, 11), intArrayOf(6, 2, 10), intArrayOf(8, 6, 7), intArrayOf(9, 8, 1),
        )
        repeat(subdiv) {
            val cache = HashMap<Long, Int>()
            fun mid(a: Int, b: Int): Int {
                val key = if (a < b) (a.toLong() shl 32) or b.toLong() else (b.toLong() shl 32) or a.toLong()
                return cache.getOrPut(key) {
                    val p = verts[a]; val q = verts[b]
                    verts += norm(floatArrayOf((p[0] + q[0]) / 2, (p[1] + q[1]) / 2, (p[2] + q[2]) / 2))
                    verts.size - 1
                }
            }
            faces = faces.flatMap { f ->
                val a = mid(f[0], f[1]); val b = mid(f[1], f[2]); val c = mid(f[2], f[0])
                listOf(intArrayOf(f[0], a, c), intArrayOf(f[1], b, a), intArrayOf(f[2], c, b), intArrayOf(a, b, c))
            }
        }
        return verts to faces
    }

    /** Convierte una malla a sombreado plano (normales por cara). */
    fun flatten(m: Mesh): Mesh {
        val b = MeshBuilder()
        val v = m.vertices; val s = m.stride
        var i = 0
        while (i < m.indices.size) {
            val ids = intArrayOf(m.indices[i], m.indices[i + 1], m.indices[i + 2])
            val p = ids.map { floatArrayOf(v[it * s], v[it * s + 1], v[it * s + 2]) }
            val nn = norm(cross(sub(p[1], p[0]), sub(p[2], p[0])))
            for (k in 0..2) b.vertex(p[k][0], p[k][1], p[k][2], nn[0], nn[1], nn[2], v[ids[k] * s + 6], v[ids[k] * s + 7])
            val base = b.vertexCount - 3
            b.tri(base, base + 1, base + 2)
            i += 3
        }
        return b.build()
    }

    internal fun sub(a: FloatArray, b: FloatArray) = floatArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
    internal fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    internal fun norm(a: FloatArray): FloatArray {
        val l = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
        return if (l < 1e-8f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(a[0] / l, a[1] / l, a[2] / l)
    }
    private fun anyPerp(t: FloatArray): FloatArray =
        norm(if (abs(t[1]) < 0.9f) cross(t, floatArrayOf(0f, 1f, 0f)) else cross(t, floatArrayOf(1f, 0f, 0f)))
}
