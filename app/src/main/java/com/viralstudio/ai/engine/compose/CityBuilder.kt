package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.engine.project.GeometrySpec
import com.viralstudio.ai.engine.project.InstanceSpec
import com.viralstudio.ai.engine.project.MaterialSpec
import com.viralstudio.ai.engine.project.NodeSpec
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Barrio procedural alrededor de las carreteras de una composición: aceras con bordillo,
 * manzanas con edificios de varios tipos, árboles, farolas, bancos, papeleras, semáforos,
 * pasos de peatones y señales en los cruces, y aparcamientos. Todo determinista (semilla) y
 * con geometrías compartidas e instanciado para que el coste sea bajo.
 */
@Serializable
data class CitySpec(
    /** moderna | calida | noche (paleta de fachadas, toldos y ventanas). Por defecto, según el mundo. */
    val style: String? = null,
    /** Ancho de la acera (m). */
    val sidewalk: Float = 3.6f,
    /** Sólo se construye dentro de este radio (m) alrededor de [center] (por defecto, el centro de las vías). */
    val radius: Float = 110f,
    val center: List<Float>? = null,
    /** 0.5–1.5: altura media de los edificios. */
    val density: Float = 1f,
    val buildings: Boolean = true,
    val trees: Boolean = true,
    val lamps: Boolean = true,
    val furniture: Boolean = true,
    val crossings: Boolean = true,
    val signs: Boolean = true,
    val parking: Boolean = true,
    val seed: Long = 11,
)

object CityBuilder {
    val STYLES = listOf("moderna", "calida", "noche")

    class Result(val nodes: List<NodeSpec>, val obstacles: List<FloatArray>, val summary: Map<String, Int>)

    private class Palette(val facades: List<String>, val awnings: List<String>, val windows: String, val windowGlow: Float, val sidewalk: String, val curb: String, val crown: String)

    private fun palette(style: String) = when (style) {
        "calida" -> Palette(listOf("#e0c9a6", "#d3a57c", "#c98b6b", "#efe2c8", "#b98f6e", "#d9b99b", "#c7b49b"), listOf("#8f3b2e", "#2f5f4f", "#c98a2e", "#3d4f7a"), "#ffd9a0", 0.12f, "#cfc6b6", "#a89d8c", "#5f8a4a")
        "noche" -> Palette(listOf("#4a4f58", "#3a3f48", "#545a63", "#5d5650", "#40464f"), listOf("#8f3b2e", "#2f5f6f", "#a07a2e"), "#ffcf8a", 1.1f, "#5a5c60", "#45474b", "#2f4a33")
        else -> Palette(listOf("#d8d2c6", "#c2c8cc", "#b9a991", "#e3ded3", "#9ea7ad", "#c9b8a2", "#a9b4a6", "#d6c7b4"), listOf("#c8463b", "#2f6b8f", "#d8a23a", "#4f7a5a"), "#ffe2b0", 0.14f, "#cdcac3", "#a8a59e", "#5c8a4e")
    }

    private class Seg(val road: Int, val ax: Float, val az: Float, val bx: Float, val bz: Float, val hw: Float, val lanes: Int) {
        val len = hypot(bx - ax, bz - az)
        val dx = (bx - ax) / len; val dz = (bz - az) / len
        /** Normal a la derecha del sentido a→b. */
        val nx = -dz; val nz = dx
        val yaw = Math.toDegrees(atan2(dx, dz).toDouble()).toFloat()
        fun dist(x: Float, z: Float): Float {
            val u = (((x - ax) * dx + (z - az) * dz)).coerceIn(0f, len)
            return hypot(x - (ax + dx * u), z - (az + dz * u))
        }
    }

    private fun box(w: Float, h: Float, d: Float, r: Float = 0f) =
        if (r > 0f) GeometrySpec("roundedBox", width = w, height = h, depth = d, cornerRadius = r) else GeometrySpec("box", width = w, height = h, depth = d)

    private fun mat(color: String, rough: Float = 0.8f, metal: Float = 0f, emissive: String? = null, ei: Float = 0f) =
        MaterialSpec(color = color, roughness = rough, metallic = metal, emissive = emissive, emissiveIntensity = ei)

    private fun node(id: String, x: Float, y: Float, z: Float, yaw: Float, g: GeometrySpec, m: MaterialSpec, shadow: Boolean = true, inst: InstanceSpec? = null) =
        NodeSpec(id = id, position = listOf(x, y, z), rotation = listOf(0f, yaw, 0f), geometry = g, material = m, castShadow = shadow, instances = inst)

    /** Rota (x, z) locales por la guiñada [yaw] (grados), como hace el motor. */
    private fun rot(x: Float, z: Float, yaw: Float): Pair<Float, Float> {
        val r = Math.toRadians(yaw.toDouble())
        return (x * cos(r) + z * sin(r)).toFloat() to (-x * sin(r) + z * cos(r)).toFloat()
    }

    /** [reserved]: huellas (x0, z0, x1, z1) de objetos ya colocados por la composición; ninguna manzana las invade. */
    fun build(spec: CitySpec, roads: List<RoadSpec>, paths: Map<String, PathSpec>, world: String, reserved: List<FloatArray> = emptyList()): Result {
        val style = spec.style ?: if (world == "ciudad_noche") "noche" else "moderna"
        val pal = palette(style)
        val rnd = SeededRandom(spec.seed)
        val segs = ArrayList<Seg>()
        roads.forEachIndexed { ri, r ->
            val p = paths[r.path] ?: return@forEachIndexed
            val pts = if (p.closed) p.points + listOf(p.points.first()) else p.points
            for (i in 0 until pts.size - 1) {
                val a = pts[i]; val b = pts[i + 1]
                if (hypot(b[0] - a[0], b[2] - a[2]) > 0.5f) segs += Seg(ri, a[0], a[2], b[0], b[2], r.width / 2f, r.lanes)
            }
        }
        if (segs.isEmpty()) return Result(emptyList(), emptyList(), emptyMap())
        val cx = spec.center?.getOrNull(0) ?: segs.map { (it.ax + it.bx) / 2f }.average().toFloat()
        val cz = spec.center?.getOrNull(2) ?: segs.map { (it.az + it.bz) / 2f }.average().toFloat()
        val sw = spec.sidewalk
        val out = ArrayList<NodeSpec>()
        val obstacles = ArrayList<FloatArray>()
        val counts = linkedMapOf("aceras" to 0, "edificios" to 0, "arboles" to 0, "farolas" to 0, "bancos" to 0, "semaforos" to 0, "pasos" to 0, "senales" to 0, "aparcamientos" to 0)
        fun inside(x: Float, z: Float) = hypot(x - cx, z - cz) <= spec.radius
        /** Distancia al borde del asfalto más cercano (negativa dentro de una vía). */
        fun roadGap(x: Float, z: Float, except: Seg? = null) = segs.filter { it !== except || true }.minOf { it.dist(x, z) - it.hw }
        fun otherRoadGap(x: Float, z: Float, s: Seg) = segs.filter { it.road != s.road }.minOfOrNull { it.dist(x, z) - it.hw } ?: Float.MAX_VALUE

        val sidewalkMat = mat(pal.sidewalk, rough = 0.95f)
        val curbMat = mat(pal.curb, rough = 0.9f)

        // 1) Aceras: tramos continuos a ambos lados, cortados donde cruza otra vía.
        class Run(val s: Seg, val side: Float, val t0: Float, val t1: Float)
        val runs = ArrayList<Run>()
        segs.forEachIndexed { si, s ->
            for (side in listOf(-1f, 1f)) {
                val off = s.hw + sw / 2f
                var start = -1f
                var t = 0f
                val step = 0.5f
                while (t <= s.len + 1e-3f) {
                    val x = s.ax + s.dx * t + s.nx * off * side; val z = s.az + s.dz * t + s.nz * off * side
                    val ok = otherRoadGap(x, z, s) > sw * 0.5f && inside(x, z)
                    if (ok && start < 0f) start = t
                    if ((!ok || t + step > s.len + 1e-3f) && start >= 0f) {
                        val end = if (ok) s.len else t - step
                        if (end - start >= 3f) runs += Run(s, side, start, end)
                        start = -1f
                    }
                    t += step
                }
            }
        }
        runs.forEachIndexed { k, r ->
            val s = r.s; val len = r.t1 - r.t0; val mid = (r.t0 + r.t1) / 2f
            val off = s.hw + sw / 2f
            val x = s.ax + s.dx * mid + s.nx * off * r.side; val z = s.az + s.dz * mid + s.nz * off * r.side
            val y = 0.07f + s.road * 0.003f
            out += node("acera$k", x, y, z, s.yaw, box(sw, 0.14f + s.road * 0.006f, len), sidewalkMat, shadow = false)
            val cxb = s.ax + s.dx * mid + s.nx * (s.hw + 0.12f) * r.side; val czb = s.az + s.dz * mid + s.nz * (s.hw + 0.12f) * r.side
            out += node("bordillo$k", cxb, 0.09f + s.road * 0.003f, czb, s.yaw, box(0.26f, 0.18f, len), curbMat, shadow = false)
            counts["aceras"] = counts.getValue("aceras") + 1
        }

        // Elementos repetidos a lo largo de un tramo: UN nodo instanciado por pieza.
        fun along(id: String, r: Run, first: Float, step: Float, offset: Float, y: Float, g: GeometrySpec, m: MaterialSpec, faceRoad: Boolean, shadow: Boolean = true, lift: Float = 0f): Int {
            val s = r.s
            val count = floor((r.t1 - r.t0 - first - 1f) / step).toInt() + 1
            if (count <= 0 || r.t0 + first > r.t1 - 1f) return 0
            val t = r.t0 + first
            val off = s.hw + offset
            val x = s.ax + s.dx * t + s.nx * off * r.side; val z = s.az + s.dz * t + s.nz * off * r.side
            // Orientación: +Z local hacia la calzada (faceRoad) o a lo largo de la vía.
            val yaw = if (faceRoad) Math.toDegrees(atan2(-s.nx * r.side, -s.nz * r.side).toDouble()).toFloat() else s.yaw
            val (lx, lz) = rot(1f, 0f, yaw)
            val (fx, fz) = rot(0f, 1f, yaw)
            // Paso de la pila en ejes locales: la dirección de la vía expresada en local.
            val sx = (s.dx * lx + s.dz * lz) * step; val sz = (s.dx * fx + s.dz * fz) * step
            out += node(id, x, y + lift, z, yaw, g, m, shadow, InstanceSpec(count = count, distribution = "pila", size = listOf(sx, 0f, sz)))
            return count
        }

        val trunk = mat("#5b4636", rough = 0.9f)
        val crown = mat(pal.crown, rough = 0.85f)
        val crown2 = mat("#4c7a43", rough = 0.85f)
        val metal = mat("#30343a", rough = 0.45f, metal = 0.6f)
        val lampLight = mat("#fff1c4", emissive = "#ffd890", ei = if (style == "noche") 3f else 0.6f)
        runs.forEachIndexed { k, r ->
            val y = 0.14f + r.s.road * 0.006f
            if (spec.trees) {
                val n1 = along("arbol$k-t", r, 4f, 11f, sw * 0.74f, y + 1.4f, GeometrySpec("cylinder", radius = 0.13f, height = 2.8f, segments = 8), trunk, false)
                along("arbol$k-c", r, 4f, 11f, sw * 0.74f, y + 3.6f, GeometrySpec("sphere", radius = 1.2f, segments = 12, rings = 8), if (k % 2 == 0) crown else crown2, false)
                along("arbol$k-c2", r, 4f, 11f, sw * 0.74f, y + 4.5f, GeometrySpec("sphere", radius = 0.8f, segments = 10, rings = 6), if (k % 2 == 0) crown else crown2, false)
                counts["arboles"] = counts.getValue("arboles") + n1
                // Las copas son obstáculos para la cámara (que no quede un árbol delante del sujeto).
                val s = r.s
                for (i in 0 until n1) {
                    val t = r.t0 + 4f + i * 11f
                    val off = s.hw + sw * 0.74f
                    val x = s.ax + s.dx * t + s.nx * off * r.side; val z = s.az + s.dz * t + s.nz * off * r.side
                    obstacles += floatArrayOf(x - 1.2f, y + 2.4f, z - 1.2f, x + 1.2f, y + 5.3f, z + 1.2f)
                }
            }
            if (spec.lamps) {
                val n2 = along("farola$k-p", r, 9f, 22f, 0.55f, y + 3.2f, GeometrySpec("cylinder", radius = 0.07f, height = 6.4f, segments = 8), metal, true)
                along("farola$k-b", r, 9f, 22f, 0.55f, y + 6.3f, box(0.1f, 0.1f, 1.5f), metal, true, lift = 0f).also { }
                counts["farolas"] = counts.getValue("farolas") + n2
                // brazo y lámpara desplazados hacia la calzada (+Z local)
                val last = out.removeAt(out.size - 1)
                out += last.copy(position = listOf(last.position[0] - r.s.nx * r.side * 0.7f, last.position[1], last.position[2] - r.s.nz * r.side * 0.7f))
                val lamp = last.copy(id = "farola$k-l", position = listOf(last.position[0] - r.s.nx * r.side * 1.35f, last.position[1] - 0.08f, last.position[2] - r.s.nz * r.side * 1.35f),
                    geometry = box(0.42f, 0.12f, 0.6f, 0.04f), material = lampLight, castShadow = false)
                out += lamp
            }
            if (spec.furniture && r.t1 - r.t0 > 16f) {
                val t = (r.t0 + r.t1) / 2f + 2.5f
                val s = r.s
                val off = s.hw + sw * 0.78f
                val bx = s.ax + s.dx * t + s.nx * off * r.side; val bz = s.az + s.dz * t + s.nz * off * r.side
                val yaw = Math.toDegrees(atan2(-s.nx * r.side, -s.nz * r.side).toDouble()).toFloat()
                val wood = mat("#8a6242", rough = 0.8f)
                val (bkx, bkz) = rot(0f, -0.25f, yaw)
                out += node("banco$k-a", bx, y + 0.45f, bz, yaw, box(1.8f, 0.08f, 0.5f, 0.02f), wood)
                out += node("banco$k-r", bx + bkx, y + 0.75f, bz + bkz, yaw, box(1.8f, 0.45f, 0.06f, 0.02f), wood)
                out += node("banco$k-p", bx, y + 0.22f, bz, yaw, box(1.6f, 0.44f, 0.36f), metal, shadow = false)
                val (px, pz) = rot(1.6f, 0f, yaw)
                out += node("papelera$k", bx + px, y + 0.45f, bz + pz, 0f, GeometrySpec("cylinder", radius = 0.25f, height = 0.9f, segments = 12), mat("#3c5a48", rough = 0.6f))
                counts["bancos"] = counts.getValue("bancos") + 1
            }
        }

        // 2) Cruces: pasos de peatones, semáforos y señales.
        val crossings = ArrayList<Triple<Float, Float, Pair<Seg, Seg>>>()
        for (i in segs.indices) for (j in i + 1 until segs.size) {
            val a = segs[i]; val b = segs[j]
            if (a.road == b.road) continue
            val den = a.dx * b.dz - a.dz * b.dx
            if (abs(den) < 1e-3f) continue
            val ta = ((b.ax - a.ax) * b.dz - (b.az - a.az) * b.dx) / den
            val tb = ((b.ax - a.ax) * a.dz - (b.az - a.az) * a.dx) / den
            if (ta < -0.5f || ta > a.len + 0.5f || tb < -0.5f || tb > b.len + 0.5f) continue
            val px = a.ax + a.dx * ta; val pz = a.az + a.dz * ta
            if (inside(px, pz)) crossings += Triple(px, pz, a to b)
        }
        val zebra = mat("#efede6", rough = 0.7f, emissive = "#efede6", ei = 0.05f)
        crossings.forEachIndexed { k, (px, pz, pair) ->
            val (a, b) = pair
            if (spec.crossings) for ((road, other) in listOf(a to b, b to a)) {
                for (dir in listOf(-1f, 1f)) {
                    val d = other.hw + 2.2f
                    val x = px + road.dx * d * dir; val z = pz + road.dz * d * dir
                    // Sólo si la vía continúa por ese lado del cruce.
                    if (road.dist(x, z) > 0.2f) continue
                    val count = max(2, floor(road.hw * 2f / 1.1f).toInt())
                    val (lx, lz) = rot(1f, 0f, road.yaw)
                    val x0 = x - lx * (count - 1) * 1.1f / 2f; val z0 = z - lz * (count - 1) * 1.1f / 2f
                    out += node("paso$k-${road.road}${if (dir < 0) "a" else "b"}", x0, 0.03f, z0, road.yaw, box(0.55f, 0.012f, 2.8f), zebra, false,
                        InstanceSpec(count = count, distribution = "pila", size = listOf(1.1f, 0f, 0f)))
                    counts["pasos"] = counts.getValue("pasos") + 1
                }
            }
            // Semáforos en dos esquinas opuestas, mirando a la vía principal.
            val main = if (a.lanes >= b.lanes) a else b; val minor = if (main === a) b else a
            if (spec.signs || spec.crossings) {
                for (sgn in listOf(-1f, 1f)) {
                    val x = px + main.dx * (minor.hw + 1.4f) * sgn + main.nx * (main.hw + 0.9f) * sgn
                    val z = pz + main.dz * (minor.hw + 1.4f) * sgn + main.nz * (main.hw + 0.9f) * sgn
                    if (roadGap(x, z) < 0.3f) continue
                    val yaw = Math.toDegrees(atan2(-main.dx * sgn, -main.dz * sgn).toDouble()).toFloat() + 180f
                    val tl = Archetypes.build("semaforo", "semaforo$k$sgn", EntitySpec("semaforo$k$sgn", "proc:semaforo"))
                    out += NodeSpec(id = "semaforo$k${if (sgn < 0) "a" else "b"}", position = listOf(x, 0.14f, z), rotation = listOf(0f, yaw, 0f), children = tl)
                    counts["semaforos"] = counts.getValue("semaforos") + 1
                }
            }
            // Señal de «ceda el paso»/«stop» en la vía secundaria.
            if (spec.signs) {
                for (dir in listOf(-1f, 1f)) {
                    val x0 = px + minor.dx * (main.hw + 2.6f) * dir; val z0 = pz + minor.dz * (main.hw + 2.6f) * dir
                    if (minor.dist(x0, z0) > 0.2f) continue
                    val x = x0 + minor.nx * (minor.hw + 0.8f) * dir; val z = z0 + minor.nz * (minor.hw + 0.8f) * dir
                    if (roadGap(x, z) < 0.3f) continue
                    val yaw = Math.toDegrees(atan2(minor.dx * dir, minor.dz * dir).toDouble()).toFloat()
                    out += NodeSpec(
                        id = "senal$k${if (dir < 0) "a" else "b"}", position = listOf(x, 0.14f, z), rotation = listOf(0f, yaw, 0f),
                        children = listOf(
                            node("senal$k$dir-p", 0f, 1.25f, 0f, 0f, GeometrySpec("cylinder", radius = 0.05f, height = 2.5f, segments = 8), metal),
                            NodeSpec(id = "senal$k$dir-o", position = listOf(0f, 2.55f, 0.06f), rotation = listOf(90f, 22.5f, 0f),
                                geometry = GeometrySpec("cylinder", radius = 0.42f, height = 0.04f, segments = 8), material = mat("#c8282a", rough = 0.5f, emissive = "#c8282a", ei = 0.1f)),
                            NodeSpec(id = "senal$k$dir-b", position = listOf(0f, 2.55f, 0.085f), rotation = listOf(90f, 0f, 0f),
                                geometry = box(0.46f, 0.01f, 0.12f), material = mat("#f4f4f0", rough = 0.5f, emissive = "#f4f4f0", ei = 0.1f), castShadow = false),
                        ),
                    )
                    counts["senales"] = counts.getValue("senales") + 1
                }
            }
        }

        // 3) Manzanas: parcelas a lo largo de cada tramo de acera, sin invadir vías ni otras parcelas.
        class Lot(val x: Float, val z: Float, val r: Float)
        val lots = ArrayList<Lot>()
        var bi = 0
        if (spec.buildings) runs.forEach { r ->
            val s = r.s
            var t = r.t0 + 1.5f
            while (t < r.t1 - 6f) {
                val front = rnd.range(11f, 18f).coerceAtMost(r.t1 - t - 1f)
                val depth = rnd.range(12f, 20f)
                if (front < 7f) break
                val tc = t + front / 2f
                val off = s.hw + sw + 0.6f + depth / 2f
                val x = s.ax + s.dx * tc + s.nx * off * r.side; val z = s.az + s.dz * tc + s.nz * off * r.side
                val rad = sqrt(front * front + depth * depth) / 2f
                // Esquinas de la parcela: ninguna dentro de una vía ni de su acera.
                val corners = listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f).map { (u, v) ->
                    (x + s.dx * u * front / 2f + s.nx * r.side * v * depth / 2f) to (z + s.dz * u * front / 2f + s.nz * r.side * v * depth / 2f)
                }
                val fits = inside(x, z) && corners.all { (qx, qz) -> roadGap(qx, qz) > sw + 0.3f } && roadGap(x, z) > sw &&
                    lots.none { hypot(it.x - x, it.z - z) < (it.r + rad) * 0.78f } &&
                    reserved.none { b -> x + rad > b[0] && x - rad < b[2] && z + rad > b[1] && z - rad < b[3] }
                if (fits) {
                    lots += Lot(x, z, rad)
                    val yaw = Math.toDegrees(atan2(-s.nx * r.side, -s.nz * r.side).toDouble()).toFloat()
                    val pick = rnd.nextFloat()
                    val id = "manzana${bi++}"
                    val nodes: List<NodeSpec>
                    var h: Float
                    if (spec.parking && pick < 0.1f && front > 12f) {
                        nodes = parkingLot(id, front, depth, rnd)
                        h = 1.6f
                        counts["aparcamientos"] = counts.getValue("aparcamientos") + 1
                    } else {
                        val type = when { pick < 0.28f -> "bloque"; pick < 0.5f -> "torre"; pick < 0.75f -> "escalonado"; pick < 0.88f -> "bloque"; else -> "casa" }
                        h = when (type) {
                            "torre" -> rnd.range(30f, 54f); "escalonado" -> rnd.range(18f, 32f); "casa" -> rnd.range(6.5f, 8f); else -> rnd.range(11f, 22f)
                        } * if (type == "casa") 1f else spec.density
                        val facade = pal.facades[(rnd.nextFloat() * pal.facades.size).toInt().coerceAtMost(pal.facades.size - 1)]
                        val awning = pal.awnings[(rnd.nextFloat() * pal.awnings.size).toInt().coerceAtMost(pal.awnings.size - 1)]
                        nodes = Archetypes.cityBuilding(id, type, front - 1f, h, depth - 1f, facade, awning, pal.windows, pal.windowGlow, rnd.nextFloat())
                        counts["edificios"] = counts.getValue("edificios") + 1
                    }
                    out += NodeSpec(id = id, position = listOf(x, 0f, z), rotation = listOf(0f, yaw, 0f), children = nodes)
                    val hx = abs(s.dx) * front / 2f + abs(s.nx) * depth / 2f; val hz = abs(s.dz) * front / 2f + abs(s.nz) * depth / 2f
                    obstacles += floatArrayOf(x - hx, 0f, z - hz, x + hx, h, z + hz)
                }
                t += front + rnd.range(0.6f, 2.5f)
            }
        }
        return Result(out, obstacles, counts)
    }

    /** Aparcamiento: firme, plazas pintadas (instanciadas) y coches aparcados deterministas. */
    private fun parkingLot(id: String, w: Float, d: Float, rnd: SeededRandom): List<NodeSpec> {
        val out = ArrayList<NodeSpec>()
        out += node("$id-firme", 0f, 0.02f, 0f, 0f, box(w - 0.6f, 0.04f, d - 0.6f), mat("#45484d", rough = 0.95f), shadow = false)
        val bays = max(2, floor((w - 1.5f) / 2.7f).toInt())
        val x0 = -(bays - 1) * 2.7f / 2f
        val paint = mat("#e8e4d4", rough = 0.7f, emissive = "#e8e4d4", ei = 0.05f)
        out += node("$id-lineas", x0 - 1.35f, 0.05f, -d / 4f, 0f, box(0.12f, 0.01f, 4.8f), paint, false, InstanceSpec(count = bays + 1, distribution = "pila", size = listOf(2.7f, 0f, 0f)))
        for (b in 0 until bays) {
            if (rnd.nextFloat() < 0.35f) continue
            val kind = if (rnd.nextFloat() < 0.5f) "auto" else "compacto"
            val cid = "$id-coche$b"
            val car = Archetypes.build(kind, cid, EntitySpec(cid, "proc:$kind"))
            out += NodeSpec(id = cid, position = listOf(x0 + b * 2.7f, 0f, -d / 4f), rotation = listOf(0f, if (b % 2 == 0) 0f else 180f, 0f), children = car)
        }
        return out
    }
}
