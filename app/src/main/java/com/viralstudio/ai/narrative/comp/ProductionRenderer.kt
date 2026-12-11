package com.viralstudio.ai.narrative.comp

import com.viralstudio.ai.narrative.Actions
import com.viralstudio.ai.narrative.CharacterDrawer
import com.viralstudio.ai.narrative.CharacterPresets
import com.viralstudio.ai.narrative.Face
import com.viralstudio.ai.narrative.Light
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.Pose
import com.viralstudio.ai.narrative.ResolvedCharacter
import com.viralstudio.ai.narrative.Sets
import com.viralstudio.ai.narrative.Subtitles
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Dibuja una [Production] frame a frame. Puro y determinista: sólo depende del frame y de los
 * tiempos REALES de la voz (líneas del [NarrativeTimeline]); lo usan la vista previa, la
 * exportación y las pruebas JVM.
 */
class ProductionRenderer(val timeline: NarrativeTimeline) {
    val project = timeline.project
    val prod: Production = requireNotNull(project.production) { "El proyecto no tiene producción" }
    val plan = ProductionPlan(prod)
    val times = ShotTimes(plan, timeline.starts, timeline.durations, timeline.timings)
    private val cast = HashMap<String, ResolvedCharacter>()

    private fun character(ref: String): ResolvedCharacter = cast.getOrPut(ref) {
        CharacterPresets.resolve(prod.cast[ref] ?: CharacterPresets.ALL[ref] ?: CharacterPresets.ALL.getValue("hombre_adulto"))
    }

    companion object {
        const val REF_Y = -760f
        const val TRANSITION = 0.4f
    }

    fun shotAt(t: Float): Int {
        for (i in times.starts.indices.reversed()) if (t >= times.starts[i]) return i
        return 0
    }

    fun render(g: Gfx, frame: Int) {
        val t = frame.toFloat() / timeline.fps
        val s = shotAt(t)
        val local = t - times.starts[s]
        val tr = prod.shots[s].comp.transition
        if (s > 0 && tr != "corte" && local < TRANSITION) {
            val p = (local / TRANSITION).coerceIn(0f, 1f)
            val e = Actions.smooth(p)
            when (tr) {
                "fundido" -> { drawShot(g, s - 1, times.durations[s - 1] + local); g.beginLayer(e); drawShot(g, s, local); g.endLayer() }
                "negro" -> { drawShot(g, s, local); g.fillRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), Paint.of(Col.withA(Col.BLACK, 1f - e))) }
                "destello" -> { drawShot(g, s, local); g.fillRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), Paint.of(Col.withA(Col.WHITE, 1f - e))) }
                "barrido" -> {
                    val w = g.width.toFloat()
                    g.save(); g.translate(-w * e, 0f); drawShot(g, s - 1, times.durations[s - 1] + local); g.restore()
                    g.save(); g.translate(w * (1f - e), 0f); drawShot(g, s, local); g.restore()
                }
                else -> drawShot(g, s, local)
            }
        } else drawShot(g, s, local)
        val li = timeline.sceneAt(t)
        Subtitles.draw(g, project.subtitles.style, project.subtitles.y, timeline.timings[li].words, t - timeline.starts[li])
    }

    // -----------------------------------------------------------------------------------------
    // Tiempo: claves por fracción o por palabra; cámara lenta
    // -----------------------------------------------------------------------------------------

    private fun keyTime(shot: Int, at: Float, word: String?, delay: Float): Float {
        val d = times.durations[shot]
        val base = word?.let { times.wordTime(shot, it) } ?: (at * d)
        return (base + delay).coerceIn(0f, d)
    }

    private class CamSeg(val t0: Float, val key: CamKey, val type: CameraType)

    private fun camSegs(shot: Int): List<CamSeg> = prod.shots[shot].comp.camera.ifEmpty { listOf(CamKey()) }
        .map { CamSeg(keyTime(shot, it.at, it.word, it.delay), it, CameraType.of(it.type) ?: CameraType.GENERAL) }.sortedBy { it.t0 }

    /** Tiempo de animación: avanza más despacio en los tramos de cámara lenta (la voz NO se ralentiza). */
    private fun animTime(segs: List<CamSeg>, t: Float): Float {
        var acc = 0f; var prev = 0f; var rate = 1f
        for (s in segs) {
            if (s.t0 > t) break
            acc += (s.t0 - prev) * rate; prev = s.t0
            rate = if (s.key.slow < 1f) s.key.slow else if (s.type == CameraType.LENTA) 0.4f else 1f
        }
        return acc + (t - prev) * rate
    }

    private fun ease(name: String, x: Float): Float {
        val p = x.coerceIn(0f, 1f)
        return when (name) {
            "lineal" -> p
            "entrada" -> p * p
            "salida" -> 1f - (1f - p) * (1f - p)
            "rebote" -> Actions.spring01(p * 0.6f, 0.6f).coerceIn(0f, 1.15f)
            else -> Actions.smooth(p)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Elementos
    // -----------------------------------------------------------------------------------------

    private class ElState(
        val el: Element, val x: Float, val y: Float, val scale: Float, val rot: Float, val alpha: Float,
        val pose: Pose, val face: Face, val facing: String, val hold: String?, val glow: Float, val visible: Boolean,
        val ch: ResolvedCharacter?,
    )

    private fun numeric(base: Float, keys: List<Pair<Float, Key>>, ta: Float, pick: (Key) -> Float?): Float {
        var v = base
        var from = base
        for ((kt, k) in keys) {
            val target = pick(k) ?: continue
            if (ta < kt) break
            from = v
            v = from + (target - from) * ease(k.ease, (ta - kt) / max(0.01f, k.blend))
            if (ta - kt < k.blend) { /* en transición */ }
        }
        return v
    }

    private fun poseField(p: Pose, f: Face, name: String): Float = when (name) {
        "rootX" -> p.rootX; "rootY" -> p.rootY; "bodyRot" -> p.bodyRot; "lean" -> p.lean; "headTilt" -> p.headTilt; "headTurn" -> p.headTurn
        "shoulderB" -> p.shoulderB; "elbowB" -> p.elbowB; "shoulderF" -> p.shoulderF; "elbowF" -> p.elbowF
        "hipB" -> p.hipB; "kneeB" -> p.kneeB; "hipF" -> p.hipF; "kneeF" -> p.kneeF
        "gazeX" -> f.gazeX; "gazeY" -> f.gazeY
        "eyeOpen" -> f.eyeOpen; "pupil" -> f.pupil; "browAngle" -> f.browAngle; "browRaise" -> f.browRaise; "smile" -> f.smile
        "mouthOpen" -> f.mouthOpen; "mouthWide" -> f.mouthWide; "blush" -> f.blush; "sweat" -> f.sweat
        else -> 0f
    }

    private fun setField(p: Pose, f: Face, name: String, v: Float) {
        when (name) {
            "rootX" -> p.rootX = v; "rootY" -> p.rootY = v; "bodyRot" -> p.bodyRot = v; "lean" -> p.lean = v; "headTilt" -> p.headTilt = v; "headTurn" -> p.headTurn = v
            "shoulderB" -> p.shoulderB = v; "elbowB" -> p.elbowB = v; "shoulderF" -> p.shoulderF = v; "elbowF" -> p.elbowF = v
            "hipB" -> p.hipB = v; "kneeB" -> p.kneeB = v; "hipF" -> p.hipF = v; "kneeF" -> p.kneeF = v
            "gazeX" -> f.gazeX = v; "gazeY" -> f.gazeY = v
            "eyeOpen" -> f.eyeOpen = v; "pupil" -> f.pupil = v; "browAngle" -> f.browAngle = v; "browRaise" -> f.browRaise = v; "smile" -> f.smile = v
            "mouthOpen" -> f.mouthOpen = v; "mouthWide" -> f.mouthWide = v; "blush" -> f.blush = v; "sweat" -> f.sweat = v
        }
    }

    private fun evalElement(shot: Int, el: Element, t: Float, ta: Float, segs: List<CamSeg>, member: Int = 0): ElState {
        val dur = times.durations[shot]
        val keys = el.keys.map { animTime(segs, keyTime(shot, it.at, it.word, it.delay)) to it }.sortedBy { it.first }
        val seed = prod.seed + el.id.hashCode() + member * 131
        val tm = ta + member * 0.83f
        // Acción vigente
        var action = el.action
        var actionStart = 0f
        var prevAction: String? = null
        for ((kt, k) in keys) if (k.action != null && ta >= kt) { prevAction = action; action = k.action; actionStart = kt }
        var pose = Pose(); var face = Face()
        if (action != null) {
            val o = Actions.eval(action, tm - actionStart, seed, el.seat)
            pose = o.pose; face = o.face
            if (prevAction != null && ta - actionStart < 0.3f) {
                val po = Actions.eval(prevAction, tm - actionStart + 1f, seed, el.seat)
                val b = Actions.smooth((ta - actionStart) / 0.3f)
                pose = po.pose.lerp(pose, b); face = po.face.lerp(face, b)
            }
        }
        el.expression?.let { Face.EXPRESSIONS[it]?.let { e -> face = face.lerp(e, 1f).also { m -> if (face.eyeOpen < 0.1f) m.eyeOpen = face.eyeOpen } } }
        el.pose?.let { name -> Poses.ALL[name]?.forEach { (k, v) -> setField(pose, face, k, v) } }
        if (el.facing == "camara") { pose.headTurn = 0f; face.gazeX = 0f; face.gazeY = 0f }
        // Claves de articulaciones, poses y rasgos
        val names = HashSet<String>()
        for ((_, k) in keys) { names += k.joints.keys; names += k.face.keys; k.pose?.let { Poses.ALL[it]?.keys?.let(names::addAll) } }
        for (n in names) {
            val base = poseField(pose, face, n)
            val v = numeric(base, keys, ta) { k -> k.joints[n] ?: k.face[n] ?: k.pose?.let { Poses.ALL[it]?.get(n) } }
            setField(pose, face, n, v)
        }
        // Expresión por claves
        var expr: Face? = null
        for ((kt, k) in keys) {
            val e = k.expression?.let { Face.EXPRESSIONS[it] } ?: continue
            if (ta < kt) break
            val from = expr ?: face
            expr = from.lerp(e, ease(k.ease, (ta - kt) / max(0.01f, k.blend)))
        }
        expr?.let { e -> val keep = face; face = e.also { if (keep.mouthOpen > it.mouthOpen) it.mouthOpen = keep.mouthOpen } }
        // re-aplicar rasgos explícitos de claves (prevalecen sobre la expresión)
        for (n in names.filter { it in CompCatalog.FACE }) setField(pose, face, n, numeric(poseField(pose, face, n), keys, ta) { k -> k.face[n] })
        if (el.seat > 0f) Actions.seat(pose, el.seat)
        // Parpadeo y respiración deterministas
        if (action == null || action !in setOf("dormir")) {
            val period = 3.1f + (abs(seed) % 17) / 10f
            if (((t + (abs(seed) % 7) * 0.37f) % period) < 0.12f) face.eyeOpen *= 0.05f
            pose.breath *= 1f + 0.012f * sin(t * 6.283f / 3.6f + seed)
        }
        val x = numeric(el.x, keys, ta) { it.x }
        val y = numeric(el.y, keys, ta) { it.y }
        val sc = numeric(el.scale, keys, ta) { it.scale }
        val rot = numeric(el.rot, keys, ta) { it.rot }
        val alpha = numeric(el.alpha, keys, ta) { it.alpha }
        val glow = numeric(el.glow, keys, ta) { it.glow }
        face.screenGlow = max(face.screenGlow, glow)
        var facing = el.facing
        var hold = el.hold
        for ((kt, k) in keys) if (ta >= kt) { k.facing?.let { facing = it }; k.hold?.let { hold = if (it == "nada") null else it } }
        if (facing == "camara") pose.headTurn = pose.headTurn.coerceIn(-1f, 1f)
        val appear = el.appearWord?.let { keyTime(shot, 0f, it, 0f) } ?: (el.appear * dur)
        val visible = t >= appear && t <= el.vanish * dur + 0.001f
        val ch = when (el.kind) {
            "actor" -> character(el.ref ?: "hombre_adulto")
            "crowd" -> { val list = el.variety.ifEmpty { listOf(el.ref ?: "hombre_adulto") }; character(list[member % list.size]) }
            else -> null
        }
        return ElState(el, x, y, sc, rot, alpha, pose, face, facing, hold, glow, visible, ch)
    }

    /** Punto del mundo de un elemento (para la cámara y los overlays). */
    private fun point(st: ElState, part: String, topDown: Boolean): Pair<Float, Float> {
        val ch = st.ch
        if (ch == null) return st.x to (st.y - (if (st.el.kind == "prop") 120f * st.scale else 0f))
        val s = ch.bodyScale * st.scale
        val dir = if (st.facing == "izquierda") -1f else 1f
        if (topDown) return st.x to (st.y + when (part) { "cuerpo" -> 360f; "pies" -> 760f; "mano" -> 300f; else -> 0f } * s)
        return when (part) {
            "cuerpo" -> st.x to (st.y + (st.pose.rootY - 380f) * s)
            "pies" -> st.x to st.y
            "mano" -> { val (hx, hy) = CharacterDrawer.frontHand(ch, st.pose); (st.x + (st.pose.rootX + hx) * s * dir) to (st.y + (st.pose.rootY + hy) * s) }
            else -> { val (hx, hy) = CharacterDrawer.headCenter(ch, st.pose); (st.x + (st.pose.rootX + hx) * s * dir) to (st.y + (st.pose.rootY + hy) * s) }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Cámara
    // -----------------------------------------------------------------------------------------

    private class Cam(val x: Float, val y: Float, val zoom: Float, val rot: Float, val type: CameraType, val handheld: Float)

    private fun framing(shot: Int, seg: CamSeg, t: Float, states: Map<String, ElState>, topDown: Boolean): Cam {
        val k = seg.key
        val type = seg.type
        val target = k.target?.let { states[it] }
        val (fx, fy) = target?.let { point(it, k.part, topDown) } ?: (0f to REF_Y)
        var zoom = k.zoom ?: type.zoom
        var cx: Float; var cy: Float
        when (type) {
            CameraType.GENERAL, CameraType.COMPARACION -> { cx = fx * 0.4f; cy = if (topDown) fy else REF_Y + (fy - REF_Y) * 0.15f }
            CameraType.MEDIO, CameraType.LENTA, CameraType.SEGUIMIENTO -> { cx = fx; cy = fy + (if (k.part == "cabeza") 190f else 0f) }
            CameraType.ESCONDIDA -> { cx = fx; cy = fy + 230f }
            else -> { cx = fx; cy = fy + (if (type == CameraType.PRIMER_PLANO && k.part == "cabeza") 40f else 0f) }
        }
        cx += k.dx; cy += k.dy
        val end = segEnd(shot, seg)
        val p = ((t - seg.t0) / max(0.3f, end - seg.t0)).coerceIn(0f, 1f)
        val e = Actions.smooth(p)
        when (k.move) {
            "acercar" -> zoom *= 1f + 0.18f * e
            "alejar" -> zoom *= 1.2f - 0.2f * e
            "paneo_izq" -> cx += 220f / zoom * (1f - 2f * e)
            "paneo_der" -> cx -= 220f / zoom * (1f - 2f * e)
            "subir" -> cy += 240f / zoom * (1f - 2f * e)
            "bajar" -> cy -= 240f / zoom * (1f - 2f * e)
        }
        if (type == CameraType.REVELACION) zoom = zoom + (1.05f - zoom) * Actions.smooth(((t - seg.t0) / 2.2f).coerceIn(0f, 1f))
        if (type == CameraType.ESCONDIDA) zoom *= 1f + 0.02f * sin(t * 0.9f)
        val hh = when (type) { CameraType.ESCONDIDA -> 1f; CameraType.SUBJETIVA -> 0.8f; CameraType.SEGUIMIENTO -> 0.45f; else -> 0.12f }
        return Cam(cx, cy, zoom, 0f, type, hh)
    }

    private fun segEnd(shot: Int, seg: CamSeg): Float {
        val segs = camSegs(shot)
        val i = segs.indexOfFirst { it === seg || (it.t0 == seg.t0 && it.key == seg.key) }
        return if (i >= 0 && i + 1 < segs.size) segs[i + 1].t0 else times.durations[shot]
    }

    private fun camera(shot: Int, segs: List<CamSeg>, t: Float, statesAt: (Float) -> Map<String, ElState>, states: Map<String, ElState>, topDown: Boolean): Cam {
        val i = segs.indexOfLast { it.t0 <= t }.coerceAtLeast(0)
        val seg = segs[i]
        var cam = framing(shot, seg, t, states, topDown)
        if (!seg.key.cut && i > 0) {
            val p = ((t - seg.t0) / max(0.1f, seg.key.travel)).coerceIn(0f, 1f)
            if (p < 1f) {
                val prev = framing(shot, segs[i - 1], seg.t0, statesAt(seg.t0), topDown)
                val e = Actions.smooth(p)
                cam = Cam(prev.x + (cam.x - prev.x) * e, prev.y + (cam.y - prev.y) * e, prev.zoom + (cam.zoom - prev.zoom) * e, 0f, cam.type, cam.handheld)
            }
        }
        // Cámara en mano (determinista)
        val h = cam.handheld
        var cx = cam.x + h * (9f * sin(t * 1.7f) + 4f * sin(t * 4.3f + 1f))
        var cy = cam.y + h * (7f * sin(t * 1.3f + 2f) + 3f * sin(t * 5.1f))
        val rot = h * 0.35f * sin(t * 1.1f)
        val halfW = 540f / cam.zoom; val halfH = 960f / cam.zoom
        cx = cx.coerceIn(-1850f + halfW, 1850f - halfW)
        cy = cy.coerceIn(-2350f + halfH, 860f - halfH)
        return Cam(cx, cy, cam.zoom, rot, cam.type, h)
    }

    // -----------------------------------------------------------------------------------------
    // Dibujo del plano
    // -----------------------------------------------------------------------------------------

    private fun lightAt(shot: Int, comp: ShotComp, t: Float, stage: StageDef): Light {
        val base = Sets.lightFor(comp.time, stage.interior, comp.mood)
        if (comp.light.isEmpty()) return base
        val ks = comp.light.map { keyTime(shot, it.at, it.word, 0f) to it }.sortedBy { it.first }
        var tint = base.tint; var exp = base.exposure
        for ((kt, k) in ks) {
            if (t < kt) break
            val e = Actions.smooth((t - kt) / 0.6f)
            tint = Col.mix(tint, Col.mul(base.tint, Col.hex(k.tint)), e); exp += (k.exposure - exp) * e
        }
        return Light(tint, exp)
    }

    fun drawShot(g: Gfx, shot: Int, t0: Float) {
        val t = t0.coerceIn(0f, times.durations[shot])
        val comp = prod.shots[shot].comp
        val stage = Stages.of(comp.stage) ?: Stages.of("estudio")!!
        val segs = camSegs(shot)
        val ta = animTime(segs, t)
        val light = lightAt(shot, comp, t, stage)
        fun statesAt(tt: Float): Map<String, ElState> {
            val tta = animTime(segs, tt)
            return comp.elements.associate { it.id to evalElement(shot, it, tt, tta, segs) }
        }
        val states = statesAt(t)
        val cam = camera(shot, segs, t, ::statesAt, states, stage.topDown)
        val ctx = StageCtx(ta, comp.time, light, prod.seed + shot, comp.scroll)
        val k = g.width / 1080f

        g.fillRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), Paint.of(Col.BLACK))
        drawWorld(g, shot, comp, stage, ctx, cam, states, t, ta, segs, light, k, zFilter = { true })

        // Primer término de la cámara escondida: follaje desenfocado que se mece
        if (cam.type == CameraType.ESCONDIDA) foliage(g, t, k)
        drawOverlays(g, shot, comp, stage, ctx, cam, states, t, ta, segs, light, k)
    }

    private fun drawWorld(g: Gfx, shot: Int, comp: ShotComp, stage: StageDef, ctx: StageCtx, cam: Cam, states: Map<String, ElState>,
                          t: Float, ta: Float, segs: List<CamSeg>, light: Light, k: Float, zFilter: (Float) -> Boolean, extraZoom: Float = 1f, cx: Float = 0f, cy: Float = 0f) {
        fun world(depth: Float, body: () -> Unit) {
            g.save()
            if (extraZoom != 1f) { g.translate(cx, cy); g.scale(extraZoom, extraZoom); g.translate(-cx, -cy) }
            g.translate(g.width / 2f, g.height / 2f)
            if (cam.rot != 0f) g.rotate(cam.rot)
            val z = (1f + (cam.zoom - 1f) * depth) * k
            g.scale(z, z)
            g.translate(-(cam.x * depth), -(REF_Y + (cam.y - REF_Y) * depth))
            body()
            g.restore()
        }
        for (layer in stage.layers.filter { it.depth <= 1f }) world(layer.depth) { layer.draw(g, ctx) }
        val ordered = comp.elements.sortedBy { it.z }
        for (el in ordered) {
            if (!zFilter(el.z)) continue
            val st = states.getValue(el.id)
            if (!st.visible || st.alpha <= 0.01f) continue
            world(el.z) {
                if (st.alpha < 1f) g.beginLayer(st.alpha)
                when (el.kind) {
                    "actor" -> drawActor(g, st, st.x, st.y, t, light, stage.topDown)
                    "crowd" -> for (m in 0 until el.count) {
                        val ms = evalElement(shot, el, t, ta, segs, m)
                        drawActor(g, ms, el.x + m * el.spacing, ms.y, t, light, stage.topDown)
                    }
                    "prop" -> { g.save(); g.translate(st.x, st.y); if (st.rot != 0f) g.rotate(st.rot); g.scale(st.scale, st.scale); CompProps.draw(g, el.ref ?: "caja", ta, light, el.on, el.value); g.restore() }
                    "bubble" -> drawBubble(g, shot, el, st, states, t, stage.topDown)
                    "text" -> g.text(el.text ?: "", st.x, st.y, TextStyle(64f * st.scale, Col.WHITE, bold = true, align = 0.5f, outline = Col.BLACK, outlineWidth = 8f))
                }
                if (st.alpha < 1f) g.endLayer()
            }
        }
        for (layer in stage.layers.filter { it.depth > 1f }) world(layer.depth) { layer.draw(g, ctx) }
    }

    private fun drawActor(g: Gfx, st: ElState, x: Float, y: Float, t: Float, light: Light, topDown: Boolean) {
        val ch = st.ch ?: return
        val s = ch.bodyScale * st.scale
        if (topDown) { drawTopDown(g, st, ch, x, y, s, light); return }
        if (st.el.seat <= 0f) g.fillEllipse(x, y + 6f, 130f * s, 20f * s, Paint.of(Col.withA(Col.BLACK, 0.22f)))
        g.save()
        g.translate(x, y)
        g.scale(if (st.facing == "izquierda") -s else s, s)
        CharacterDrawer.draw(g, ch, st.pose, st.face, light)
        val (hx, hy) = CharacterDrawer.frontHand(ch, st.pose)
        if ("reloj_pulsera" in st.el.wear) {
            // muñeca: un poco antes de la mano, sobre el antebrazo
            val a = Math.toRadians((st.pose.shoulderF + st.pose.lean + st.pose.elbowF).toDouble()).toFloat()
            g.save(); g.translate(st.pose.rootX + hx - 26f * sin(a), st.pose.rootY + hy + 26f * cos(a)); g.rotate(-(st.pose.shoulderF + st.pose.elbowF)); g.scale(1.1f, 1.1f)
            CompProps.draw(g, "reloj_pulsera", t, light); g.restore()
        }
        st.hold?.let { h ->
            g.save(); g.translate(st.pose.rootX + hx, st.pose.rootY + hy + 12f)
            if (st.pose.bodyRot != 0f) g.rotate(-st.pose.bodyRot)
            g.scale(0.9f, 0.9f)
            CompProps.draw(g, h, t, light, on = true); g.restore()
        }
        g.restore()
        if (st.glow > 0f) {
            val (px, py) = point(st, "cabeza", false)
            g.fillCircle(px, py + 40f, 200f * s, Paint.glow(px, py + 40f, 200f * s, Col.withA(Col.hex("#8fd0ff"), 0.22f * st.glow)))
        }
    }

    /** Persona acostada vista desde arriba: cabeza de frente en la almohada, cuerpo bajo la manta. */
    private fun drawTopDown(g: Gfx, st: ElState, ch: ResolvedCharacter, x: Float, y: Float, s: Float, light: Light) {
        g.save(); g.translate(x, y); g.scale(s, s)
        val top = light.lit(ch.topColor)
        val skin = light.lit(ch.skin)
        // hombros y brazos sobre la manta
        g.fill(VPath().roundRect(-150f, 60f, 300f, 200f, 90f), Paint.of(top))
        val blanket = light.lit(Col.hex("#5b7fd6"))
        g.fill(VPath().moveTo(-270f, 210f).quadTo(0f, 170f, 270f, 210f).lineTo(270f, 900f).lineTo(-270f, 900f).close(), Paint.Radial(-60f, 300f, 800f, intArrayOf(Col.lighter(blanket, 0.12f), blanket, Col.darker(blanket, 0.15f)), floatArrayOf(0f, 0.6f, 1f)))
        g.stroke(VPath().moveTo(-270f, 210f).quadTo(0f, 170f, 270f, 210f), Paint.of(Col.lighter(blanket, 0.3f)), 22f)
        for (sx in floatArrayOf(-1f, 1f)) {
            g.fill(VPath().roundRect(sx * 150f - 40f, 120f, 80f, 260f, 40f), Paint.of(top))
            g.fillCircle(sx * 150f, 390f, 36f, Paint.of(skin))
        }
        // cabeza (de frente, mirando al techo = a la cámara)
        val p = st.pose.copy(headTurn = 0f, headTilt = 0f, lean = 0f)
        g.save(); g.translate(0f, -10f); g.scale(1.25f, 1.25f)
        CharacterDrawer.drawHeadOnly(g, ch, p, st.face, light)
        g.restore()
        g.restore()
    }

    private fun drawBubble(g: Gfx, shot: Int, el: Element, st: ElState, states: Map<String, ElState>, t: Float, topDown: Boolean) {
        val parent = el.parent?.let { states[it] }
        val (hx, hy) = parent?.let { point(it, "cabeza", topDown) } ?: (st.x to st.y)
        val appear = el.appearWord?.let { keyTime(shot, 0f, it, 0f) } ?: (el.appear * times.durations[shot])
        val k = Actions.spring01(t - appear, 0.45f).coerceIn(0f, 1.1f)
        val bx = hx + el.x; val by = hy + el.y
        val sz = el.scale
        val white = Paint.of(Col.hex("#ffffff")); val edge = Paint.of(Col.hex("#2b2f36"))
        if (el.text == null) {
            // nube de pensamiento VACÍA (el chiste: no hay nada dentro)
            val dots = listOf(Triple(hx + el.x * 0.25f, hy + el.y * 0.25f, 16f), Triple(hx + el.x * 0.5f, hy + el.y * 0.5f, 26f))
            dots.forEachIndexed { i, (dx, dy, r) -> if (k > 0.25f * (i + 1)) { g.fillCircle(dx, dy, r * k, white); g.stroke(VPath().ellipse(dx, dy, r * k, r * k), edge, 5f) } }
            if (k > 0.6f) {
                val kk = ((k - 0.6f) / 0.5f).coerceIn(0f, 1.05f)
                // nube clásica: círculos solapados con borde
                val puffs = listOf(floatArrayOf(-120f, 10f, 80f), floatArrayOf(-50f, -50f, 95f), floatArrayOf(55f, -55f, 100f), floatArrayOf(130f, 5f, 80f), floatArrayOf(60f, 55f, 85f), floatArrayOf(-55f, 55f, 85f))
                for (pf in puffs) g.fillCircle(bx + pf[0] * kk * sz, by + pf[1] * kk * sz, (pf[2] + 9f / sz) * kk * sz, edge)
                for (pf in puffs) g.fillCircle(bx + pf[0] * kk * sz, by + pf[1] * kk * sz, pf[2] * kk * sz, white)
            }
        } else {
            val st2 = TextStyle(58f, Col.hex("#1d1d1d"), bold = true, align = 0.5f)
            val w = g.measure(el.text, st2) + 80f
            g.save(); g.translate(bx, by); g.scale(k, k)
            g.fill(VPath().roundRect(-w / 2, -70f, w, 120f, 50f), white)
            g.fill(VPath().moveTo(-30f, 46f).lineTo(-70f, 110f).lineTo(10f, 48f).close(), white)
            g.stroke(VPath().roundRect(-w / 2, -70f, w, 120f, 50f), edge, 5f)
            g.text(el.text, 0f, 10f, st2)
            g.restore()
        }
    }

    /** Hojas desenfocadas en los bordes (cámara escondida). */
    private fun foliage(g: Gfx, t: Float, k: Float) {
        val w = g.width.toFloat(); val h = g.height.toFloat()
        val leaves = listOf(
            floatArrayOf(-0.05f, 0.18f, 0.22f, 0.3f), floatArrayOf(-0.08f, 0.55f, 0.26f, 0.42f), floatArrayOf(0.02f, 0.92f, 0.3f, 0.26f),
            floatArrayOf(1.06f, 0.25f, 0.24f, 0.36f), floatArrayOf(1.08f, 0.68f, 0.28f, 0.42f), floatArrayOf(0.5f, 1.06f, 0.5f, 0.16f),
            floatArrayOf(0.28f, 1.02f, 0.24f, 0.14f), floatArrayOf(0.8f, 1.03f, 0.26f, 0.15f),
        )
        for ((i, l) in leaves.withIndex()) {
            val sway = 14f * k * sin(t * 1.2f + i * 1.7f)
            val cx = l[0] * w + sway; val cy = l[1] * h + sway * 0.4f
            val rx = l[2] * w; val ry = l[3] * h * 0.5f
            g.fill(VPath().ellipse(cx, cy, rx * 1.15f, ry * 1.15f), Paint.of(Col.withA(Col.hex("#16301a"), 0.35f)))
            g.fill(VPath().ellipse(cx, cy, rx, ry), Paint.Radial(cx, cy, max(rx, ry), intArrayOf(Col.withA(Col.hex("#2f5a2a"), 0.95f), Col.withA(Col.hex("#1e3d1d"), 0.9f), Col.withA(Col.hex("#1e3d1d"), 0f)), floatArrayOf(0f, 0.75f, 1f)))
        }
    }

    // -----------------------------------------------------------------------------------------
    // Overlays (texto en pantalla, REC, cronómetro, lupa, destellos…)
    // -----------------------------------------------------------------------------------------

    private fun screenOf(cam: Cam, wx: Float, wy: Float, z: Float, g: Gfx, k: Float): Pair<Float, Float> {
        val zz = (1f + (cam.zoom - 1f) * z) * k
        val ox = cam.x * z; val oy = REF_Y + (cam.y - REF_Y) * z
        val dx = (wx - ox) * zz; val dy = (wy - oy) * zz
        val r = Math.toRadians(cam.rot.toDouble())
        return (g.width / 2f + dx * cos(r).toFloat() - dy * sin(r).toFloat()) to (g.height / 2f + dx * sin(r).toFloat() + dy * cos(r).toFloat())
    }

    private fun drawOverlays(g: Gfx, shot: Int, comp: ShotComp, stage: StageDef, ctx: StageCtx, cam: Cam, states: Map<String, ElState>,
                             t: Float, ta: Float, segs: List<CamSeg>, light: Light, k: Float) {
        val dur = times.durations[shot]
        val w = g.width.toFloat(); val h = g.height.toFloat()
        // Viñeta suave siempre (look cinematográfico)
        g.fill(VPath().rect(0f, 0f, w, h), Paint.Radial(w / 2, h / 2, h * 0.78f, intArrayOf(Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, 0.38f)), floatArrayOf(0f, 0.62f, 1f)))
        for (o in comp.overlays) {
            val a0 = keyTime(shot, o.at, o.word, 0f)
            val a1 = o.until * dur
            if (t < a0 || t > a1) continue
            val lt = t - a0
            val fade = min(1f, lt / 0.25f) * min(1f, (a1 - t) / 0.25f).coerceAtLeast(0f)
            val tgt = o.target?.let { states[it] }?.let { st -> screenOf(cam, point(st, o.part, stage.topDown).first, point(st, o.part, stage.topDown).second, st.el.z, g, k) }
            val ox = tgt?.first ?: (o.x * w); val oy = tgt?.second ?: (o.y * h)
            when (o.kind) {
                "label" -> {
                    val st = TextStyle(46f * k * o.size, Col.WHITE, bold = true, align = 0f)
                    val text = (o.text ?: "").uppercase()
                    val tw = g.measure(text, st)
                    val slide = (1f - Actions.smooth(lt / 0.35f)) * -80f * k
                    g.beginLayer(fade)
                    val bx = 0.07f * w + slide; val by = o.y * h
                    g.fillRect(bx, by - 62f * k, tw + 70f * k, 92f * k, Paint.of(Col.withA(Col.hex("#0c0c0c"), 0.82f)))
                    g.fillRect(bx, by - 62f * k, 10f * k, 92f * k, Paint.of(Col.hex("#f2c230")))
                    g.text(text, bx + 40f * k, by + 2f * k, st)
                    g.endLayer()
                }
                "rec" -> {
                    g.beginLayer(0.92f)
                    val blink = ((t * 1.6f) % 1f) < 0.62f
                    if (blink) g.fillCircle(0.1f * w, 0.075f * h, 18f * k, Paint.of(Col.hex("#ff3b30")))
                    g.text("REC", 0.1f * w + 34f * k, 0.075f * h + 16f * k, TextStyle(44f * k, Col.WHITE, bold = true))
                    val tc = t + o.value
                    val s = tc.toInt()
                    g.text("%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60), 0.9f * w, 0.075f * h + 16f * k, TextStyle(40f * k, Col.WHITE, bold = true, align = 1f))
                    val m = 40f * k; val L = 70f * k; val p = Paint.of(Col.withA(Col.WHITE, 0.85f))
                    for ((cx, cy, sx, sy) in listOf(floatArrayOf(m, m + 0.11f * h, 1f, 1f), floatArrayOf(w - m, m + 0.11f * h, -1f, 1f), floatArrayOf(m, h - m - 0.02f * h, 1f, -1f), floatArrayOf(w - m, h - m - 0.02f * h, -1f, -1f)).map { arr -> arr }) {
                        g.line(cx, cy, cx + L * sx, cy, p, 5f * k); g.line(cx, cy, cx, cy + L * sy, p, 5f * k)
                    }
                    g.endLayer()
                }
                "timer" -> {
                    val to = o.to ?: o.value
                    val q = ((t - a0) / max(0.2f, a1 - a0 - 0.3f)).coerceIn(0f, 1f)
                    val v = o.value + (to - o.value) * Actions.smooth(q)
                    val secs = (v * 60f).toInt()
                    val text = "%02d:%02d".format(secs / 60, secs % 60)
                    val st = TextStyle(84f * k * o.size, Col.WHITE, bold = true, align = 0.5f)
                    val tw = g.measure("00:00", st) + 60f * k
                    g.beginLayer(fade)
                    g.fill(VPath().roundRect(ox - tw / 2, oy - 76f * k, tw, 110f * k, 22f * k), Paint.of(Col.withA(Col.hex("#0c0c0c"), 0.78f)))
                    g.text(text, ox, oy + 4f * k, st)
                    o.text?.let { g.text(it.uppercase(), ox, oy + 74f * k, TextStyle(32f * k, Col.hex("#d6d6d6"), bold = true, align = 0.5f, outline = Col.BLACK, outlineWidth = 5f * k)) }
                    g.endLayer()
                }
                "letterbox" -> {
                    val e = Actions.smooth(lt / 0.5f) * min(1f, (a1 - t) / 0.4f).coerceAtLeast(0f)
                    val bh = 0.1f * h * e
                    g.fillRect(0f, 0f, w, bh, Paint.of(Col.BLACK)); g.fillRect(0f, h - bh, w, bh, Paint.of(Col.BLACK))
                }
                "glint" -> {
                    val r = (90f + 60f * sin(lt * 5f)) * k * o.size * cam.zoom / 3f
                    val a = (Actions.spring01(lt, 0.3f) * (1f - ((lt - 1.8f) / 0.9f).coerceIn(0f, 1f))).coerceIn(0f, 1f)
                    if (a > 0f) {
                        g.fillCircle(ox, oy, r * 1.6f, Paint.glow(ox, oy, r * 1.6f, Col.withA(Col.hex("#fff6c8"), 0.7f * a)))
                        g.save(); g.translate(ox, oy); g.rotate(lt * 40f)
                        val star = VPath().moveTo(0f, -r * 1.4f).quadTo(r * 0.12f, -r * 0.12f, r * 1.4f, 0f).quadTo(r * 0.12f, r * 0.12f, 0f, r * 1.4f).quadTo(-r * 0.12f, r * 0.12f, -r * 1.4f, 0f).quadTo(-r * 0.12f, -r * 0.12f, 0f, -r * 1.4f).close()
                        g.fill(star, Paint.of(Col.withA(Col.WHITE, a)))
                        g.restore()
                    }
                }
                "notif" -> {
                    val st = TextStyle(44f * k * o.size, Col.hex("#141414"), bold = true, align = 0.5f)
                    val text = o.text ?: ""
                    val tw = g.measure(text, st) + 110f * k
                    val pop = Actions.spring01(lt, 0.35f)
                    g.beginLayer(fade)
                    g.save(); g.translate(ox, oy); g.scale(pop, pop)
                    g.fill(VPath().roundRect(-tw / 2, -54f * k, tw, 96f * k, 48f * k), Paint.of(Col.withA(Col.WHITE, 0.95f)))
                    g.fillCircle(-tw / 2 + 48f * k, -6f * k, 18f * k, Paint.of(Col.hex("#9aa4ae")))
                    g.text(text, 22f * k, 10f * k, st)
                    g.restore()
                    g.endLayer()
                }
                "lens" -> {
                    // Lupa: máscara circular; dentro, el elemento observado ([focus]) ampliado
                    val r = 150f * k * o.size * cam.zoom / 1.3f
                    val zoomIn = if (o.value > 0f) o.value else 2.2f
                    val holderZ = o.target?.let { states[it]?.el?.z } ?: 1.5f
                    val focus = o.focus?.let { states[it] }
                    val (fx, fy) = focus?.let { st -> point(st, "cabeza", stage.topDown).let { (px, py) -> screenOf(cam, px, py - 10f, st.el.z, g, k) } } ?: (ox to oy)
                    // la mano sujeta el mango; el cristal queda por encima de la mano
                    val hx0 = ox; val hy0 = oy
                    val ox = hx0 - r * 0.35f; val oy = hy0 - r * 1.25f
                    g.line(hx0 + r * 0.1f, hy0 + r * 0.35f, ox + r * 0.55f, oy + r * 0.78f, Paint.of(Col.hex("#5a3a22")), 34f * k * cam.zoom / 1.3f)
                    g.save()
                    g.clipPath(VPath().ellipse(ox, oy, r, r))
                    g.fillRect(0f, 0f, w, h, Paint.of(Col.BLACK))
                    g.save(); g.translate(ox - fx, oy - fy)
                    drawWorld(g, shot, comp, stage, ctx, cam, states, t, ta, segs, light, k, zFilter = { it < holderZ - 0.01f }, extraZoom = zoomIn, cx = fx, cy = fy)
                    g.restore()
                    g.fill(VPath().ellipse(ox, oy, r, r), Paint.Radial(ox - r * 0.3f, oy - r * 0.3f, r * 1.4f, intArrayOf(Col.withA(Col.WHITE, 0.22f), Col.withA(Col.WHITE, 0f)), floatArrayOf(0f, 1f)))
                    g.restore()
                    g.stroke(VPath().ellipse(ox, oy, r, r), Paint.of(Col.hex("#2f343d")), 20f * k * cam.zoom / 1.3f)
                }
                "flash" -> g.fillRect(0f, 0f, w, h, Paint.of(Col.withA(Col.WHITE, (1f - lt / 0.35f).coerceIn(0f, 1f) * 0.85f)))
                "vignette" -> g.fill(VPath().rect(0f, 0f, w, h), Paint.Radial(w / 2, h / 2, h * 0.7f, intArrayOf(Col.withA(Col.BLACK, 0f), Col.withA(Col.BLACK, 0.7f * fade)), floatArrayOf(0.45f, 1f)))
                "title", "card" -> {
                    val st = TextStyle((if (o.kind == "title") 84f else 56f) * k * o.size, Col.WHITE, bold = true, align = 0.5f, outline = Col.withA(Col.BLACK, 0.8f), outlineWidth = 8f * k)
                    g.beginLayer(fade)
                    if (o.kind == "card") { val tw = g.measure(o.text ?: "", st) + 90f * k; g.fill(VPath().roundRect(ox - tw / 2, oy - 80f * k, tw, 120f * k, 18f * k), Paint.of(Col.withA(Col.hex("#0c0c0c"), 0.8f))) }
                    g.text(o.text ?: "", ox, oy, st)
                    g.endLayer()
                }
            }
        }
    }
}
