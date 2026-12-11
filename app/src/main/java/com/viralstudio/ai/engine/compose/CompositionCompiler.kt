package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.AnimationSpec
import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.CameraKey
import com.viralstudio.ai.engine.project.CameraSpec
import com.viralstudio.ai.engine.project.ComponentSpec
import com.viralstudio.ai.engine.project.DofSpec
import com.viralstudio.ai.engine.project.EasingNames
import com.viralstudio.ai.engine.project.GraphicItem
import com.viralstudio.ai.engine.project.GraphicSpec
import com.viralstudio.ai.engine.project.MapRoute
import com.viralstudio.ai.engine.project.MotionGraphics
import com.viralstudio.ai.engine.project.WordTime
import com.viralstudio.ai.engine.project.GeometrySpec
import com.viralstudio.ai.engine.project.KeyframeSpec
import com.viralstudio.ai.engine.project.MaterialSpec
import com.viralstudio.ai.engine.project.ModelSpec
import com.viralstudio.ai.engine.project.NodeSpec
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.SceneSpec
import com.viralstudio.ai.engine.project.TextSpec
import com.viralstudio.ai.engine.project.TransitionSpec
import com.viralstudio.ai.engine.project.VideoProject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class CompositionException(val errors: List<String>) : IllegalArgumentException(errors.joinToString("\n"))

/** Qué se ha decidido al compilar y qué es estimación (para el control de calidad). */
data class CompileReport(
    val timingEstimated: Boolean,
    val estimatedAnchors: Int,
    val shots: List<ShotInfo>,
    val totalSeconds: Float,
    val warnings: List<String>,
    /** medida (Whisper por palabra) | estimada | frase */
    val captionSync: String = "frase",
    val graphics: Int = 0,
)

data class ShotInfo(val start: Float, val end: Float, val type: String, val subject: String?)

data class CompiledComposition(val project: VideoProject, val report: CompileReport, val sound: SoundPlan? = null)

/**
 * Compilador determinista Composition → VideoProject. No usa reloj ni aleatoriedad: la misma
 * composición produce siempre el mismo proyecto. Las trayectorias se integran aquí (perfil de
 * velocidad con frenadas y aceleraciones) y se emiten como keyframes muestreados, de modo que
 * el modelo de IA nunca tiene que escribir coordenadas fotograma a fotograma.
 */
object CompositionCompiler {

    val OPS = listOf("aparecer", "desaparecer", "mover_a", "escalar", "brillar", "apagar", "detener", "acelerar", "girar")
    val SHOTS = listOf("general", "medio", "primer_plano", "detalle", "cenital", "seguimiento", "orbital", "travelling", "dolly", "revelacion", "subjetiva")
    val TRANSITIONS = listOf("none", "crossfade", "fade", "wipe", "slide", "zoom", "flash", "blur")
    val GLB = listOf("persona", "robot", "esqueleto")
    val FORMS = listOf("box", "roundedBox", "sphere", "cylinder", "cone", "capsule", "torus", "plane", "disk", "ring", "rock", "blob")

    /** Ritmo de locución para estimar tiempos cuando no hay audio medido (palabras/s). */
    private const val ENTITY = "entidad."
    private const val ROADS = "mundo.vias"

    const val WORDS_PER_SECOND = 2.6f
    private const val PAUSE = 0.3f
    private const val KEY_STEP = 0.2f
    private const val SIM_DT = 1f / 60f

    // ------------------------------------------------------------------ tiempos

    private class Timing(val starts: FloatArray, val ends: FloatArray, val estimated: Boolean)

    private fun timing(c: Composition): Timing {
        val lt = c.lineTimes
        if (lt != null && lt.size == c.lines.size && lt.all { it.size == 2 }) {
            return Timing(FloatArray(lt.size) { lt[it][0] }, FloatArray(lt.size) { lt[it][1] }, false)
        }
        val s = FloatArray(c.lines.size); val e = FloatArray(c.lines.size)
        var t = 0.2f
        c.lines.forEachIndexed { i, l ->
            val words = l.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
            s[i] = t; e[i] = t + words / WORDS_PER_SECOND; t = e[i] + PAUSE
        }
        return Timing(s, e, true)
    }

    private fun norm(s: String) = s.lowercase()

    /** Devuelve (tiempo, estimado) o null si el ancla no se puede resolver. */
    private fun resolve(a: Anchor, c: Composition, tm: Timing): Pair<Float, Boolean>? {
        a.t?.let { return (it + a.offset) to false }
        val li = a.line ?: return null
        if (li !in c.lines.indices) return null
        if (a.phrase == null) return ((if (a.end) tm.ends[li] else tm.starts[li]) + a.offset) to tm.estimated
        val line = c.lines[li]
        val idx = norm(line).indexOf(norm(a.phrase))
        if (idx < 0) return null
        val wordIdx = line.substring(0, idx).split(Regex("\\s+")).count { it.isNotBlank() }
        val words = c.wordTimes?.getOrNull(li)
        if (words != null && wordIdx < words.size) {
            val endWord = wordIdx + a.phrase.split(Regex("\\s+")).count { it.isNotBlank() }
            val t = if (a.end) (words.getOrNull(endWord) ?: tm.ends[li]) else words[wordIdx]
            return (t + a.offset) to false
        }
        val frac = (if (a.end) (idx + a.phrase.length).toFloat() else idx.toFloat()) / line.length.coerceAtLeast(1)
        return (tm.starts[li] + frac * (tm.ends[li] - tm.starts[li]) + a.offset) to true
    }

    // ------------------------------------------------------------------ validación

    val GROUP_MODES = listOf("secuencia", "simultaneo")
    val CAPTION_STYLES = listOf("palabras", "frase")

    /**
     * Expande los grupos de acciones en eventos sueltos. El ancla del grupo se conserva y cada
     * paso sólo suma un desfase, así que sigue ligado a la voz (y a su estimación, si la hay).
     */
    internal fun withGroups(c: Composition): Composition {
        if (c.groups.isEmpty()) return c
        val extra = c.groups.flatMap { g ->
            var cursor = 0f
            g.steps.map { st ->
                val off = if (g.mode == "simultaneo") st.delay else cursor + st.delay
                if (g.mode != "simultaneo") cursor = off + st.duration + g.gap
                EventSpec(g.at.copy(offset = g.at.offset + off), st.target, st.op, st.value, st.to, st.duration, st.easing)
            }
        }
        return c.copy(events = c.events + extra)
    }

    fun validate(c: Composition, library: AssetLibrary): List<String> = check(withGroups(c), library)

    private fun check(c: Composition, library: AssetLibrary): List<String> {
        val err = ArrayList<String>()
        c.groups.forEachIndexed { i, g ->
            if (g.mode !in GROUP_MODES) err += "groups[$i].mode: '${g.mode}' no es uno de $GROUP_MODES"
            if (g.steps.isEmpty()) err += "groups[$i].steps: el grupo está vacío"
        }
        if (c.captionStyle !in CAPTION_STYLES) err += "captionStyle: '${c.captionStyle}' no es uno de $CAPTION_STYLES"
        c.events.forEachIndexed { i, ev -> ev.easing?.let { if (it !in EasingNames.all) err += "events[$i].easing: '$it' no existe (${EasingNames.all.keys})" } }
        if (c.lines.isEmpty()) err += "lines: hace falta al menos una frase"
        if (c.world !in Presets.WORLDS) err += "world: '${c.world}' no es uno de ${Presets.WORLDS}"
        if (c.lighting !in Presets.LIGHTS) err += "lighting: '${c.lighting}' no es uno de ${Presets.LIGHTS}"
        c.lineTimes?.let { lt ->
            if (lt.size != c.lines.size) err += "lineTimes: ${lt.size} tiempos para ${c.lines.size} frases"
            var last = -1f
            lt.forEachIndexed { i, p ->
                if (p.size != 2 || p[1] < p[0] || p[0] < last) err += "lineTimes[$i]: debe ser [inicio, fin] creciente"
                last = p.getOrElse(1) { last }
            }
        }
        val ids = HashSet<String>()
        val byId = c.entities.associateBy { it.id }
        c.entities.forEach { e ->
            if (e.id.isBlank() || !ids.add(e.id)) err += "entities: id '${e.id}' vacío o repetido"
            val (kind, name) = e.asset.substringBefore(':') to e.asset.substringAfter(':', "")
            when (kind) {
                "lib" -> if (library.item(name) == null) err += "entities.${e.id}: '${name}' no existe en la biblioteca"
                "proc" -> if (name !in Archetypes.KINDS) err += "entities.${e.id}: arquetipo '$name' desconocido (${Archetypes.KINDS.keys})"
                "glb" -> if (name !in GLB) err += "entities.${e.id}: modelo '$name' desconocido ($GLB)"
                "forma" -> if (name !in FORMS) err += "entities.${e.id}: forma '$name' desconocida ($FORMS)"
                "grupo" -> {}
                else -> err += "entities.${e.id}: asset '${e.asset}' debe empezar por lib:, proc:, glb:, forma: o grupo:"
            }
            e.parent?.let { if (it !in byId) err += "entities.${e.id}: padre '$it' no existe" }
            e.follow?.let { f ->
                val p = c.paths[f.path]
                if (p == null) err += "entities.${e.id}.follow: trayectoria '${f.path}' no existe"
                else if (p.points.size < 2 || p.points.any { it.size != 3 }) err += "paths.${f.path}: necesita ≥ 2 puntos [x, y, z]"
                if (f.speed < 0f) err += "entities.${e.id}.follow.speed: no puede ser negativa"
            }
            if (e.at.size != 3 || e.rot.size != 3) err += "entities.${e.id}: at/rot deben tener 3 valores"
        }
        // Ciclos en la jerarquía.
        c.entities.forEach { e ->
            val seen = HashSet<String>(); var cur: EntitySpec? = e
            while (cur?.parent != null) {
                if (!seen.add(cur.id)) { err += "entities.${e.id}: ciclo en la jerarquía"; break }
                cur = byId[cur.parent]
            }
        }
        c.roads.forEachIndexed { i, r -> if (r.path !in c.paths) err += "roads[$i]: trayectoria '${r.path}' no existe" else if (r.lanes < 1 || r.width <= 0f) err += "roads[$i]: carriles/ancho no válidos" }
        c.city?.let { ct ->
            if (c.roads.isEmpty()) err += "city: el barrio se construye alrededor de las vías; añade al menos una en roads"
            if (ct.style != null && ct.style !in CityBuilder.STYLES) err += "city.style: '${ct.style}' no válido: ${CityBuilder.STYLES}"
            if (ct.radius !in 10f..400f) err += "city.radius: entre 10 y 400 m"
            if (ct.sidewalk !in 1f..8f) err += "city.sidewalk: entre 1 y 8 m"
            if (ct.density !in 0.3f..2f) err += "city.density: entre 0,3 y 2"
        }
        val tm = timing(c)
        fun anchor(a: Anchor, where: String) {
            if (a.t == null && a.line == null) err += "$where: indica line (+ phrase) o t"
            else if (resolve(a, c, tm) == null) err += "$where: no se encuentra " + (a.phrase?.let { "la frase '$it' en la línea ${a.line}" } ?: "la línea ${a.line}")
        }
        c.sound?.let { sd ->
            val cat = com.viralstudio.ai.narrative.comp.SoundCatalog
            if (sd.music !in cat.MUSIC) err += "sound.music: '${sd.music}' no válida: ${cat.MUSIC}"
            sd.ambience?.let { if (it !in cat.AMBIENCES) err += "sound.ambience: '$it' no válido: ${cat.AMBIENCES}" }
            if (sd.musicGain !in 0f..1f || sd.ambienceGain !in 0f..1f) err += "sound: las ganancias van de 0 a 1"
            sd.cues.forEachIndexed { k, q ->
                anchor(q.at, "sound.cues[$k].at")
                if (q.id !in cat.SFX) err += "sound.cues[$k].id: '${q.id}' no es uno de ${cat.SFX}"
                if (q.gain !in 0f..1.5f) err += "sound.cues[$k].gain: entre 0 y 1,5"
            }
        }
        c.events.forEachIndexed { i, ev ->
            val w = "events[$i]"
            anchor(ev.at, "$w.at")
            val tgt = byId[ev.target]
            if (tgt == null) err += "$w.target: '${ev.target}' no existe"
            if (ev.op !in OPS) err += "$w.op: '${ev.op}' no es una operación válida ($OPS)"
            if (ev.op == "mover_a" && ev.to?.size != 3) err += "$w: mover_a necesita to [x, y, z]"
            if (ev.op in listOf("acelerar", "escalar", "girar") && ev.value == null) err += "$w: ${ev.op} necesita value"
            if (ev.op in listOf("detener", "acelerar") && tgt != null && tgt.follow == null) err += "$w: ${ev.op} sólo vale para entidades que siguen una trayectoria"
            if (ev.op == "mover_a" && tgt?.follow != null) err += "$w: mover_a no se combina con follow (usa detener/acelerar)"
            if (ev.duration < 0f) err += "$w.duration: no puede ser negativa"
        }
        if (c.shots.isEmpty()) err += "shots: hace falta al menos un plano"
        c.shots.forEachIndexed { i, s ->
            anchor(s.at, "shots[$i].at")
            if (s.type !in SHOTS) err += "shots[$i].type: '${s.type}' no es uno de $SHOTS"
            if (s.subject != null && s.subject !in byId) err += "shots[$i].subject: '${s.subject}' no existe"
            if (s.transition !in TRANSITIONS) err += "shots[$i].transition: '${s.transition}' no válida"
        }
        c.overlays.forEachIndexed { i, o ->
            anchor(o.at, "overlays[$i].at"); o.until?.let { anchor(it, "overlays[$i].until") }
            if (o.follow != null && o.follow !in byId) err += "overlays[$i].follow: '${o.follow}' no existe"
        }
        c.graphics.forEachIndexed { i, q ->
            val w = "graphics[$i]"
            val g = q.graphic
            anchor(q.at, "$w.at"); q.until?.let { anchor(it, "$w.until") }
            q.itemsAt.forEachIndexed { k, a -> anchor(a, "$w.itemsAt[$k]") }
            if (g.type !in MotionGraphics.TYPES) err += "$w.graphic.type: '${g.type}' no es uno de ${MotionGraphics.TYPES}"
            if (q.itemsAt.size > g.items.size) err += "$w.itemsAt: ${q.itemsAt.size} anclas para ${g.items.size} items"
            listOfNotNull(g.follow, g.target).plus(g.tracks).forEach { if (it !in byId) err += "$w: la entidad '$it' no existe" }
            q.speedOf?.let { id ->
                if (byId[id]?.follow == null) err += "$w.speedOf: '$id' no existe o no sigue una trayectoria"
                if (g.type !in listOf("contador", "velocimetro")) err += "$w.speedOf: sólo vale para contador o velocimetro"
            }
            q.routes.forEachIndexed { k, r ->
                if (r.path !in c.paths) err += "$w.routes[$k]: trayectoria '${r.path}' no existe"
                r.at?.let { anchor(it, "$w.routes[$k].at") }
            }
            if ((q.routes.isNotEmpty() || g.type == "minimapa") && g.type != "minimapa") err += "$w.routes: sólo vale para minimapa"
            if (g.type == "subtitulos") err += "$w: los subtítulos por palabra se generan solos con captionStyle = palabras"
            q.path?.let { if (it !in c.paths) err += "$w.path: trayectoria '$it' no existe"; if (g.type != "ruta") err += "$w.path: sólo vale para ruta" }
            if (g.type == "ruta" && q.path == null && g.world.size < 2) err += "$w: ruta necesita path (una trayectoria) o world"
            if (g.type == "distancia" && (g.follow == null || g.target == null)) err += "$w: distancia necesita follow y target (dos entidades)"
            if (g.type == "ondas" && g.follow == null) err += "$w: ondas necesita follow (la entidad que emite)"
        }
        return err
    }

    // ------------------------------------------------------------------ movimiento

    private class PathGeom(spec: PathSpec) {
        val pts: List<List<Float>> = if (spec.closed) spec.points + listOf(spec.points.first()) else spec.points
        val closed = spec.closed
        val cum = FloatArray(pts.size).also { c -> for (i in 1 until pts.size) c[i] = c[i - 1] + hypot(pts[i][0] - pts[i - 1][0], pts[i][2] - pts[i - 1][2]) }
        val length get() = cum.last()

        /** Posición y tangente (x, z normalizada) a la distancia [d]. */
        fun at(d0: Float): Pair<FloatArray, FloatArray> {
            val d = if (closed && length > 0f) ((d0 % length) + length) % length else d0.coerceIn(0f, length)
            var i = 1
            while (i < pts.size - 1 && cum[i] < d) i++
            val a = pts[i - 1]; val b = pts[i]
            val seg = (cum[i] - cum[i - 1]).coerceAtLeast(1e-4f)
            val u = ((d - cum[i - 1]) / seg).coerceIn(0f, 1f)
            val tx = (b[0] - a[0]) / seg; val tz = (b[2] - a[2]) / seg
            return floatArrayOf(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u) to floatArrayOf(tx, tz)
        }
    }

    /** Pose local de una entidad muestreada en el tiempo: posición + guiñada (grados). */
    private class Motion(val times: FloatArray, val pos: Array<FloatArray>, val yaw: FloatArray) {
        fun sample(t: Float): Pair<FloatArray, Float> {
            if (t <= times[0]) return pos[0] to yaw[0]
            if (t >= times.last()) return pos.last() to yaw.last()
            var i = 1
            while (times[i] < t) i++
            val u = (t - times[i - 1]) / (times[i] - times[i - 1])
            val p = FloatArray(3) { pos[i - 1][it] + (pos[i][it] - pos[i - 1][it]) * u }
            return p to (yaw[i - 1] + (yaw[i] - yaw[i - 1]) * u)
        }
    }

    private fun smooth(u: Float) = u * u * (3f - 2f * u)
    private fun inOutCubic(u: Float) = if (u < 0.5f) 4f * u * u * u else 1f - (-2f * u + 2f).let { it * it * it } / 2f

    /** Añade [anim] al nodo [id] (en cualquier nivel del árbol). */
    private fun withAnim(nodes: List<NodeSpec>, id: String, anim: AnimationSpec): List<NodeSpec> = nodes.map { nd ->
        if (nd.id == id) nd.copy(animations = nd.animations + anim) else nd.copy(children = withAnim(nd.children, id, anim))
    }

    private fun allNodes(nodes: List<NodeSpec>): List<NodeSpec> = nodes.flatMap { listOf(it) + allNodes(it.children) }

    /** Keyframes 1D simplificados: se quitan los que la interpolación lineal ya reproduce (±[tol]). */
    internal fun keys1(times: List<Float>, v: List<Float>, tol: Float): List<KeyframeSpec> {
        if (times.isEmpty()) return emptyList()
        val keep = arrayListOf(0)
        var a = 0
        var j = 2
        while (j < times.size) {
            val ok = (a + 1 until j).all { i ->
                val u = (times[i] - times[a]) / (times[j] - times[a])
                abs(v[a] + (v[j] - v[a]) * u - v[i]) <= tol
            }
            if (!ok) { a = j - 1; keep += a }
            j++
        }
        if (keep.last() != times.size - 1) keep += times.size - 1
        return keep.map { KeyframeSpec(times[it], JsonPrimitive(v[it]), "linear") }
    }

    private fun vehicleAnimations(id: String, own: List<NodeSpec>, m: Motion, idx: List<Int>, d: Archetypes.VehicleDims): List<NodeSpec> {
        if (idx.size < 2) return own
        val t = idx.map { m.times[it] }
        val dist = ArrayList<Float>(); var acc = 0f
        val speed = ArrayList<Float>()
        idx.forEachIndexed { k, i ->
            if (k > 0) {
                val p = m.pos[idx[k - 1]]; val q = m.pos[i]
                val step = hypot(q[0] - p[0], q[2] - p[2])
                acc += step
                speed += step / (t[k] - t[k - 1])
            } else speed += 0f
            dist += acc
        }
        if (speed.size > 1) speed[0] = speed[1]
        if (acc < 0.05f) return own
        var out = own
        // Rodadura: ángulo = distancia / radio.
        val spin = keys1(t, dist.map { Math.toDegrees((it / d.wheelR).toDouble()).toFloat() }, 2f)
        val wheels = allNodes(own).filter { it.id.matches(Regex("${Regex.escape(id)}-r\\d+")) }
        wheels.forEach { w -> out = withAnim(out, "${w.id}-giro", AnimationSpec("rotation.x", spin)) }
        // Dirección: ángulo de Ackermann aproximado a partir de la velocidad de giro.
        val steer = idx.indices.map { k ->
            val k0 = (k - 1).coerceAtLeast(0); val k1 = (k + 1).coerceAtMost(idx.size - 1)
            val dt = t[k1] - t[k0]
            val yawRate = if (dt > 0f) Math.toRadians(((m.yaw[idx[k1]] - m.yaw[idx[k0]]) / dt).toDouble()).toFloat() else 0f
            val v = speed[k]
            if (v < 0.6f) 0f else Math.toDegrees(kotlin.math.atan(d.wheelbase * yawRate / v).toDouble()).toFloat().coerceIn(-28f, 28f)
        }
        if (steer.any { abs(it) > 1f }) {
            val ks = keys1(t, steer, 0.8f)
            wheels.filter { it.position[2] > 0f }.forEach { w -> out = withAnim(out, w.id, AnimationSpec("rotation.y", ks)) }
        }
        // Freno: los pilotos se encienden con la desaceleración y siguen encendidos parado.
        var moved = false
        val brake = idx.indices.map { k ->
            val v = speed[k]
            if (v > 1f) moved = true
            val a = if (k == 0) 0f else (v - speed[k - 1]) / (t[k] - t[k - 1])
            when { a < -0.7f -> 2.8f; moved && v < 0.4f -> 2.3f; else -> 1f }
        }
        if (brake.any { it > 1f }) {
            val ks = keys1(t, brake, 0.05f)
            listOf("I", "D").forEach { s -> out = withAnim(out, "$id-piloto$s", AnimationSpec("emissiveIntensity", ks)) }
        }
        return out
    }

    private fun followMotion(f: FollowSpec, path: PathGeom, changes: List<Triple<Float, Float, Float>>, total: Float): Motion {
        // changes: (inicio, duración, velocidad objetivo)
        val n = (total / KEY_STEP).toInt() + 2
        val times = FloatArray(n) { it * KEY_STEP }
        val pos = Array(n) { FloatArray(3) }; val yaw = FloatArray(n)
        var d = f.start; var t = 0f; var k = 0
        fun speedAt(time: Float): Float {
            var s = f.speed
            for ((st, dur, v) in changes) {
                if (time < st) break
                val from = s
                s = if (dur <= 0f || time >= st + dur) v else from + (v - from) * smooth((time - st) / dur)
            }
            return s
        }
        var prevYaw = Float.NaN
        while (k < n) {
            if (t + 1e-5f >= times[k]) {
                val (p, tan) = path.at(d)
                val rx = -tan[1]; val rz = tan[0] // derecha del sentido de marcha
                pos[k] = floatArrayOf(p[0] + rx * f.lane, p[1], p[2] + rz * f.lane)
                var y = Math.toDegrees(atan2(tan[0], tan[1]).toDouble()).toFloat()
                if (!prevYaw.isNaN()) { while (y - prevYaw > 180f) y -= 360f; while (y - prevYaw < -180f) y += 360f }
                yaw[k] = y; prevYaw = y; k++
                continue
            }
            d += speedAt(t) * SIM_DT
            if (!path.closed && d > path.length) d = path.length
            t += SIM_DT
        }
        return Motion(times, pos, yaw)
    }

    private class Act(val st: Float, val dur: Float, val to: List<Float>?, val v: Float, val ease: (Float) -> Float)
    private fun ease(name: String?): (Float) -> Float = name?.let { EasingNames.all[it] } ?: ::inOutCubic

    private fun staticMotion(e: EntitySpec, moves: List<Act>, turns: List<Act>, total: Float): Motion {
        val n = (total / KEY_STEP).toInt() + 2
        val times = FloatArray(n) { it * KEY_STEP }
        val pos = Array(n) { i ->
            var p = e.at.toFloatArray()
            for (m in moves) {
                val t = times[i]
                if (t < m.st) break
                val u = if (m.dur <= 0f) 1f else ((t - m.st) / m.dur).coerceIn(0f, 1f)
                val k = m.ease(u)
                val to = m.to!!
                p = FloatArray(3) { p[it] + (to[it] - p[it]) * k }
            }
            p
        }
        val yaw = FloatArray(n) { i ->
            var y = e.rot[1]
            for (m in turns) {
                val t = times[i]
                if (t < m.st) break
                val u = if (m.dur <= 0f) 1f else ((t - m.st) / m.dur).coerceIn(0f, 1f)
                y += m.v * m.ease(u)
            }
            y
        }
        return Motion(times, pos, yaw)
    }

    /**
     * Quita keyframes intermedios que la interpolación lineal ya reproduce (error < 1 cm y
     * < 0,2°): un coche a velocidad constante en recta queda en 2 keyframes en vez de cientos.
     */
    private fun simplify(m: Motion, idx: List<Int>): List<Int> {
        if (idx.size <= 2) return idx
        val keep = arrayListOf(idx.first())
        var anchor = idx.first()
        for (j in 1 until idx.size - 1) {
            val next = idx[j + 1]
            // ¿Se puede ir de anchor a next en línea recta sin desviarse en los intermedios?
            var ok = true
            for (k in idx.subList(idx.indexOf(anchor) + 1, j + 1)) {
                val u = (m.times[k] - m.times[anchor]) / (m.times[next] - m.times[anchor])
                for (c in 0..2) if (abs(m.pos[anchor][c] + (m.pos[next][c] - m.pos[anchor][c]) * u - m.pos[k][c]) > 0.01f) ok = false
                if (abs(m.yaw[anchor] + (m.yaw[next] - m.yaw[anchor]) * u - m.yaw[k]) > 0.2f) ok = false
                if (!ok) break
            }
            if (!ok) { keep += idx[j]; anchor = idx[j] }
        }
        keep += idx.last()
        return keep
    }

    // ------------------------------------------------------------------ compilación

    fun compile(c0: Composition, library: AssetLibrary): CompiledComposition {
        val c = withGroups(c0)
        val errors = check(c, library)
        if (errors.isNotEmpty()) throw CompositionException(errors)
        val warnings = ArrayList<String>()
        val tm = timing(c)
        var estimatedAnchors = 0
        fun time(a: Anchor): Float = resolve(a, c, tm)!!.let { (t, est) -> if (est) estimatedAnchors++; max(0f, t) }
        val total = (tm.ends.last() + c.tail).coerceAtLeast(1f)
        if (tm.estimated) warnings += "Tiempos de frase ESTIMADOS por número de palabras (no hay audio medido)."
        if (c.tail > 2.5f) warnings += "Cierre de ${"%.1f".format(c.tail)} s sin narración tras la última frase: puede perder espectadores."
        for (i in 1 until c.lines.size) {
            val gap = tm.starts[i] - tm.ends[i - 1]
            if (gap > 1.5f) warnings += "Silencio de ${"%.1f".format(gap)} s entre las frases $i y ${i + 1}."
        }

        val byId = c.entities.associateBy { it.id }
        val evs = c.events.map { it to time(it.at) }.sortedBy { it.second }
        val paths = c.paths.mapValues { PathGeom(it.value) }

        // Trayectorias integradas.
        val motions = HashMap<String, Motion>()
        c.entities.forEach { e ->
            val mine = evs.filter { it.first.target == e.id }
            motions[e.id] = e.follow?.let { f ->
                val changes = mine.filter { it.first.op == "detener" || it.first.op == "acelerar" }.map { (ev, t) ->
                    Triple(t, ev.duration, if (ev.op == "detener") 0f else ev.value!!)
                }
                followMotion(f, paths.getValue(f.path), changes, total)
            } ?: staticMotion(
                e,
                mine.filter { it.first.op == "mover_a" }.map { (ev, t) -> Act(t, ev.duration, ev.to!!, 0f, ease(ev.easing)) },
                mine.filter { it.first.op == "girar" }.map { (ev, t) -> Act(t, ev.duration, null, ev.value!!, ease(ev.easing)) },
                total,
            )
        }

        fun radius(e: EntitySpec): Float = e.radius ?: (
            Archetypes.KINDS[e.asset.removePrefix("proc:")]?.radius?.let { r -> if (e.asset == "proc:edificio") (e.size?.maxOrNull()?.div(2f) ?: r) else r }
                ?: e.size?.maxOrNull()?.div(2f)
                ?: library.item(e.asset.removePrefix("lib:"))?.previewDistance?.div(3f)
                ?: 1f
            ) * e.scale

        /** Altura del punto de interés sobre el origen de la entidad (ya escalada). */
        fun focus(e: EntitySpec): Float = when {
            e.asset == "proc:edificio" -> (e.size?.getOrNull(1) ?: 24f) * 0.5f * e.scale
            e.asset.startsWith("proc:") -> Archetypes.KINDS.getValue(e.asset.removePrefix("proc:")).focus * e.scale
            e.asset.startsWith("forma:") -> 0f
            else -> radius(e) * 0.35f
        }

        /** Posición mundial y guiñada de una entidad en el instante [t] (jerarquía incluida). */
        fun worldPose(id: String, t: Float): Pair<FloatArray, Float> {
            val e = byId.getValue(id)
            val (p, y) = motions.getValue(id).sample(t)
            val parent = e.parent ?: return p to y
            val (pp, py) = worldPose(parent, t)
            val ps = byId.getValue(parent).scale
            val r = Math.toRadians(py.toDouble())
            val x = (p[0] * cos(r) + p[2] * sin(r)).toFloat() * ps
            val z = (-p[0] * sin(r) + p[2] * cos(r)).toFloat() * ps
            return floatArrayOf(pp[0] + x, pp[1] + p[1] * ps, pp[2] + z) to (py + y)
        }

        // Nodos de entidades (una sola vez; se reutilizan en todos los planos).
        val children = c.entities.groupBy { it.parent }
        fun keys(m: Motion, total: Float) = m.times.indices.filter { m.times[it] <= total + KEY_STEP }
        fun entityNode(e: EntitySpec): NodeSpec {
            val (kind, name) = e.asset.substringBefore(':') to e.asset.substringAfter(':', "")
            val mine = evs.filter { it.first.target == e.id }
            var own: List<NodeSpec> = when (kind) {
                "lib" -> listOf(NodeSpec(id = "${e.id}-lib", component = name, params = e.params))
                "proc" -> Archetypes.build(name, e.id, e)
                "glb" -> listOf(NodeSpec(id = "${e.id}-modelo", model = ModelSpec(asset = "library:$name", clip = e.clip, tint = e.color)))
                "forma" -> {
                    val s = e.size ?: listOf(1f, 1f, 1f)
                    listOf(
                        NodeSpec(
                            id = "${e.id}-forma",
                            geometry = GeometrySpec(name, width = s[0], height = s.getOrElse(1) { s[0] }, depth = s.getOrElse(2) { s[0] }, radius = s[0] / 2f),
                            material = MaterialSpec(color = e.color ?: "#cccccc", emissive = e.emissive, emissiveIntensity = if (e.emissive != null) 1f else 0f),
                            castShadow = e.castShadow,
                        ),
                    )
                }
                else -> emptyList()
            }
            // brillar: pulso del emisivo en las piezas propias que lo tengan.
            // apagar: el emisivo baja a 0 (o a value) y se queda así: luces que se apagan.
            val glows = mine.filter { it.first.op == "brillar" || it.first.op == "apagar" }
            if (glows.isNotEmpty()) {
                val ks = ArrayList<KeyframeSpec>()
                ks += KeyframeSpec(0f, JsonPrimitive(1f), "linear")
                var level = 1f
                glows.forEach { (ev, t) ->
                    val d = ev.duration.coerceAtLeast(0.2f)
                    if (ev.op == "apagar") {
                        val to = ev.value ?: 0f
                        ks += KeyframeSpec(t, JsonPrimitive(level), ev.easing ?: "inOutSine")
                        ks += KeyframeSpec(t + d, JsonPrimitive(to), "linear")
                        level = to
                    } else {
                        ks += KeyframeSpec(t, JsonPrimitive(level), "outQuad")
                        ks += KeyframeSpec(t + d * 0.3f, JsonPrimitive(ev.value ?: 3f), "inOutSine")
                        ks += KeyframeSpec(t + d, JsonPrimitive(level), "linear")
                    }
                }
                val anim = AnimationSpec("emissiveIntensity", ks.sortedBy { it.t }.fold(ArrayList<KeyframeSpec>()) { acc, k -> if (acc.isEmpty() || k.t >= acc.last().t) acc += k; acc })
                fun addGlow(n: NodeSpec): NodeSpec = n.copy(
                    animations = if (n.material?.emissive != null) n.animations + anim else n.animations,
                    children = n.children.map(::addGlow),
                )
                own = own.map(::addGlow)
            }
            val anims = ArrayList<AnimationSpec>()
            val m = motions.getValue(e.id)
            val idx = simplify(m, keys(m, total))
            val moves = e.follow != null || mine.any { it.first.op == "mover_a" }
            // Vehículos: ruedas que ruedan según la distancia recorrida, dirección según la curva
            // y pilotos de freno según la desaceleración (todo derivado del movimiento integrado).
            if (kind == "proc" && moves) Archetypes.VEHICLES[name]?.let { dims -> own = vehicleAnimations(e.id, own, m, keys(m, total), dims) }
            val turns = e.follow != null || mine.any { it.first.op == "girar" }
            if (moves) anims += AnimationSpec("position", idx.map { KeyframeSpec(m.times[it], JsonArray(m.pos[it].map { v -> JsonPrimitive(v) }), "linear") })
            if (turns) anims += AnimationSpec("rotation.y", idx.map { KeyframeSpec(m.times[it], JsonPrimitive(m.yaw[it]), "linear") })
            // Escala: aparecer / desaparecer / escalar.
            val scaleEvs = mine.filter { it.first.op in listOf("aparecer", "desaparecer", "escalar") }
            if (scaleEvs.isNotEmpty()) {
                val base = e.scale
                var cur = if (scaleEvs.first().first.op == "aparecer") 0.001f else base
                fun s3(x: Float) = JsonArray(List(3) { JsonPrimitive(x) })
                val ks = arrayListOf(KeyframeSpec(0f, s3(cur), "linear"))
                scaleEvs.forEach { (ev, t) ->
                    val target = when (ev.op) { "aparecer" -> base; "desaparecer" -> 0.001f; else -> base * ev.value!! }
                    val start = max(t, ks.last().t)
                    ks += KeyframeSpec(start, s3(cur), ev.easing ?: if (ev.op == "aparecer") "outBack" else "inOutCubic")
                    ks += KeyframeSpec(start + ev.duration.coerceAtLeast(0.05f), s3(target), "linear")
                    cur = target
                }
                anims += AnimationSpec("scale", ks)
            }
            return NodeSpec(
                id = e.id, position = e.at, rotation = e.rot, scale = listOf(e.scale, e.scale, e.scale),
                children = own + (children[e.id] ?: emptyList()).map(::entityNode),
                animations = anims, castShadow = e.castShadow,
            )
        }
        val roots = (children[null] ?: emptyList()).map(::entityNode)
        val roadNodes = c.roads.flatMapIndexed { i, r -> Archetypes.road(i, r, c.paths.getValue(r.path).points, c.paths.getValue(r.path).closed) }
        val city = c.city?.let { spec ->
            // Lo que el autor colocó a mano (edificios, árboles…) conserva su sitio: la ciudad lo rodea.
            val reserved = c.entities.filter { it.parent == null && it.follow == null }.map { e ->
                val sz = e.size; val hw = (sz?.get(0) ?: 3f) * e.scale / 2f + 1f; val hd = (sz?.getOrElse(2) { sz[0] } ?: 3f) * e.scale / 2f + 1f
                val r = max(hw, hd)
                floatArrayOf(e.at[0] - r, e.at[2] - r, e.at[0] + r, e.at[2] + r)
            }
            CityBuilder.build(spec, c.roads, c.paths, c.world, reserved)
        }
        val cityNodes = city?.nodes ?: emptyList()

        // Planos.
        val shotTimes = c.shots.map { it to time(it.at) }.sortedBy { it.second }
        val windows = shotTimes.mapIndexed { i, (s, t) ->
            val start = if (i == 0) 0f else t.coerceIn(0f, total - 0.5f)
            val end = shotTimes.getOrNull(i + 1)?.second?.coerceIn(0f, total) ?: total
            Triple(s, start, end)
        }.filter { (_, a, b) -> b - a >= 0.4f }
        if (windows.size < c.shots.size) warnings += "Se descartaron ${c.shots.size - windows.size} planos de menos de 0,4 s."
        windows.forEach { (s, a, b) -> if (b - a > 6f) warnings += "Plano ${s.type} de ${"%.1f".format(b - a)} s: más de 6 s sin cambio de plano." }

        // Obstáculos estáticos (cajas alineadas a los ejes) para evitar que un edificio tape el plano.
        val moving = c.entities.filter { e -> e.follow != null || evs.any { it.first.target == e.id && it.first.op == "mover_a" } }.map { it.id }.toSet()
        val obstacles = c.entities.filter { it.parent == null && it.id !in moving }.mapNotNull { e ->
            val sz = e.size ?: return@mapNotNull null
            val yaw = Math.toRadians(e.rot[1].toDouble())
            val swap = abs(sin(yaw)) > 0.7
            val w = (if (swap) sz.getOrElse(2) { sz[0] } else sz[0]) * e.scale / 2f
            val d = (if (swap) sz[0] else sz.getOrElse(2) { sz[0] }) * e.scale / 2f
            val h = sz.getOrElse(1) { sz[0] } * e.scale
            if (h < 0.5f) return@mapNotNull null
            val y0 = if (e.asset == "proc:edificio") e.at[1] else e.at[1] - h / 2f
            e.id to floatArrayOf(e.at[0] - w, y0, e.at[2] - d, e.at[0] + w, y0 + h, e.at[2] + d)
        }
            .plus(city?.obstacles?.mapIndexed { i, b -> "ciudad-$i" to b } ?: emptyList())
        var adjustedShots = 0
        // Entidades móviles raíz (coches…): caja alrededor de su posición en ese instante.
        val movers = c.entities.filter { it.parent == null && it.id in moving }
        // Se ignoran el sujeto y sus hijos; su padre (el coche que lleva el pin) sí puede tapar.
        fun family(id: String?): Set<String> {
            if (id == null) return emptySet()
            val out = hashSetOf(id); var grew = true
            while (grew) { grew = c.entities.filter { it.parent in out && it.id !in out }.map { out.add(it.id) }.isNotEmpty() }
            return out
        }
        fun blockedFor(subject: String?): (FloatArray, FloatArray, Float, Float) -> Boolean {
            val skip = family(subject) + listOfNotNull(subject?.let { byId[it] }?.takeIf { it.asset == "proc:pin" }?.parent)
            return { cam, tgt, r, t ->
                obstacles.any { (id, b) -> id !in skip && segmentHitsBox(cam, tgt, r, b) } ||
                    movers.any { e ->
                        if (e.id in skip) return@any false
                        val (p, _) = worldPose(e.id, t); val rr = radius(e) * 0.75f
                        segmentHitsBox(cam, tgt, r, floatArrayOf(p[0] - rr, p[1], p[2] - rr, p[0] + rr, p[1] + rr * 1.1f, p[2] + rr))
                    }
            }
        }

        val env = Presets.environment(c.world)
        val lights = Presets.lights(c.lighting)
        val post = Presets.post(c.world, c.lighting)

        val lineWindows = c.lines.indices.map { tm.starts[it] to tm.ends[it] }
        val overlayWindows = c.overlays.map { o ->
            val a = time(o.at)
            val b = o.until?.let { time(it) } ?: (a + (o.duration ?: 2.5f))
            Triple(o, a, max(b, a + 0.4f))
        }

        // Motion graphics: ventana [a, b] de cada componente y enlaces de datos ya resueltos.
        fun speedKmh(id: String, t: Float): Float {
            val m = motions.getValue(id)
            val t0 = max(0f, t - 0.1f)
            val p0 = m.sample(t0).first; val p1 = m.sample(t0 + 0.2f).first
            return hypot(p1[0] - p0[0], p1[2] - p0[2]) / 0.2f * 3.6f
        }
        fun flat(p: PathSpec) = (if (p.closed) p.points + listOf(p.points.first()) else p.points).map { listOf(it[0], it[2]) }
        val graphicWindows = c.graphics.map { q ->
            val a = time(q.at)
            val b = max(q.until?.let { time(it) } ?: (a + (q.duration ?: 3f)), a + 0.4f)
            var g = q.graphic
            if (q.itemsAt.isNotEmpty()) g = g.copy(items = g.items.mapIndexed { k, it -> q.itemsAt.getOrNull(k)?.let { an -> it.copy(at = max(0f, time(an) - a)) } ?: it })
            q.speedOf?.let { id ->
                // El número que se ve ES la velocidad simulada del vehículo: frena cuando frena.
                val n = ((b - a) / 0.4f).toInt().coerceAtLeast(1)
                g = g.copy(items = (0..n).map { k -> val tt = a + (b - a) * k / n; GraphicItem(value = kotlin.math.round(speedKmh(id, tt)), at = tt - a) })
            }
            q.path?.let { pid ->
                val p = c.paths.getValue(pid)
                g = g.copy(world = if (p.closed) p.points + listOf(p.points.first()) else p.points)
            }
            if (g.type == "minimapa") {
                val pts = c.paths.values.flatMap { it.points }
                val bounds = g.bounds.ifEmpty {
                    if (pts.isEmpty()) listOf(-50f, -50f, 50f, 50f) else {
                        val x0 = pts.minOf { it[0] }; val x1 = pts.maxOf { it[0] }; val z0 = pts.minOf { it[2] }; val z1 = pts.maxOf { it[2] }
                        val m = max(x1 - x0, z1 - z0) * 0.08f + 2f
                        listOf(x0 - m, z0 - m, x1 + m, z1 + m)
                    }
                }
                g = g.copy(
                    bounds = bounds,
                    streets = g.streets.ifEmpty { c.roads.map { flat(c.paths.getValue(it.path)) } },
                    routes = g.routes + q.routes.map { r ->
                        MapRoute(flat(c.paths.getValue(r.path)), r.color, r.width, r.at?.let { max(0f, time(it) - a) } ?: 0.3f, r.duration)
                    },
                )
            }
            Triple(g, a, b)
        }
        val (subWords, subEstimated) = if (c.captions && c.captionStyle == "palabras") captionWords(c, tm) else emptyList<WordTime>() to false
        if (subEstimated) warnings += "Subtítulos por palabra con sincronía ESTIMADA: faltan tiempos medidos por palabra en alguna frase."

        /** Un indicador (pin) sobre otro objeto: el plano encuadra a los dos, no sólo al pin. */
        fun carrier(id: String): EntitySpec? = byId[id]?.takeIf { it.asset == "proc:pin" }?.parent?.let { byId[it] }
        fun aim(id: String, t: Float): Pair<FloatArray, Float> {
            val (p, y) = worldPose(id, t)
            val head = floatArrayOf(p[0], p[1] + focus(byId.getValue(id)), p[2])
            val car = carrier(id) ?: return head to y
            val (cp, _) = worldPose(car.id, t)
            val body = floatArrayOf(cp[0], cp[1] + focus(car), cp[2])
            return FloatArray(3) { body[it] * 0.55f + head[it] * 0.45f } to y
        }
        val rawScenes = windows.mapIndexed { si, (shot, start, end) ->
            val dur = end - start
            val camera = camera(
                shot, start, end, { id, t -> aim(id, t) },
                shot.subject?.let { sid -> carrier(sid)?.let { radius(it) * 1.15f } ?: radius(byId.getValue(sid)) } ?: 2f,
                blockedFor(shot.subject), { adjustedShots++ },
            )
            val texts = ArrayList<TextSpec>()
            fun clip(a: Float, b: Float, make: (Float, Float, Boolean, Boolean) -> TextSpec) {
                val from = max(a, start); val to = min(b, end)
                if (to - from < 0.15f) return
                texts += make(from - start, min(to - start, dur), a >= start - 1e-3f, b <= end + 1e-3f)
            }
            overlayWindows.forEach { (o, a, b) ->
                clip(a, b) { f, t, first, last ->
                    TextSpec(
                        text = o.text, style = o.style, x = o.x, y = o.y, from = f, to = t,
                        enter = if (first) o.enter else "none", exit = if (last) "fade" else "none",
                        follow = o.follow, followOffset = if (o.follow != null) listOf(0f, radius(byId.getValue(o.follow)) * 1.4f + 0.6f, 0f) else listOf(0f, 0f, 0f),
                        box = o.box, countFrom = o.countFrom, countTo = o.countTo,
                    )
                }
            }
            val graphics = ArrayList<GraphicSpec>()
            graphicWindows.forEach { (g, a, b) ->
                val from = max(a, start); val to = min(b, end)
                if (to - from < 0.1f) return@forEach
                graphics += g.copy(from = from - start, to = min(to - start, dur), t0 = from - a, life = b - a)
            }
            if (subWords.isNotEmpty()) {
                val inShot = subWords.groupBy { it.g }.values.filter { ws -> ws.first().t < end && ws.last().e + 0.35f > start }.flatten()
                // Posición adaptativa: si un gráfico fijo ocupa la franja del subtítulo, éste sube.
                val busy = graphics.any { g -> g.follow == null && g.type !in listOf("cortina", "franja") && abs(g.y - c.captionY) < g.h / 2f + 0.05f }
                if (inShot.isNotEmpty()) graphics += GraphicSpec(
                    type = "subtitulos", id = "subtitulos", from = 0f, t0 = start, life = total, layer = 100,
                    y = if (busy) 0.62f else c.captionY, size = c.captionSize, words = inShot, enter = "none", exit = "none",
                )
            }
            if (c.captions && c.captionStyle == "frase") lineWindows.forEachIndexed { li, (a, b) ->
                clip(a, b + 0.15f) { f, t, first, last ->
                    TextSpec(text = c.lines[li], style = "caption", y = 0.86f, from = f, to = t, enter = if (first) "fade" else "none", exit = if (last) "fade" else "none", animDuration = 0.2f, box = "#000000aa")
                }
            }
            SceneSpec(
                id = "plano-${si + 1}", name = shot.type, durationSeconds = dur,
                environment = env, camera = camera, lights = lights,
                // Cada entidad raíz se define UNA vez como componente y aquí sólo se referencia,
                // con el desfase del plano para que el tiempo de la acción sea continuo.
                nodes = listOfNotNull(if (roadNodes.isNotEmpty() || cityNodes.isNotEmpty()) NodeSpec(id = "vias", component = ROADS) else null) +
                    roots.map { NodeSpec(component = "$ENTITY${it.id}", timeOffset = start) },
                texts = texts,
                graphics = graphics,
                transition = if (si == 0 || shot.transition == "none") null else TransitionSpec(shot.transition, duration = min(0.4f, dur * 0.3f)),
                post = post,
                narration = lineWindows.indices.filter { lineWindows[it].first < end && lineWindows[it].second > start }.joinToString(" ") { c.lines[it] },
            )
        }

        // Una transición superpone el final del plano anterior con el inicio del siguiente. Para que
        // cada plano empiece exactamente con su frase (y el video dure lo mismo que la narración),
        // el plano anterior se alarga lo que dura la transición: su tiempo sigue siendo continuo.
        val scenes = rawScenes.mapIndexed { i, sc ->
            val next = rawScenes.getOrNull(i + 1)?.transition?.takeIf { it.type != "none" }
            if (next == null) sc else sc.copy(durationSeconds = sc.durationSeconds + next.duration)
        }

        fun comp(nodes: List<NodeSpec>) = ComponentSpec(nodes = nodes.map { ProjectJson.encodeToJsonElement(NodeSpec.serializer(), it) })
        val components = LinkedHashMap<String, ComponentSpec>()
        if (roadNodes.isNotEmpty() || cityNodes.isNotEmpty()) components[ROADS] = comp(roadNodes + cityNodes)
        roots.forEach { components["$ENTITY${it.id}"] = comp(listOf(it)) }
        if (adjustedShots > 0) warnings += "$adjustedShots plano(s) cambiaron de ángulo o altura porque un objeto tapaba al sujeto."
        val soundPlan = c.sound?.let { sd ->
            val cues = ArrayList<PlannedSound>()
            if (sd.auto) {
                // Lo que se oye corresponde a lo que pasa: un efecto por acción visible, sin saturar.
                fun add(t: Float, id: String, gain: Float, why: String, gap: Float) {
                    if (t < 0f || t > total) return
                    if (cues.any { it.id == id && abs(it.t - t) < gap }) return
                    cues += PlannedSound(t, id, gain, why)
                }
                // Velocidad que lleva cada vehículo: «acelerar» a menos velocidad es una frenada.
                val speedNow = HashMap<String, Float>()
                c.entities.forEach { e -> e.follow?.let { speedNow[e.id] = it.speed } }
                evs.forEach { (ev, t) ->
                    when (ev.op) {
                        "detener" -> { speedNow[ev.target] = 0f; if (cues.count { it.id == "frenada" } < 4) add(t, "frenada", 0.42f, "frena ${ev.target}", 0.8f) }
                        "acelerar" -> {
                            val before = speedNow[ev.target] ?: 0f
                            val after = ev.value ?: before
                            speedNow[ev.target] = after
                            if (after < before * 0.6f) { if (cues.count { it.id == "frenada" } < 4) add(t, "frenada", 0.42f, "frena ${ev.target}", 0.8f) }
                            else add(t, "motor", 0.4f, "acelera ${ev.target}", 1f)
                        }
                        "aparecer" -> add(t, "pop", 0.28f, "aparece ${ev.target}", 0.25f)
                        "desaparecer" -> add(t, "whoosh", 0.22f, "desaparece ${ev.target}", 0.4f)
                        "apagar" -> add(t, "impacto", 0.3f, "se apaga ${ev.target}", 1f)
                        "brillar" -> add(t, "brillo", 0.3f, "brilla ${ev.target}", 0.6f)
                    }
                }
                graphicWindows.forEach { (g, a, _) ->
                    when (g.type) {
                        "ondas" -> add(a, "datos", 0.3f, "ondas de señal", 0.5f)
                        "velocimetro", "contador", "porcentaje", "cronometro", "fecha" -> add(a, "senal", 0.28f, g.type, 0.4f)
                        "ruta" -> add(a + g.countDelay, "whoosh", 0.2f, "se traza la ruta", 0.5f)
                        "subtitulos" -> {}
                        else -> if (cues.none { abs(it.t - a) < 0.25f }) add(a, "pop", 0.2f, g.type, 0.25f)
                    }
                }
                windows.drop(1).forEach { (sh, a, _) -> if (sh.transition != "none") add(a, "whoosh", 0.22f, "transición", 0.4f) }
            }
            sd.cues.forEach { q -> cues += PlannedSound(time(q.at), q.id, q.gain, "manual") }
            if (sd.outro && c.tail >= 0.6f) cues += PlannedSound(tm.ends.last() + 0.12f, "cierre", 0.45f, "cierre")
            SoundPlan(total, sd.music, sd.musicGain, sd.ambience, sd.ambienceGain, cues.sortedBy { it.t }, c.seed.toInt())
        }
        val project = VideoProject(
            id = c.id, title = c.title, script = c.lines, scenes = scenes, seed = c.seed, components = components,
            description = "Compilado desde una composición declarativa (${c.entities.size} entidades, ${c.events.size} eventos, ${scenes.size} planos).",
            meta = mapOf(
                "generador" to "composicion", "tiempos" to if (tm.estimated) "estimados" else "medidos",
                "subtitulos" to when { subWords.isEmpty() -> c.captionStyle; subEstimated -> "palabras (sincronía estimada)"; else -> "palabras (sincronía medida)" },
                // Para el QC de movimiento: sujeto de cada plano y entidades de la composición.
                "sujetos" to windows.joinToString(",") { it.first.subject ?: "" },
                "ciudad" to (city?.summary?.entries?.joinToString(" · ") { "${it.value} ${it.key}" } ?: ""),
                "entidades" to c.entities.joinToString(",") { it.id },
            ) + (c.alignment?.let { mapOf("alineacion" to it) } ?: emptyMap()) +
                (soundPlan?.let { mapOf("sonido" to ProjectJson.encodeToString(SoundPlan.serializer(), it)) } ?: emptyMap()),
        )
        return CompiledComposition(
            project,
            CompileReport(
                tm.estimated, estimatedAnchors, windows.map { (s, a, b) -> ShotInfo(a, b, s.type, s.subject) }, total, warnings,
                captionSync = when { subWords.isEmpty() -> "frase"; subEstimated -> "estimada"; else -> "medida" },
                graphics = c.graphics.size,
            ),
            soundPlan,
        )
    }

    // ------------------------------------------------------------------ subtítulos

    private fun clean(w: String) = w.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Palabras con su tiempo, agrupadas en líneas cortas (≤ 4 palabras o ≤ 22 caracteres, y
     * corte en signos de puntuación). Usa los tiempos medidos por palabra si coinciden con el
     * texto; si no, reparte la frase por número de letras y lo marca como estimación.
     */
    internal fun captionWords(c: Composition, tm: Any? = null): Pair<List<WordTime>, Boolean> {
        val t = (tm as? Timing) ?: timing(c)
        val keys = c.keywords.map(::clean).toSet()
        val out = ArrayList<WordTime>()
        var g = 0
        var est = t.estimated
        c.lines.forEachIndexed { li, line ->
            val ws = line.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (ws.isEmpty()) return@forEachIndexed
            val measured = c.wordTimes?.getOrNull(li)?.takeIf { it.size == ws.size }
            if (measured == null) est = true
            val starts = measured ?: run {
                val totalChars = ws.sumOf { it.length + 1 }.toFloat()
                var acc = 0f
                ws.map { w -> (t.starts[li] + (t.ends[li] - t.starts[li]) * acc / totalChars).also { acc += w.length + 1 } }
            }
            var count = 0; var chars = 0
            ws.forEachIndexed { k, w ->
                if (count > 0 && (count >= 4 || chars + w.length > 22)) { g++; count = 0; chars = 0 }
                val st = starts[k]
                val en = if (k + 1 < ws.size) starts[k + 1] else t.ends[li]
                out += WordTime(w, st, max(en, st + 0.08f), key = clean(w) in keys || w.any { it.isDigit() }, g = g)
                count++; chars += w.length + 1
                if (w.last() in ".,;:?!…") { g++; count = 0; chars = 0 }
            }
            if (count > 0) { g++ }
        }
        return out to est
    }

    // ------------------------------------------------------------------ cámara

    private fun v(x: Float, y: Float, z: Float) = listOf(x, y, z)

    /** Cámara de un plano según su tipo semántico, calculada a partir de la pose del sujeto. */
    internal fun camera(
        shot: ShotSpec, start: Float, end: Float, pose: (String, Float) -> Pair<FloatArray, Float>, r: Float,
        blocked: (FloatArray, FloatArray, Float, Float) -> Boolean = { _, _, _, _ -> false }, adjusted: () -> Unit = {},
    ): CameraSpec {
        val dur = end - start
        fun subj(t: Float): Pair<FloatArray, Float> = shot.subject?.let { s ->
            pose(s, t)
        } ?: ((shot.target?.toFloatArray() ?: floatArrayOf(0f, 0f, 0f)) to 0f)
        val base = shot.distance ?: when (shot.type) {
            "general" -> max(26f, r * 9f)
            "cenital" -> max(34f, r * 12f)
            "medio" -> r * 3.2f + 3.5f
            "primer_plano" -> r * 1.9f + 1.4f
            "detalle" -> r * 1.1f + 0.6f
            "seguimiento" -> r * 2.6f + 3f
            "orbital" -> r * 3f + 4f
            "travelling" -> r * 3f + 5f
            "dolly" -> r * 3f + 4f
            "revelacion" -> max(20f, r * 8f)
            else -> r * 3f
        }
        val fov = shot.fov ?: when (shot.type) {
            "general", "revelacion" -> 45f; "cenital" -> 40f; "primer_plano" -> 34f; "detalle" -> 30f
            "seguimiento" -> 50f; "subjetiva" -> 68f; else -> 42f
        }
        fun key(t: Float, p: FloatArray, tg: FloatArray, easing: String = "inOutSine") =
            CameraKey(t.coerceIn(0f, dur), v(p[0], p[1], p[2]), v(tg[0], tg[1], tg[2]), easing = easing)
        fun sampled(step: Float, f: (Float, Float) -> Pair<FloatArray, FloatArray>): List<CameraKey> {
            val n = max(1, (dur / step).toInt())
            return (0..n).map { i -> val lt = dur * i / n; val (p, tg) = f(lt, lt / dur); key(lt, p, tg, "linear") }
        }
        fun build(angleDeg: Float, lift: Float): List<CameraKey> {
        val a = Math.toRadians(angleDeg.toDouble())
        val dx = sin(a).toFloat(); val dz = cos(a).toFloat()
        return when (shot.type) {
            "general" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val k = 1f - 0.08f * (lt / dur)
                key(lt, floatArrayOf(s[0] + dx * base * 0.8f * k / lift, s[1] + base * 0.55f * k * lift, s[2] + dz * base * 0.8f * k / lift), s)
            }
            "cenital" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val h = base * (1f - 0.1f * (lt / dur))
                key(lt, floatArrayOf(s[0] + dx * h * 0.12f, s[1] + h, s[2] + dz * h * 0.12f), s)
            }
            "medio", "primer_plano", "detalle" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val k = 1f - 0.12f * (lt / dur)
                val side = 0.15f * (lt / dur)
                val h = (if (shot.type == "detalle") r * 0.2f else r * 0.45f + 0.4f) + (lift - 1f) * base * 0.6f
                key(lt, floatArrayOf(s[0] + (dx + side * dz) * base * k, s[1] + h, s[2] + (dz - side * dx) * base * k), s)
            }
            "seguimiento" -> sampled(0.5f) { lt, _ ->
                val (s, y) = subj(start + lt); val yr = Math.toRadians(y.toDouble())
                val fx = sin(yr).toFloat(); val fz = cos(yr).toFloat()
                floatArrayOf(s[0] - fx * base, s[1] + base * 0.42f, s[2] - fz * base) to floatArrayOf(s[0] + fx * r * 2f, s[1], s[2] + fz * r * 2f)
            }
            "subjetiva" -> sampled(0.5f) { lt, _ ->
                val (s, y) = subj(start + lt); val yr = Math.toRadians(y.toDouble())
                val fx = sin(yr).toFloat(); val fz = cos(yr).toFloat()
                floatArrayOf(s[0] + fx * r * 0.4f, s[1] + r * 0.5f + 0.3f, s[2] + fz * r * 0.4f) to floatArrayOf(s[0] + fx * 30f, s[1], s[2] + fz * 30f)
            }
            "orbital" -> sampled(0.5f) { lt, u ->
                val (s, _) = subj(start + lt); val ang = a + Math.toRadians((min(110f, 24f * dur) * u).toDouble())
                floatArrayOf(s[0] + sin(ang).toFloat() * base, s[1] + base * 0.35f * lift, s[2] + cos(ang).toFloat() * base) to s
            }
            "travelling" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val slide = (lt / dur - 0.5f) * base * 0.6f
                key(lt, floatArrayOf(s[0] + dx * base + dz * slide, s[1] + r * 0.6f + 0.8f, s[2] + dz * base - dx * slide), floatArrayOf(s[0] + dz * slide * 0.5f, s[1], s[2] - dx * slide * 0.5f), "linear")
            }
            "dolly" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val k = 1.6f - 0.8f * (lt / dur)
                key(lt, floatArrayOf(s[0] + dx * base * k, s[1] + (r * 0.5f + 0.5f) * lift, s[2] + dz * base * k), s)
            }
            "revelacion" -> listOf(0f, dur).map { lt ->
                val (s, _) = subj(start + lt); val u = lt / dur
                val d = base * (0.45f + 0.55f * u); val h = (r * 0.8f + base * 0.6f * u) * lift
                key(lt, floatArrayOf(s[0] + dx * d, s[1] + h, s[2] + dz * d), s, "cinematic")
            }
            else -> listOf(key(0f, floatArrayOf(dx * base, base * 0.4f, dz * base), subj(start).first))
        }
        }
        // Comprueba los keyframes y puntos intermedios (interpolación lineal entre ellos).
        fun clear(keys: List<CameraKey>): Boolean {
            val probes = ArrayList<Pair<Float, FloatArray>>()
            keys.forEachIndexed { i, k ->
                probes += k.t to k.position.toFloatArray()
                keys.getOrNull(i + 1)?.let { n ->
                    for (q in 1..3) {
                        val u = q / 4f
                        probes += (k.t + (n.t - k.t) * u) to FloatArray(3) { c -> k.position[c] + (n.position[c] - k.position[c]) * u }
                    }
                }
            }
            return probes.none { (t, p) -> blocked(p, subj(start + t).first, r, start + t) }
        }
        var keys = build(shot.angle, 1f)
        if (shot.type !in listOf("seguimiento", "subjetiva", "cenital") && !clear(keys)) {
            // Busca el ángulo libre más cercano al pedido y, si no hay, eleva la cámara.
            val tries = listOf(30f, -30f, 60f, -60f, 90f, -90f, 135f, -135f, 180f)
            keys = sequenceOf(1f, 1.6f, 2.4f).flatMap { lift -> (listOf(0f) + tries).asSequence().map { d -> build(shot.angle + d, lift) } }
                .firstOrNull(::clear) ?: build(shot.angle, 2.4f)
            adjusted()
        }
        return CameraSpec(fov = fov, keyframes = keys, dof = if (shot.dof) DofSpec(aperture = 0.22f) else null)
    }

    private fun List<Float>.toFloatArray() = FloatArray(size) { this[it] }

    /** ¿El segmento cámara→sujeto (sin el último tramo de radio [r]) atraviesa la caja [b]? */
    internal fun segmentHitsBox(cam: FloatArray, tgt: FloatArray, r: Float, b: FloatArray): Boolean {
        val dir = FloatArray(3) { tgt[it] - cam[it] }
        val len = kotlin.math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2])
        if (len < 1e-4f) return false
        val tMax = ((len - r) / len).coerceAtLeast(0f)
        var t0 = 0f; var t1 = tMax
        for (k in 0..2) {
            val lo = b[k]; val hi = b[k + 3]
            if (abs(dir[k]) < 1e-6f) { if (cam[k] < lo || cam[k] > hi) return false; continue }
            var a = (lo - cam[k]) / dir[k]; var c = (hi - cam[k]) / dir[k]
            if (a > c) { val tmp = a; a = c; c = tmp }
            t0 = max(t0, a); t1 = min(t1, c)
            if (t0 > t1) return false
        }
        return true
    }
}
