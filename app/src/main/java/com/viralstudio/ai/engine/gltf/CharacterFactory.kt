package com.viralstudio.ai.engine.gltf

import com.viralstudio.ai.engine.mesh.Mesh
import com.viralstudio.ai.engine.mesh.Shapes
import com.viralstudio.ai.engine.project.M4
import com.viralstudio.ai.engine.project.Quat
import kotlin.math.PI
import kotlin.math.sin

/**
 * Genera los personajes ORIGINALES de la biblioteca (persona, robot, esqueleto) como GLB con
 * esqueleto real (skin glTF de 17 huesos) y clips de animación (idle, walk, wave, talk,
 * celebrate). Todo es procedural y propio: licencia del proyecto, sin recursos de terceros.
 *
 * Convención: el personaje mira hacia +Z, Y arriba, pies en y = 0, altura ≈ 1,8.
 */
object CharacterFactory {

    val JOINT_NAMES = listOf(
        "hips", "spine", "chest", "neck", "head",
        "upperArm.L", "lowerArm.L", "hand.L", "upperArm.R", "lowerArm.R", "hand.R",
        "upperLeg.L", "lowerLeg.L", "foot.L", "upperLeg.R", "lowerLeg.R", "foot.R",
    )
    private val PARENT = intArrayOf(-1, 0, 1, 2, 3, 2, 5, 6, 2, 8, 9, 0, 11, 12, 0, 14, 15)
    private val LOCAL = arrayOf(
        floatArrayOf(0f, 0.95f, 0f), floatArrayOf(0f, 0.12f, 0f), floatArrayOf(0f, 0.22f, 0f), floatArrayOf(0f, 0.2f, 0f), floatArrayOf(0f, 0.1f, 0f),
        floatArrayOf(0.2f, 0.16f, 0f), floatArrayOf(0f, -0.29f, 0f), floatArrayOf(0f, -0.26f, 0f),
        floatArrayOf(-0.2f, 0.16f, 0f), floatArrayOf(0f, -0.29f, 0f), floatArrayOf(0f, -0.26f, 0f),
        floatArrayOf(0.1f, -0.05f, 0f), floatArrayOf(0f, -0.43f, 0f), floatArrayOf(0f, -0.42f, 0f),
        floatArrayOf(-0.1f, -0.05f, 0f), floatArrayOf(0f, -0.43f, 0f), floatArrayOf(0f, -0.42f, 0f),
    )
    const val HIPS = 0; const val SPINE = 1; const val CHEST = 2; const val NECK = 3; const val HEAD = 4
    const val UARM_L = 5; const val LARM_L = 6; const val HAND_L = 7; const val UARM_R = 8; const val LARM_R = 9; const val HAND_R = 10
    const val ULEG_L = 11; const val LLEG_L = 12; const val FOOT_L = 13; const val ULEG_R = 14; const val LLEG_R = 15; const val FOOT_R = 16

    /** Posición global de reposo de cada hueso. */
    val restGlobal: Array<FloatArray> = Array(LOCAL.size) { FloatArray(3) }.also { g ->
        for (i in LOCAL.indices) {
            val p = PARENT[i]
            for (k in 0..2) g[i][k] = LOCAL[i][k] + (if (p >= 0) g[p][k] else 0f)
        }
    }

    val KINDS = listOf("persona", "robot", "esqueleto")

    fun build(kind: String): ByteArray {
        val parts = when (kind) {
            "persona" -> person()
            "robot" -> robot()
            "esqueleto" -> skeleton()
            else -> throw IllegalArgumentException("Personaje desconocido: $kind")
        }
        // Una primitiva por material
        val prims = parts.groupBy { it.material }.map { (mat, list) -> merge(mat, list) }
        val jointCount = LOCAL.size
        // Nodo 0..16 = huesos; nodo 17 = malla con skin; nodo 18 = raíz
        val nodes = ArrayList<GlbWriter.Node>()
        for (i in 0 until jointCount) {
            nodes += GlbWriter.Node(JOINT_NAMES[i], LOCAL[i].copyOf(), children = (0 until jointCount).filter { PARENT[it] == i })
        }
        nodes += GlbWriter.Node("$kind-mesh", mesh = 0, skin = 0)
        nodes += GlbWriter.Node(kind, children = listOf(0, jointCount))
        val ibm = FloatArray(16 * jointCount)
        for (j in 0 until jointCount) {
            val m = M4.identity(); m[12] = -restGlobal[j][0]; m[13] = -restGlobal[j][1]; m[14] = -restGlobal[j][2]
            m.copyInto(ibm, j * 16)
        }
        return GlbWriter().write(nodes, listOf(prims), (0 until jointCount).toList(), ibm, clips(kind), listOf(jointCount + 1), "Viral Studio AI CharacterFactory")
    }

    class Mat(val name: String, val color: FloatArray, val metallic: Float, val roughness: Float)
    private class Part(val mesh: Mesh, val transform: FloatArray, val joint: Int, val material: Mat)

    private fun merge(mat: Mat, parts: List<Part>): GlbWriter.Prim {
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val uv = ArrayList<Float>()
        val idx = ArrayList<Int>(); val joints = ArrayList<Int>(); val weights = ArrayList<Float>()
        for (p in parts) {
            val base = pos.size / 3
            val m = p.mesh; val s = m.stride; val t = p.transform
            val nm = M4.normalMatrix(t)
            for (v in 0 until m.vertexCount) {
                val x = m.vertices[v * s]; val y = m.vertices[v * s + 1]; val z = m.vertices[v * s + 2]
                val w = M4.transformPoint(t, x, y, z)
                pos += w[0]; pos += w[1]; pos += w[2]
                val nx = m.vertices[v * s + 3]; val ny = m.vertices[v * s + 4]; val nz = m.vertices[v * s + 5]
                var ox = nm[0] * nx + nm[3] * ny + nm[6] * nz; var oy = nm[1] * nx + nm[4] * ny + nm[7] * nz; var oz = nm[2] * nx + nm[5] * ny + nm[8] * nz
                val l = kotlin.math.sqrt(ox * ox + oy * oy + oz * oz).coerceAtLeast(1e-6f); ox /= l; oy /= l; oz /= l
                nor += ox; nor += oy; nor += oz
                uv += m.vertices[v * s + 6]; uv += m.vertices[v * s + 7]
                joints += p.joint; joints += 0; joints += 0; joints += 0
                weights += 1f; weights += 0f; weights += 0f; weights += 0f
            }
            m.indices.forEach { idx += base + it }
        }
        return GlbWriter.Prim(pos.toFloatArray(), nor.toFloatArray(), uv.toFloatArray(), idx.toIntArray(), joints.toIntArray(), weights.toFloatArray(), mat.color, mat.metallic, mat.roughness, mat.name)
    }

    private fun at(x: Float, y: Float, z: Float, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f, rx: Float = 0f, ry: Float = 0f, rz: Float = 0f) =
        M4.trs(floatArrayOf(x, y, z), Quat.fromEulerDeg(rx, ry, rz), floatArrayOf(sx, sy, sz))

    /** Segmento entre dos huesos (cápsula vertical, los miembros cuelgan en reposo). */
    private fun limb(from: Int, to: Int, r: Float, mat: Mat, offset: Float = 0f): Part {
        val a = restGlobal[from]; val b = restGlobal[to]
        val len = kotlin.math.abs(a[1] - b[1])
        val m = Shapes.capsule(r, (len - offset).coerceAtLeast(0.01f), 16, 4)
        return Part(m, at(a[0], (a[1] + b[1]) / 2, a[2]), from, mat)
    }

    private fun person(): List<Part> {
        val skin = Mat("piel", floatArrayOf(0.86f, 0.62f, 0.48f, 1f), 0f, 0.6f)
        val shirt = Mat("camiseta", floatArrayOf(0.16f, 0.42f, 0.86f, 1f), 0f, 0.75f)
        val pants = Mat("pantalon", floatArrayOf(0.15f, 0.17f, 0.24f, 1f), 0f, 0.8f)
        val shoes = Mat("zapatos", floatArrayOf(0.95f, 0.95f, 0.95f, 1f), 0f, 0.5f)
        val hair = Mat("pelo", floatArrayOf(0.18f, 0.1f, 0.06f, 1f), 0f, 0.7f)
        val eye = Mat("ojos", floatArrayOf(0.04f, 0.04f, 0.05f, 1f), 0f, 0.2f)
        val g = restGlobal
        val parts = arrayListOf(
            Part(Shapes.roundedBox(0.34f, 0.3f, 0.2f, 0.08f, 3), at(0f, g[SPINE][1] + 0.05f, 0f), SPINE, shirt),
            Part(Shapes.roundedBox(0.4f, 0.28f, 0.22f, 0.1f, 3), at(0f, g[CHEST][1] + 0.08f, 0f), CHEST, shirt),
            Part(Shapes.roundedBox(0.32f, 0.16f, 0.2f, 0.07f, 3), at(0f, g[HIPS][1] - 0.02f, 0f), HIPS, pants),
            Part(Shapes.cylinder(0.05f, 0.055f, 0.12f, 14), at(0f, g[NECK][1] + 0.03f, 0f), NECK, skin),
            Part(Shapes.sphere(0.12f, 28, 18), at(0f, g[HEAD][1] + 0.1f, 0.0f, 1f, 1.12f, 1.02f), HEAD, skin),
            Part(Shapes.sphere(0.128f, 28, 18), at(0f, g[HEAD][1] + 0.135f, -0.012f, 1.02f, 0.95f, 1.04f), HEAD, hair),
            Part(Shapes.sphere(0.017f, 10, 8), at(0.042f, g[HEAD][1] + 0.115f, 0.112f), HEAD, eye),
            Part(Shapes.sphere(0.017f, 10, 8), at(-0.042f, g[HEAD][1] + 0.115f, 0.112f), HEAD, eye),
            Part(Shapes.sphere(0.022f, 10, 8), at(0f, g[HEAD][1] + 0.08f, 0.125f), HEAD, skin),
        )
        for ((u, l, h, side) in listOf(listOf(UARM_L, LARM_L, HAND_L, 1), listOf(UARM_R, LARM_R, HAND_R, -1))) {
            parts += limb(u, l, 0.058f, shirt)
            parts += limb(l, h, 0.048f, skin)
            parts += Part(Shapes.sphere(0.055f, 14, 10), at(g[h][0], g[h][1] - 0.05f, g[h][2], 0.8f, 1.1f, 0.6f), h, skin)
            parts += Part(Shapes.sphere(0.07f, 14, 10), at(g[u][0], g[u][1], g[u][2]), u, shirt)
            check(side != 0)
        }
        for ((u, l, f) in listOf(listOf(ULEG_L, LLEG_L, FOOT_L), listOf(ULEG_R, LLEG_R, FOOT_R))) {
            parts += limb(u, l, 0.075f, pants)
            parts += limb(l, f, 0.06f, pants)
            parts += Part(Shapes.roundedBox(0.11f, 0.08f, 0.24f, 0.035f, 2), at(g[f][0], g[f][1] - 0.025f, g[f][2] + 0.05f), f, shoes)
        }
        return parts
    }

    private fun robot(): List<Part> {
        val body = Mat("metal", floatArrayOf(0.78f, 0.8f, 0.84f, 1f), 0.85f, 0.3f)
        val dark = Mat("articulaciones", floatArrayOf(0.12f, 0.13f, 0.16f, 1f), 0.6f, 0.45f)
        val accent = Mat("acento", floatArrayOf(1f, 0.45f, 0.1f, 1f), 0.2f, 0.4f)
        val glow = Mat("luz", floatArrayOf(0.3f, 0.95f, 1f, 1f), 0f, 0.1f)
        val g = restGlobal
        val parts = arrayListOf(
            Part(Shapes.roundedBox(0.44f, 0.36f, 0.26f, 0.06f, 3), at(0f, g[CHEST][1] + 0.06f, 0f), CHEST, body),
            Part(Shapes.roundedBox(0.18f, 0.1f, 0.03f, 0.02f, 2), at(0f, g[CHEST][1] + 0.08f, 0.13f), CHEST, glow),
            Part(Shapes.cylinder(0.1f, 0.12f, 0.22f, 20), at(0f, g[SPINE][1] + 0.02f, 0f), SPINE, dark),
            Part(Shapes.roundedBox(0.34f, 0.14f, 0.22f, 0.05f, 3), at(0f, g[HIPS][1] - 0.02f, 0f), HIPS, body),
            Part(Shapes.cylinder(0.045f, 0.045f, 0.12f, 12), at(0f, g[NECK][1] + 0.03f, 0f), NECK, dark),
            Part(Shapes.roundedBox(0.28f, 0.22f, 0.24f, 0.06f, 3), at(0f, g[HEAD][1] + 0.1f, 0f), HEAD, body),
            Part(Shapes.roundedBox(0.22f, 0.07f, 0.02f, 0.02f, 2), at(0f, g[HEAD][1] + 0.11f, 0.12f), HEAD, glow),
            Part(Shapes.cylinder(0.008f, 0.008f, 0.14f, 6), at(0.08f, g[HEAD][1] + 0.27f, 0f), HEAD, dark),
            Part(Shapes.sphere(0.025f, 12, 8), at(0.08f, g[HEAD][1] + 0.35f, 0f), HEAD, accent),
        )
        for ((u, l, h) in listOf(listOf(UARM_L, LARM_L, HAND_L), listOf(UARM_R, LARM_R, HAND_R))) {
            parts += Part(Shapes.sphere(0.075f, 16, 10), at(g[u][0], g[u][1], g[u][2]), u, accent)
            parts += limb(u, l, 0.05f, body)
            parts += Part(Shapes.sphere(0.055f, 14, 10), at(g[l][0], g[l][1], g[l][2]), l, dark)
            parts += limb(l, h, 0.045f, body)
            parts += Part(Shapes.roundedBox(0.08f, 0.1f, 0.06f, 0.02f, 2), at(g[h][0], g[h][1] - 0.05f, g[h][2]), h, dark)
        }
        for ((u, l, f) in listOf(listOf(ULEG_L, LLEG_L, FOOT_L), listOf(ULEG_R, LLEG_R, FOOT_R))) {
            parts += limb(u, l, 0.065f, body)
            parts += Part(Shapes.sphere(0.068f, 14, 10), at(g[l][0], g[l][1], g[l][2]), l, dark)
            parts += limb(l, f, 0.058f, body)
            parts += Part(Shapes.roundedBox(0.13f, 0.08f, 0.26f, 0.03f, 2), at(g[f][0], g[f][1] - 0.025f, g[f][2] + 0.04f), f, accent)
        }
        return parts
    }

    private fun skeleton(): List<Part> {
        val bone = Mat("hueso", floatArrayOf(0.93f, 0.9f, 0.8f, 1f), 0f, 0.55f)
        val socket = Mat("cuencas", floatArrayOf(0.05f, 0.04f, 0.04f, 1f), 0f, 0.9f)
        val g = restGlobal
        val parts = arrayListOf(
            // cráneo y mandíbula
            Part(Shapes.sphere(0.115f, 28, 18), at(0f, g[HEAD][1] + 0.13f, 0f, 1f, 1.05f, 1.1f), HEAD, bone),
            Part(Shapes.roundedBox(0.13f, 0.06f, 0.1f, 0.025f, 2), at(0f, g[HEAD][1] + 0.03f, 0.05f), HEAD, bone),
            Part(Shapes.sphere(0.032f, 12, 8), at(0.045f, g[HEAD][1] + 0.13f, 0.1f), HEAD, socket),
            Part(Shapes.sphere(0.032f, 12, 8), at(-0.045f, g[HEAD][1] + 0.13f, 0.1f), HEAD, socket),
            Part(Shapes.cylinder(0f, 0.018f, 0.04f, 8), at(0f, g[HEAD][1] + 0.08f, 0.118f, rx = 180f), HEAD, socket),
            // pelvis
            Part(Shapes.torus(0.12f, 0.035f, 24, 10), at(0f, g[HIPS][1] - 0.02f, 0f, 1.1f, 1f, 0.75f, rx = 70f), HIPS, bone),
        )
        // columna: vértebras
        for (i in 0 until 5) parts += Part(Shapes.cylinder(0.03f, 0.03f, 0.035f, 10), at(0f, g[HIPS][1] + 0.03f + i * 0.045f, -0.03f), if (i < 3) HIPS else SPINE, bone)
        for (i in 0 until 6) parts += Part(Shapes.cylinder(0.028f, 0.028f, 0.03f, 10), at(0f, g[SPINE][1] + 0.08f + i * 0.04f, -0.05f), if (i < 2) SPINE else CHEST, bone)
        for (i in 0 until 3) parts += Part(Shapes.cylinder(0.022f, 0.022f, 0.03f, 10), at(0f, g[NECK][1] + i * 0.04f, -0.02f), NECK, bone)
        // costillas
        for (i in 0 until 6) {
            val y = g[CHEST][1] + 0.2f - i * 0.045f
            val w = 0.15f - kotlin.math.abs(i - 2f) * 0.01f
            parts += Part(Shapes.torus(w, 0.012f, 28, 8), at(0f, y, 0.01f, 1f, 1f, 0.7f, rx = 8f + i * 3f), CHEST, bone)
        }
        // esternón y clavículas
        parts += Part(Shapes.roundedBox(0.04f, 0.2f, 0.02f, 0.008f, 2), at(0f, g[CHEST][1] + 0.1f, 0.115f), CHEST, bone)
        parts += Part(Shapes.capsule(0.015f, 0.18f, 8, 3), at(0.09f, g[CHEST][1] + 0.16f, 0.06f, rz = 80f), CHEST, bone)
        parts += Part(Shapes.capsule(0.015f, 0.18f, 8, 3), at(-0.09f, g[CHEST][1] + 0.16f, 0.06f, rz = -80f), CHEST, bone)
        for ((u, l, h) in listOf(listOf(UARM_L, LARM_L, HAND_L), listOf(UARM_R, LARM_R, HAND_R))) {
            parts += Part(Shapes.sphere(0.04f, 12, 8), at(g[u][0], g[u][1], g[u][2]), u, bone)
            parts += limb(u, l, 0.022f, bone)
            parts += Part(Shapes.sphere(0.03f, 12, 8), at(g[l][0], g[l][1], g[l][2]), l, bone)
            parts += limb(l, h, 0.018f, bone)
            for (k in -1..1) parts += Part(Shapes.capsule(0.009f, 0.08f, 6, 2), at(g[h][0] + k * 0.018f, g[h][1] - 0.06f, g[h][2]), h, bone)
        }
        for ((u, l, f) in listOf(listOf(ULEG_L, LLEG_L, FOOT_L), listOf(ULEG_R, LLEG_R, FOOT_R))) {
            parts += Part(Shapes.sphere(0.042f, 12, 8), at(g[u][0], g[u][1], g[u][2]), u, bone)
            parts += limb(u, l, 0.028f, bone)
            parts += Part(Shapes.sphere(0.036f, 12, 8), at(g[l][0], g[l][1], g[l][2]), l, bone)
            parts += limb(l, f, 0.022f, bone)
            parts += Part(Shapes.roundedBox(0.08f, 0.04f, 0.2f, 0.015f, 2), at(g[f][0], g[f][1] - 0.03f, g[f][2] + 0.05f), f, bone)
        }
        return parts
    }

    // ---------------------------------------------------------------- animaciones

    private fun q(x: Float, y: Float, z: Float) = Quat.fromEulerDeg(x, y, z)

    /** Pista de rotación muestreada a 30 Hz a partir de una función de tiempo → euler (grados). */
    private fun rotTrack(joint: Int, duration: Float, f: (Float) -> FloatArray): GlbWriter.Channel {
        val n = (duration * 30).toInt()
        val times = FloatArray(n + 1) { it * duration / n }
        val values = FloatArray((n + 1) * 4)
        times.forEachIndexed { i, t -> val e = f(t); q(e[0], e[1], e[2]).copyInto(values, i * 4) }
        return GlbWriter.Channel(joint, "rotation", times, values)
    }

    private fun posTrack(joint: Int, duration: Float, f: (Float) -> FloatArray): GlbWriter.Channel {
        val n = (duration * 30).toInt()
        val times = FloatArray(n + 1) { it * duration / n }
        val values = FloatArray((n + 1) * 3)
        times.forEachIndexed { i, t -> f(t).copyInto(values, i * 3) }
        return GlbWriter.Channel(joint, "translation", times, values)
    }

    private fun s(t: Float, period: Float, phase: Float = 0f) = sin(2 * PI * (t / period + phase)).toFloat()

    private fun clips(kind: String): List<GlbWriter.Anim> {
        val heavy = if (kind == "robot") 0.7f else 1f
        val hips = LOCAL[HIPS]
        val idle = 2f
        val walk = 1f
        val wave = 1.2f
        val talk = 2f
        val celebrate = 1f
        return listOf(
            GlbWriter.Anim("idle", listOf(
                posTrack(HIPS, idle) { t -> floatArrayOf(hips[0], hips[1] - 0.008f * (1 + s(t, idle)) , hips[2]) },
                rotTrack(CHEST, idle) { t -> floatArrayOf(2.5f * s(t, idle), 0f, 0f) },
                rotTrack(HEAD, idle) { t -> floatArrayOf(2f * s(t, idle, 0.25f), 6f * s(t, idle * 2), 0f) },
                rotTrack(UARM_L, idle) { t -> floatArrayOf(0f, 0f, 6f + 2f * s(t, idle)) },
                rotTrack(UARM_R, idle) { t -> floatArrayOf(0f, 0f, -6f - 2f * s(t, idle)) },
                rotTrack(LARM_L, idle) { _ -> floatArrayOf(-8f, 0f, 0f) },
                rotTrack(LARM_R, idle) { _ -> floatArrayOf(-8f, 0f, 0f) },
            )),
            GlbWriter.Anim("walk", listOf(
                posTrack(HIPS, walk) { t -> floatArrayOf(hips[0], hips[1] - 0.03f + 0.03f * kotlin.math.abs(s(t, walk)), hips[2]) },
                rotTrack(HIPS, walk) { t -> floatArrayOf(0f, 6f * s(t, walk), 0f) },
                rotTrack(CHEST, walk) { t -> floatArrayOf(4f, -9f * s(t, walk), 0f) },
                rotTrack(HEAD, walk) { t -> floatArrayOf(-3f, 3f * s(t, walk), 0f) },
                rotTrack(ULEG_L, walk) { t -> floatArrayOf(-28f * s(t, walk) * heavy, 0f, 0f) },
                rotTrack(ULEG_R, walk) { t -> floatArrayOf(28f * s(t, walk) * heavy, 0f, 0f) },
                rotTrack(LLEG_L, walk) { t -> floatArrayOf(maxOf(0f, 45f * s(t, walk, 0.25f)) * heavy, 0f, 0f) },
                rotTrack(LLEG_R, walk) { t -> floatArrayOf(maxOf(0f, 45f * s(t, walk, 0.75f)) * heavy, 0f, 0f) },
                rotTrack(FOOT_L, walk) { t -> floatArrayOf(-10f * s(t, walk, 0.1f), 0f, 0f) },
                rotTrack(FOOT_R, walk) { t -> floatArrayOf(10f * s(t, walk, 0.1f), 0f, 0f) },
                rotTrack(UARM_L, walk) { t -> floatArrayOf(24f * s(t, walk) * heavy, 0f, 7f) },
                rotTrack(UARM_R, walk) { t -> floatArrayOf(-24f * s(t, walk) * heavy, 0f, -7f) },
                rotTrack(LARM_L, walk) { t -> floatArrayOf(-20f - 10f * s(t, walk), 0f, 0f) },
                rotTrack(LARM_R, walk) { t -> floatArrayOf(-20f + 10f * s(t, walk), 0f, 0f) },
            )),
            GlbWriter.Anim("wave", listOf(
                posTrack(HIPS, wave) { t -> floatArrayOf(hips[0], hips[1] - 0.005f * (1 + s(t, wave)), hips[2]) },
                rotTrack(UARM_R, wave) { _ -> floatArrayOf(0f, 0f, -150f) },
                rotTrack(LARM_R, wave) { t -> floatArrayOf(0f, 0f, 25f * s(t, wave / 2)) },
                rotTrack(HAND_R, wave) { t -> floatArrayOf(0f, 0f, 10f * s(t, wave / 2, 0.2f)) },
                rotTrack(UARM_L, wave) { _ -> floatArrayOf(0f, 0f, 6f) },
                rotTrack(HEAD, wave) { t -> floatArrayOf(0f, 0f, 6f * s(t, wave)) },
                rotTrack(CHEST, wave) { t -> floatArrayOf(0f, 0f, 2f * s(t, wave)) },
            )),
            GlbWriter.Anim("talk", listOf(
                rotTrack(HEAD, talk) { t -> floatArrayOf(5f * s(t, talk / 4), 8f * s(t, talk), 0f) },
                rotTrack(CHEST, talk) { t -> floatArrayOf(2f * s(t, talk / 2), 5f * s(t, talk), 0f) },
                rotTrack(UARM_L, talk) { t -> floatArrayOf(-25f - 10f * s(t, talk / 2), 0f, 12f) },
                rotTrack(LARM_L, talk) { t -> floatArrayOf(-55f + 15f * s(t, talk / 2, 0.3f), 0f, 0f) },
                rotTrack(UARM_R, talk) { t -> floatArrayOf(-15f + 10f * s(t, talk, 0.5f), 0f, -10f) },
                rotTrack(LARM_R, talk) { t -> floatArrayOf(-45f + 20f * s(t, talk / 2, 0.6f), 0f, 0f) },
            )),
            GlbWriter.Anim("celebrate", listOf(
                posTrack(HIPS, celebrate) { t -> floatArrayOf(hips[0], hips[1] + 0.12f * maxOf(0f, s(t, celebrate)), hips[2]) },
                rotTrack(UARM_L, celebrate) { t -> floatArrayOf(0f, 0f, 155f + 10f * s(t, celebrate)) },
                rotTrack(UARM_R, celebrate) { t -> floatArrayOf(0f, 0f, -155f - 10f * s(t, celebrate)) },
                rotTrack(LARM_L, celebrate) { t -> floatArrayOf(0f, 0f, 10f * s(t, celebrate)) },
                rotTrack(LARM_R, celebrate) { t -> floatArrayOf(0f, 0f, -10f * s(t, celebrate)) },
                rotTrack(ULEG_L, celebrate) { t -> floatArrayOf(-20f * maxOf(0f, -s(t, celebrate)), 0f, 0f) },
                rotTrack(ULEG_R, celebrate) { t -> floatArrayOf(-20f * maxOf(0f, -s(t, celebrate)), 0f, 0f) },
                rotTrack(LLEG_L, celebrate) { t -> floatArrayOf(40f * maxOf(0f, -s(t, celebrate)), 0f, 0f) },
                rotTrack(LLEG_R, celebrate) { t -> floatArrayOf(40f * maxOf(0f, -s(t, celebrate)), 0f, 0f) },
                rotTrack(HEAD, celebrate) { t -> floatArrayOf(-10f + 5f * s(t, celebrate), 0f, 0f) },
            )),
        )
    }
}
