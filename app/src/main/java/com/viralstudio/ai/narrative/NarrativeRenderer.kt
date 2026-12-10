package com.viralstudio.ai.narrative

import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.narrative.draw.Col
import com.viralstudio.ai.narrative.draw.Gfx
import com.viralstudio.ai.narrative.draw.Paint
import com.viralstudio.ai.narrative.draw.TextStyle
import com.viralstudio.ai.narrative.draw.VPath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Línea de tiempo: duración de cada escena (de la narración medida, de la estimación o del
 * campo `duration`) y su inicio.
 */
class NarrativeTimeline(val project: NarrativeProject, timings: List<SceneTiming>? = null) {
    val timings: List<SceneTiming> = timings ?: project.scenes.map { s ->
        if (s.narration.isBlank()) SceneTiming(s.duration ?: 2f, emptyList(), measured = false)
        else Narration.estimate(s.narration, project.voice.rate)
    }
    val durations: List<Float> = project.scenes.mapIndexed { i, s -> max(s.duration ?: 0f, this.timings[i].duration).coerceAtLeast(if (project.production != null) 0.2f else 1f) }
    val starts: List<Float> = durations.runningFold(0f) { a, d -> a + d }.dropLast(1)
    val totalSeconds: Float = durations.sum()
    val fps get() = project.fps
    val totalFrames: Int get() = (totalSeconds * fps).toInt().coerceAtLeast(1)

    init {
        require(this.timings.size == project.scenes.size) { "Hay ${this.timings.size} tiempos de narración para ${project.scenes.size} escenas" }
    }

    fun sceneAt(t: Float): Int {
        for (i in starts.indices.reversed()) if (t >= starts[i]) return i
        return 0
    }
}

/** Cámara virtual 2D: centro del mundo, zoom y giro (temblor). */
data class Cam(val x: Float, val y: Float, val zoom: Float, val rot: Float = 0f)

/**
 * Dibuja cualquier frame de un [NarrativeProject]. Puro y determinista (sólo depende del frame):
 * lo usan la vista previa, la exportación y las pruebas JVM.
 */
class NarrativeRenderer(val timeline: NarrativeTimeline) {
    private val project = timeline.project
    private val cast: Map<String, ResolvedCharacter> = project.cast.mapValues { CharacterPresets.resolve(it.value) }

    companion object {
        const val REF_X = 0f
        const val REF_Y = -760f
        const val TRANSITION = 0.45f
    }

    private val production: com.viralstudio.ai.narrative.comp.ProductionRenderer? =
        if (project.production != null) com.viralstudio.ai.narrative.comp.ProductionRenderer(timeline) else null

    fun render(g: Gfx, frame: Int) {
        production?.let { it.render(g, frame); return }
        val t = frame.toFloat() / timeline.fps
        val i = timeline.sceneAt(t)
        val local = t - timeline.starts[i]
        val scene = project.scenes[i]
        val half = TRANSITION / 2
        // Transición de entrada de la escena i (centrada en su inicio)
        if (i > 0 && scene.transition != "corte" && local < half) {
            transition(g, scene.transition, i - 1, timeline.durations[i - 1] + local, i, local, (local + half) / TRANSITION)
        } else if (i + 1 < project.scenes.size && project.scenes[i + 1].transition != "corte" && timeline.durations[i] - local < half) {
            val nl = local - timeline.durations[i]
            transition(g, project.scenes[i + 1].transition, i, local, i + 1, nl, (nl + half) / TRANSITION)
        } else {
            drawScene(g, i, local)
        }
        // Subtítulos (siempre de la escena que se está narrando)
        Subtitles.draw(g, project.subtitles.style, project.subtitles.y, timeline.timings[i].words, local)
    }

    private fun transition(g: Gfx, type: String, a: Int, ta: Float, b: Int, tb: Float, p0: Float) {
        val p = p0.coerceIn(0f, 1f)
        val e = Actions.smooth(p)
        val w = g.width.toFloat()
        when (type) {
            "fundido" -> {
                drawScene(g, a, ta)
                g.beginLayer(e); drawScene(g, b, tb); g.endLayer()
            }
            "negro" -> {
                if (p < 0.5f) { drawScene(g, a, ta); g.fillRect(0f, 0f, w, g.height.toFloat(), Paint.of(Col.withA(Col.BLACK, p * 2f))) }
                else { drawScene(g, b, tb); g.fillRect(0f, 0f, w, g.height.toFloat(), Paint.of(Col.withA(Col.BLACK, (1f - p) * 2f))) }
            }
            "barrido" -> {
                g.save(); g.translate(-w * e, 0f); drawScene(g, a, ta); g.restore()
                g.save(); g.translate(w * (1f - e), 0f); drawScene(g, b, tb); g.restore()
                val blur = 1f - abs(p - 0.5f) * 2f
                g.fillRect(0f, 0f, w, g.height.toFloat(), Paint.of(Col.withA(Col.WHITE, 0.12f * blur)))
            }
            "zoom" -> {
                if (p < 0.5f) {
                    val z = 1f + 1.6f * e * e
                    g.save(); g.translate(w / 2, g.height / 2f); g.scale(z, z); g.translate(-w / 2, -g.height / 2f); drawScene(g, a, ta); g.restore()
                } else {
                    val z = 1f + 0.5f * (1f - e)
                    g.save(); g.translate(w / 2, g.height / 2f); g.scale(z, z); g.translate(-w / 2, -g.height / 2f); drawScene(g, b, tb); g.restore()
                }
                g.fillRect(0f, 0f, w, g.height.toFloat(), Paint.of(Col.withA(Col.WHITE, 0.5f * (1f - abs(p - 0.5f) * 2f))))
            }
            "destello" -> {
                if (p < 0.5f) drawScene(g, a, ta) else drawScene(g, b, tb)
                g.fillRect(0f, 0f, w, g.height.toFloat(), Paint.of(Col.withA(Col.WHITE, 1f - abs(p - 0.5f) * 2f)))
            }
            else -> if (p < 0.5f) drawScene(g, a, ta) else drawScene(g, b, tb)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Actores
    // ---------------------------------------------------------------------------------------

    private data class Seg(val t0: Float, val action: String, val expr: String?, val to: Float?, val facing: String, val hold: String?)

    private class ActorState(
        val spec: ActorSpec, val ch: ResolvedCharacter, val x: Float, val surface: Float, val facingLeft: Boolean,
        val pose: Pose, val face: Face, val hold: String?, val zzz: Boolean, val lying: Boolean,
    )

    private fun actorState(scene: NScene, sceneIdx: Int, a: ActorSpec, t: Float, dur: Float, light: Light): ActorState? {
        val ch = cast[a.id] ?: return null
        val set = Sets.ALL.getValue(scene.set)
        val spot = a.at?.let { set.spots[it] }
        var x = a.x ?: spot?.first ?: 0f
        val surface = spot?.second ?: 0f
        // Recorre los beats para saber acción, expresión, posición y desde cuándo.
        val segs = ArrayList<Seg>()
        segs += Seg(0f, a.action, a.expression, a.to, a.facing, a.hold)
        for (b in a.beats.sortedBy { it.at }) {
            val prev = segs.last()
            segs += Seg(b.at * dur, b.action ?: prev.action, b.expression ?: prev.expr, b.to ?: (if (b.action != null) null else prev.to),
                b.facing ?: prev.facing, if (b.hold == "nada") null else (b.hold ?: prev.hold))
        }
        var cur = segs[0]
        var prevAction: String? = null
        var prevExpr: String? = null
        var actionStart = 0f
        var exprStart = 0f
        var arrived = -1f
        for ((k, s) in segs.withIndex()) {
            if (s.t0 > t) break
            if (k > 0) {
                // posición al final del segmento anterior
                x = advance(x, cur, s.t0 - actionStart)
                if (s.action != cur.action) { prevAction = cur.action; actionStart = s.t0 }
                if (s.expr != cur.expr) { prevExpr = cur.expr; exprStart = s.t0 }
            }
            cur = s
        }
        val speed = Actions.SPEED[cur.action]
        var action = cur.action
        var lt = t - actionStart
        var facingLeft = cur.facing == "izquierda"
        if (speed != null && cur.to != null) {
            val dist = cur.to - x
            val travel = speed * lt
            facingLeft = dist < 0
            if (travel >= abs(dist)) {
                arrived = actionStart + abs(dist) / speed
                x = cur.to
                prevAction = action; action = "quieto"; lt = t - arrived; actionStart = arrived
            } else x += travel * if (dist < 0) -1 else 1
        }
        val seed = project.seed + a.id.hashCode()
        val out = Actions.eval(action, lt, seed, surface)
        var pose = out.pose
        var face = out.face
        val seated = surface > 60f && action in Actions.UPPER_BODY && (prevAction == null || prevAction in Actions.UPPER_BODY || prevAction == "sentarse")
        val blend = ((t - actionStart) / 0.3f).coerceIn(0f, 1f)
        if (prevAction != null && blend < 1f) {
            val po = Actions.eval(prevAction, t - actionStart + 1f, seed, surface)
            pose = po.pose.lerp(pose, Actions.smooth(blend))
            face = po.face.lerp(face, Actions.smooth(blend))
        }
        if (seated) Actions.seat(pose, surface)
        // Expresión explícita
        cur.expr?.let { name ->
            val target = Face.EXPRESSIONS.getValue(name)
            val ke = Actions.smooth(((t - exprStart) / 0.25f).coerceIn(0f, 1f))
            val from = prevExpr?.let { Face.EXPRESSIONS[it] } ?: face
            val merged = from.lerp(target, ke)
            // La acción conserva su control de boca y mirada si es más expresiva
            if (face.mouthOpen > merged.mouthOpen) merged.mouthOpen = face.mouthOpen
            if (face.eyeOpen < 0.1f) merged.eyeOpen = face.eyeOpen
            if (face.tears > merged.tears) merged.tears = face.tears
            face = merged
        }
        // Movimientos secundarios: respiración y parpadeo deterministas
        if (action != "correr") pose.breath *= 1f + 0.012f * sin(t * 6.283f / 3.4f + seed)
        val period = 2.8f + (abs(seed) % 18) / 10f
        if (((t + (abs(seed) % 7) * 0.31f) % period) < 0.13f) face.eyeOpen *= 0.05f
        // Sincronía labial
        if (a.speaking || action == "hablar") {
            val m = mouth(sceneIdx, t)
            face.mouthOpen = max(face.mouthOpen, m * 0.75f)
        }
        if (cur.hold == "telefono" && scene.time == "noche") face.screenGlow = 1f
        val lying = action in Actions.LYING || (action == "despertar" && pose.bodyRot > 45f)
        // Acostado en la cama: la cadera hacia los pies, la cabeza sobre la almohada
        if (lying && a.at == "cama" && a.x == null) { x += 210f; facingLeft = false }
        return ActorState(a, ch, x, surface, facingLeft, pose, face, cur.hold, out.zzz, lying)
    }

    /** Avanza la posición durante [dt] según la acción de desplazamiento del segmento. */
    private fun advance(x: Float, s: Seg, dt: Float): Float {
        val sp = Actions.SPEED[s.action] ?: return x
        val to = s.to ?: return x
        val d = to - x
        val travel = sp * dt
        return if (travel >= abs(d)) to else x + travel * if (d < 0) -1 else 1
    }

    /** Apertura de boca 0–1: envolvente real del audio si existe; si no, sílabas estimadas. */
    private fun mouth(sceneIdx: Int, t: Float): Float {
        val tm = timeline.timings[sceneIdx]
        tm.envelope?.let { env ->
            val k = (t * timeline.fps).toInt()
            return if (k in env.indices) env[k] else 0f
        }
        val w = tm.words.firstOrNull { t in it.start..it.end } ?: return 0f
        val syl = Narration.syllables(w.text)
        val ph = (t - w.start) / (w.end - w.start) * syl
        return abs(sin(ph * Math.PI.toFloat())) * 0.9f
    }

    // ---------------------------------------------------------------------------------------
    // Cámara
    // ---------------------------------------------------------------------------------------

    private fun focusPoint(scene: NScene, focus: String?, states: List<ActorState>): Pair<Float, Float> {
        if (focus != null && focus.startsWith("prop:")) {
            val pr = scene.props.getOrNull(focus.removePrefix("prop:").toInt())
            if (pr != null && pr.layer != "pantalla") return pr.x to (pr.y - 140f * pr.scale)
        }
        val st = states.firstOrNull { it.spec.id == focus } ?: states.firstOrNull()
            ?: return REF_X to REF_Y
        val s = st.ch.bodyScale * st.spec.scale
        val (hx, hy) = CharacterDrawer.headCenter(st.ch, st.pose)
        return if (st.lying) (st.x - (if (st.facingLeft) -1 else 1) * 300f * s) to -(st.surface + 120f * s)
        else (st.x + hx * s * (if (st.facingLeft) -1 else 1)) to (st.pose.rootY + hy) * s
    }

    private fun camera(sceneIdx: Int, scene: NScene, t: Float, dur: Float, states: List<ActorState>): Cam {
        val c = scene.camera
        // Planos automáticos: cada ~3 s cambia el encuadre (ritmo para redes)
        val shots = mutableListOf(c.shot to c.focus)
        if (c.auto && dur > 3.4f) {
            val others = states.map { it.spec.id }.filter { it != c.focus } + scene.props.indices.filter { scene.props[it].layer != "pantalla" }.map { "prop:$it" }
            val seq = listOf("medio", "primer_plano", "general", "medio")
            val r = SeededRandom(project.seed.toLong() * 17 + sceneIdx)
            val n = (dur / 3f).toInt().coerceAtMost(6)
            for (k in 1 until n) {
                val shot = seq[(k - 1 + sceneIdx) % seq.size].let { if (it == c.shot) "medio" else it }
                val f = if (others.isNotEmpty() && r.nextFloat() < 0.4f) others[(r.nextFloat() * others.size).toInt().coerceAtMost(others.size - 1)] else c.focus
                shots += shot to f
            }
        }
        val segLen = dur / shots.size
        val k = (t / segLen).toInt().coerceIn(0, shots.size - 1)
        val (shot, focus) = shots[k]
        val lt = t - k * segLen
        val p = (lt / segLen).coerceIn(0f, 1f)
        val (fx, fy) = focusPoint(scene, focus, states)
        var zoom = when (shot) { "medio" -> 1.75f; "primer_plano" -> 2.7f; "detalle" -> 3.3f; else -> 1f }
        var cx: Float; var cy: Float
        if (shot == "general") { cx = REF_X + (fx - REF_X) * 0.35f; cy = REF_Y } else { cx = fx; cy = fy + (if (shot == "medio") 170f else 20f) }
        val ease = Actions.smooth(p)
        // El primer segmento usa el movimiento pedido; los automáticos, un empuje suave.
        val move = if (k == 0) c.move else "acercar"
        when (move) {
            "acercar" -> zoom *= 1f + 0.12f * ease
            "alejar" -> zoom *= 1.14f - 0.14f * ease
            "paneo_izq" -> cx += 160f / zoom * (1f - 2f * ease)
            "paneo_der" -> cx -= 160f / zoom * (1f - 2f * ease)
            "subir" -> cy += 220f / zoom * (1f - 2f * ease)
            "bajar" -> cy -= 220f / zoom * (1f - 2f * ease)
        }
        // Corte con "punch": el plano nuevo entra un poco más cerca y se asienta en 0,3 s
        if (k > 0) zoom *= 1f + 0.07f * (1f - Actions.smooth(lt / 0.3f))
        // Gancho: el video arranca con un acercamiento rápido
        if (sceneIdx == 0) zoom *= 1f + 0.35f * (1f - Actions.spring01(t, 0.55f)).coerceAtLeast(0f)
        // Iconos en pantalla a un lado: el sujeto se desplaza al otro lado del encuadre
        val icons = scene.props.filter { it.layer == "pantalla" && t >= it.appear * dur }
        if (icons.isNotEmpty() && shot != "general") {
            val side = if (icons.map { it.x }.average() > 0.5) 1f else -1f
            cx += side * 190f / zoom
        }
        var rot = 0f
        if (move == "temblor" || "temblor" in scene.fx) {
            cx += 9f * sin(t * 37f) + 5f * sin(t * 53f); cy += 7f * sin(t * 41f); rot = 0.6f * sin(t * 29f)
        }
        // Límites: no salir del decorado
        val halfW = 540f / zoom; val halfH = 960f / zoom
        cx = cx.coerceIn(-1850f + halfW, 1850f - halfW)
        cy = cy.coerceIn(-2350f + halfH, 760f - halfH)
        return Cam(cx, cy, zoom, rot)
    }

    // ---------------------------------------------------------------------------------------
    // Escena
    // ---------------------------------------------------------------------------------------

    fun drawScene(g: Gfx, i: Int, t: Float) {
        val scene = project.scenes[i]
        val dur = timeline.durations[i]
        val set = Sets.ALL.getValue(scene.set)
        val light = Sets.lightFor(scene.time, set.interior, scene.mood)
        val lamps = scene.time == "noche" || scene.time == "tarde"
        val ctx = SetCtx(t, scene.time, light, project.seed + i, lamps)
        val states = scene.actors.mapNotNull { actorState(scene, i, it, t, dur, light) }
        val cam = camera(i, scene, t, dur, states)
        val k = g.width / 1080f

        fun world(depth: Float, body: () -> Unit) {
            g.save()
            g.translate(g.width / 2f, g.height / 2f)
            if (cam.rot != 0f) g.rotate(cam.rot)
            val z = (1f + (cam.zoom - 1f) * depth) * k
            g.scale(z, z)
            val ox = REF_X + (cam.x - REF_X) * depth
            val oy = REF_Y + (cam.y - REF_Y) * depth
            g.translate(-ox, -oy)
            body()
            g.restore()
        }

        g.fillRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), Paint.of(Col.BLACK))
        for (layer in set.layers.filter { it.depth <= 1f }) world(layer.depth) { layer.draw(g, ctx) }
        world(1f) {
            for (pr in scene.props.filter { it.layer == "pared" }) drawProp(g, pr, t, dur, light, lamps)
            for (pl in set.furniture(ctx)) {
                g.save(); g.translate(pl.x, pl.y); g.scale(pl.scale, pl.scale)
                Props.draw(g, pl.prop, t, light, pl.on ?: lamps, pl.v); g.restore()
            }
            for (pr in scene.props.filter { it.layer == "suelo" }) drawProp(g, pr, t, dur, light, lamps)
            for (st in states) drawActor(g, st, t, light)
            Fx.world(g, scene.fx, t, project.seed + i, light)
        }
        for (layer in set.layers.filter { it.depth > 1f }) world(layer.depth) { layer.draw(g, ctx) }
        val front = scene.props.filter { it.layer == "frente" }
        if (front.isNotEmpty()) world(1.15f) { for (pr in front) drawProp(g, pr, t, dur, light, lamps) }
        // Efectos de pantalla: punto de interés = actor principal en pantalla
        val (fx, fy) = focusPoint(scene, scene.camera.focus, states)
        val sx = g.width / 2f + (fx - cam.x) * cam.zoom * k
        val sy = g.height / 2f + (fy - cam.y) * cam.zoom * k
        Fx.screen(g, scene.fx, t, project.seed + i, scene.mood, sx, sy)
        for (pr in scene.props.filter { it.layer == "pantalla" }) {
            g.save(); g.translate(pr.x * g.width, pr.y * g.height); g.scale(k, k); drawProp(g, pr.copy(x = 0f, y = 0f), t, dur, Light(), true); g.restore()
        }
        scene.caption?.let { drawCaption(g, it, t, dur) }
    }

    private fun drawActor(g: Gfx, st: ActorState, t: Float, light: Light) {
        val s = st.ch.bodyScale * st.spec.scale
        if (!(st.lying && st.surface > 0f)) {
            val sw = if (st.lying) 300f else 130f
            g.fillEllipse(st.x + (if (st.lying) -160f * s else 0f), -(st.surface) + 6f, sw * s, 20f * s, Paint.of(Col.withA(Col.BLACK, 0.22f)))
        }
        g.save()
        g.translate(st.x, 0f)
        g.scale(if (st.facingLeft) -s else s, s)
        CharacterDrawer.draw(g, st.ch, st.pose, st.face, light)
        st.hold?.let { h ->
            val (hx, hy) = CharacterDrawer.frontHand(st.ch, st.pose)
            g.save(); g.translate(st.pose.rootX + hx, st.pose.rootY + hy + 12f)
            if (st.pose.bodyRot != 0f) g.rotate(-st.pose.bodyRot)
            g.scale(0.9f, 0.9f)
            Props.draw(g, h, t, light, on = true); g.restore()
        }
        if (st.lying && st.spec.at == "cama") {
            // Manta sobre el cuerpo (de la cintura a los pies)
            val blanket = light.lit(Col.hex("#5b7fd6"))
            val top = st.pose.rootY - 330f - 46f
            g.fill(VPath().moveTo(-40f, top + 10f).quadTo(150f, top - 14f, 360f, top + 6f).lineTo(370f, top + 96f).lineTo(-60f, top + 96f).close(), Paint.of(blanket))
            g.stroke(VPath().moveTo(-40f, top + 10f).quadTo(150f, top - 14f, 360f, top + 6f), Paint.of(Col.lighter(blanket, 0.25f)), 10f)
        }
        if (st.zzz) {
            g.save(); g.translate(-150f, st.pose.rootY - 420f)
            Props.draw(g, "zzz", t, Light()); g.restore()
        }
        g.restore()
    }

    private fun drawProp(g: Gfx, pr: PropSpec, t: Float, dur: Float, light: Light, lamps: Boolean) {
        val t0 = pr.appear * dur
        if (t < t0) return
        val lt = t - t0
        var sc = pr.scale
        var dy = 0f
        var rot = 0f
        when (pr.anim) {
            "aparecer" -> sc *= Actions.spring01(lt, 0.4f)
            "flotar" -> dy = 18f * sin(lt * 2f)
            "latir" -> sc *= 1f + 0.06f * maxOf(0f, sin(lt * 7f))
            "girar" -> rot = lt * 90f
            "caer" -> { val f = min(1f, lt / 0.5f); dy = -900f * (1f - f * f) + if (f >= 1f) -40f * abs(sin((lt - 0.5f) * 9f)) * maxOf(0f, 1f - (lt - 0.5f) * 2f) else 0f }
        }
        if (pr.anim != "aparecer" && lt < 0.25f && pr.appear > 0f) sc *= Actions.smooth(lt / 0.25f)
        if (sc <= 0.001f) return
        g.save(); g.translate(pr.x, pr.y + dy); if (rot != 0f) g.rotate(rot); g.scale(sc, sc)
        Props.draw(g, pr.id, t, light, pr.on && (lamps || pr.id !in setOf("lampara")), pr.value)
        g.restore()
    }

    private fun drawCaption(g: Gfx, c: CaptionSpec, t: Float, dur: Float) {
        val u = g.width / 1080f
        val inK = Actions.spring01(t - 0.1f, 0.35f)
        val out = 1f - Actions.smooth((t - (dur - 0.3f)) / 0.3f)
        val a = (inK.coerceIn(0f, 1f) * out).coerceIn(0f, 1f)
        if (a <= 0.01f) return
        val y = g.height * c.y
        val cx = g.width / 2f
        g.save(); g.translate(cx, y); val s = 0.7f + 0.3f * inK; g.scale(s, s)
        g.beginLayer(a)
        when (c.style) {
            "gancho" -> {
                val st = TextStyle(104f * u, Col.hex("#ffe14d"), bold = true, align = 0.5f, outline = Col.BLACK, outlineWidth = 14f * u, shadow = Col.withA(Col.BLACK, 0.7f))
                wrap(g, c.text.uppercase(), st, g.width * 0.86f).forEachIndexed { i, ln -> g.text(ln, 0f, i * 112f * u, st) }
            }
            "titulo" -> {
                val st = TextStyle(84f * u, Col.WHITE, bold = true, align = 0.5f, outline = Col.withA(Col.BLACK, 0.85f), outlineWidth = 9f * u)
                val lines = wrap(g, c.text, st, g.width * 0.84f)
                val wmax = lines.maxOf { g.measure(it, st) }
                g.fill(VPath().roundRect(-wmax / 2 - 36f * u, -90f * u, wmax + 72f * u, lines.size * 96f * u + 50f * u, 28f * u), Paint.of(Col.withA(Col.hex("#141a2e"), 0.72f)))
                lines.forEachIndexed { i, ln -> g.text(ln, 0f, i * 96f * u, st) }
            }
            "contador" -> {
                val st = TextStyle(150f * u, Col.WHITE, bold = true, align = 0.5f, outline = Col.hex("#d9443a"), outlineWidth = 16f * u, shadow = Col.withA(Col.BLACK, 0.6f))
                g.text(c.text.uppercase(), 0f, 40f * u, st)
            }
            else -> {
                val st = TextStyle(54f * u, Col.hex("#141a2e"), bold = true, align = 0.5f)
                val w = g.measure(c.text, st)
                g.fill(VPath().roundRect(-w / 2 - 34f * u, -60f * u, w + 68f * u, 84f * u, 42f * u), Paint.of(Col.hex("#ffe14d")))
                g.text(c.text, 0f, 0f, st)
            }
        }
        g.endLayer()
        g.restore()
    }

    private fun wrap(g: Gfx, text: String, st: TextStyle, maxW: Float): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (w in text.split(" ")) {
            val cand = if (cur.isEmpty()) w else "$cur $w"
            if (cur.isNotEmpty() && g.measure(cand, st) > maxW) { out += cur; cur = w } else cur = cand
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }
}
