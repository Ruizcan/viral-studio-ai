package com.viralstudio.ai.engine.project

import com.viralstudio.ai.core.timeline.Easing
import com.viralstudio.ai.core.timeline.SpringConfig
import com.viralstudio.ai.core.timeline.spring
import com.viralstudio.ai.engine.gltf.GltfPose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Evaluador puro del proyecto: frame → [FrameScene]. No usa reloj ni aleatoriedad global;
 * el mismo frame produce siempre el mismo resultado (requisito para exportar).
 */
class ProjectEvaluator(
    project: VideoProject,
    val library: AssetLibrary,
    private val models: ModelProvider,
    val quality: QualityLevel = QualityLevel.of(project.quality),
) {
    val project: VideoProject
    val timeline: ProjectTimeline
    private val aspect: Float
    private val basePost: PostFrame
    private val accent: String
    private val tracks = HashMap<AnimationSpec, Track?>()
    private val instanceLayouts = HashMap<InstanceSpec, InstanceFactory.Layout>()

    init {
        val res = ProjectResolver.resolve(project, library)
        val errors = res.errors + ProjectValidator.validate(res.project) { path -> models.model(path)?.clipNames }
        require(errors.isEmpty()) { "Proyecto inválido:\n" + errors.joinToString("\n") }
        this.project = res.project
        timeline = ProjectTimeline(res.project)
        aspect = res.project.width.toFloat() / res.project.height
        basePost = Styles.post(res.project.style)
        accent = Styles.accent(res.project.style)
    }

    fun evaluate(frame: Int): FrameScene {
        val p = timeline.at(frame)
        val a = scene(p.scene, p.sceneTime)
        if (p.incoming < 0) {
            // Fundido de entrada de la primera escena
            val first = project.scenes[0].transition
            if (p.scene == 0 && first != null && first.type == "fade" && p.sceneTime < first.duration) {
                return FrameScene(frame, a, null, TransitionFrame(0, 0.5f + 0.5f * (p.sceneTime / first.duration), 0f, 0f, Rgba.parseOr(first.color, Rgba.BLACK).rgb()))
            }
            return FrameScene(frame, a)
        }
        val b = scene(p.incoming, p.incomingTime)
        val tr = project.scenes[p.incoming].transition!!
        val type = ProjectValidator.TRANSITIONS.indexOf(tr.type).coerceIn(0, 6)
        val (dx, dy) = when (tr.direction) { "right" -> 1f to 0f; "up" -> 0f to 1f; "down" -> 0f to -1f; else -> -1f to 0f }
        val defColor = if (tr.type == "flash") Rgba.WHITE else Rgba.BLACK
        return FrameScene(frame, a, b, TransitionFrame(type, p.progress, dx, dy, Rgba.parseOr(tr.color, defColor).rgb()))
    }

    // ------------------------------------------------------------------ escena

    private class Ctx(val time: Float, val draws: ArrayList<DrawItem>, val atmos: ArrayList<AtmosphereDraw>, val particles: ArrayList<ParticleDraw>, val positions: HashMap<String, FloatArray>, val casters: ArrayList<FloatArray>)

    fun scene(index: Int, time: Float): SceneFrame {
        val s = project.scenes[index]
        val cam = camera(s, time)
        val ctx = Ctx(time, ArrayList(), ArrayList(), ArrayList(), HashMap(), ArrayList())
        for (n in s.nodes) visit(n, M4.identity(), time, 1f, ctx)
        val lights = lights(s, time)
        s.environment.ground?.let { g ->
            val geo = GeometrySpec("plane", width = g.size, depth = g.size, segments = 1)
            val m = M4.identity(); m[13] = g.y
            ctx.draws.add(0, DrawItem(MeshFactory.key(geo, 1f), m, MaterialFrame(
                Rgba.parse(g.color).let { floatArrayOf(it.r, it.g, it.b, 1f) }, 0f, g.roughness, floatArrayOf(0f, 0f, 0f), false,
                ProceduralTextures.index(g.texture), null, g.textureScale, 0f, 0f, 0f, floatArrayOf(1f, 1f, 1f), false, 1f,
            ), castShadow = false, nodeId = "__ground"))
        }
        val shadow = shadow(s, lights, ctx)
        val texts = s.texts.mapNotNull { text(it, time, s.durationSeconds, ctx.positions, cam) }
        val post = Styles.withOverrides(basePost, s.post)
        val overlay: Pair<List<OverlayOp>, List<OverlayOp>> = if (s.graphics.isEmpty()) emptyList<OverlayOp>() to emptyList() else {
            val mg = MotionGraphics.Ctx(
                { id, off ->
                    ctx.positions[id]?.let { p ->
                        val c = M4.transformPoint(cam.viewProj, p[0] + off.getOrElse(0) { 0f }, p[1] + off.getOrElse(1) { 0f }, p[2] + off.getOrElse(2) { 0f })
                        if (c[3] <= 0.01f) null else floatArrayOf(((c[0] / c[3]) * 0.5f + 0.5f) * MotionGraphics.W, (0.5f - (c[1] / c[3]) * 0.5f) * MotionGraphics.H)
                    }
                },
                { id -> ctx.positions[id] },
                { x, y, z ->
                    val c = M4.transformPoint(cam.viewProj, x, y, z)
                    if (c[3] <= 0.01f) null else floatArrayOf(((c[0] / c[3]) * 0.5f + 0.5f) * MotionGraphics.W, (0.5f - (c[1] / c[3]) * 0.5f) * MotionGraphics.H)
                },
            )
            // Subtítulos siempre encima y al final (el QC los distingue de los demás gráficos).
            val (subs, rest) = s.graphics.sortedBy { it.layer }.partition { it.type == "subtitulos" }
            rest.flatMap { MotionGraphics.evaluate(it, time, s.durationSeconds, mg) } to subs.flatMap { MotionGraphics.evaluate(it, time, s.durationSeconds, mg) }
        }
        return SceneFrame(index, s.id, time, cam, env(s, index), lights, shadow, ctx.draws, ctx.atmos, ctx.particles, texts, post,
            overlay.first + overlay.second, subtitleOps = overlay.second.size, positions = ctx.positions)
    }

    private fun env(s: SceneSpec, index: Int): EnvFrame {
        val e = s.environment
        val type = ProjectValidator.ENV_TYPES.indexOf(e.type).coerceAtLeast(0)
        val (top, bottom, horizon) = when (e.type) {
            "sky" -> Triple("#2f6fd6", "#cfe6ff", "#ffe2b8")
            "studio" -> Triple("#2a2d36", "#0c0d11", "#3a3f4c")
            "gradient" -> Triple("#141a3a", "#05060c", "#2b2350")
            else -> Triple("#03040a", "#000000", "#0a0c1e")
        }
        val stars = e.stars ?: if (e.type == "space") 0.6f else 0f
        val sun = s.lights.firstOrNull { it.type == "directional" }?.let { towardLight(it.direction) } ?: floatArrayOf(0.3f, 0.5f, 0.8f)
        return EnvFrame(
            type, Rgba.parseOr(e.top, Rgba.parse(top)).rgb(), Rgba.parseOr(e.bottom, Rgba.parse(bottom)).rgb(),
            Rgba.parseOr(e.horizon, Rgba.parse(horizon)).rgb(), stars, e.nebula,
            Rgba.parseOr(e.nebulaColor, Rgba.parse("#5a2a8a")).rgb(), Rgba.parseOr(e.fogColor, Rgba.parse(bottom)).rgb(),
            e.fogDensity, e.image?.let { imageRef(it) }, (project.seed % 997 + index * 31).toFloat(), sun,
        )
    }

    private fun imageRef(id: String): String = if (id.startsWith("user:")) id else "asset:" + (project.assets.firstOrNull { it.id == id }?.path ?: id)

    private fun towardLight(d: List<Float>): FloatArray = normalize(floatArrayOf(-d[0], -d[1], -d[2]))

    private fun lights(s: SceneSpec, t: Float): LightsFrame {
        val dirs = FloatArray(12); var dc = 0
        val points = FloatArray(32); var pc = 0
        var sky = floatArrayOf(0f, 0f, 0f); var ground = floatArrayOf(0f, 0f, 0f)
        for (l in s.lights) {
            var intensity = l.intensity
            var pos = l.position.toFloatArray()
            for (a in l.animations) {
                val tr = trackOf(a) ?: continue
                val v = tr.sample(t)
                if (a.property == "intensity") intensity = v[0] else pos = v
            }
            val c = Rgba.parse(l.color).scaled(intensity).rgb()
            when (l.type) {
                "directional" -> if (dc < 2) {
                    towardLight(l.direction).copyInto(dirs, dc * 6); c.copyInto(dirs, dc * 6 + 3); dc++
                }
                "point" -> if (pc < 4) {
                    pos.copyInto(points, pc * 8); points[pc * 8 + 3] = l.range; c.copyInto(points, pc * 8 + 4); pc++
                }
                "ambient" -> { sky = add(sky, c); ground = add(ground, c) }
                "hemisphere" -> {
                    sky = add(sky, Rgba.parseOr(l.skyColor, Rgba.parse(l.color)).scaled(intensity).rgb())
                    ground = add(ground, Rgba.parseOr(l.groundColor, Rgba.parse("#202020")).scaled(intensity).rgb())
                }
            }
        }
        if (s.lights.isEmpty()) {
            // Iluminación por defecto: luz clave cálida + relleno frío
            normalize(floatArrayOf(0.5f, 0.7f, 0.5f)).copyInto(dirs, 0); floatArrayOf(2.6f, 2.45f, 2.2f).copyInto(dirs, 3); dc = 1
            sky = floatArrayOf(0.22f, 0.26f, 0.34f); ground = floatArrayOf(0.08f, 0.07f, 0.06f)
        }
        return LightsFrame(dc, dirs, pc, points, sky, ground)
    }

    private fun shadow(s: SceneSpec, lights: LightsFrame, ctx: Ctx): ShadowFrame? {
        val light = s.lights.firstOrNull { it.castShadow && it.type == "directional" } ?: return null
        if (ctx.casters.isEmpty()) return null
        // Esfera envolvente de los objetos que proyectan sombra
        var cx = 0f; var cy = 0f; var cz = 0f
        ctx.casters.forEach { cx += it[0]; cy += it[1]; cz += it[2] }
        cx /= ctx.casters.size; cy /= ctx.casters.size; cz /= ctx.casters.size
        var r = 0.5f
        ctx.casters.forEach { val d = sqrt((it[0] - cx).pow(2) + (it[1] - cy).pow(2) + (it[2] - cz).pow(2)) + it[3]; r = maxOf(r, d) }
        r = r.coerceAtMost(40f)
        val toLight = towardLight(light.direction)
        val eye = floatArrayOf(cx + toLight[0] * r * 2, cy + toLight[1] * r * 2, cz + toLight[2] * r * 2)
        val view = M4.lookAt(eye, floatArrayOf(cx, cy, cz), floatArrayOf(0f, 1f, 0f))
        val proj = M4.ortho(-r, r, -r, r, 0.01f, r * 4f)
        return ShadowFrame(M4.mul(proj, view), 2f * r / quality.shadowSize)
    }

    // ------------------------------------------------------------------ cámara

    fun camera(s: SceneSpec, t: Float): CameraFrame {
        val c = s.camera
        val keys = c.keyframes
        var i = 0
        while (i < keys.size - 2 && t > keys[i + 1].t) i++
        val pos: FloatArray
        val tgt: FloatArray
        var fov = keys[0].fov ?: c.fov
        var roll = keys[0].roll
        if (keys.size == 1 || t <= keys[0].t) {
            pos = keys[0].position.toFloatArray(); tgt = keys[0].target.toFloatArray()
        } else if (t >= keys.last().t) {
            pos = keys.last().position.toFloatArray(); tgt = keys.last().target.toFloatArray()
            fov = keys.last().fov ?: c.fov; roll = keys.last().roll
        } else {
            val k0 = keys[i]; val k1 = keys[i + 1]
            val u = EasingNames.of(k0.easing)((t - k0.t) / (k1.t - k0.t))
            val kp = keys[maxOf(0, i - 1)]; val kn = keys[minOf(keys.size - 1, i + 2)]
            if (c.smooth) {
                pos = catmull(kp.position, k0.position, k1.position, kn.position, u)
                tgt = catmull(kp.target, k0.target, k1.target, kn.target, u)
            } else {
                pos = lerp(k0.position, k1.position, u); tgt = lerp(k0.target, k1.target, u)
            }
            fov = (k0.fov ?: c.fov) + ((k1.fov ?: c.fov) - (k0.fov ?: c.fov)) * u
            roll = k0.roll + (k1.roll - k0.roll) * u
        }
        if (c.shake > 0f) {
            // Temblor determinista: suma de senoides de frecuencias inconmensurables
            val d = sqrt((tgt[0] - pos[0]).pow(2) + (tgt[1] - pos[1]).pow(2) + (tgt[2] - pos[2]).pow(2))
            val k = Math.toRadians(c.shake.toDouble()).toFloat() * d
            tgt[0] += k * (sin(t * 7.3f) * 0.6f + sin(t * 13.1f + 1.3f) * 0.4f)
            tgt[1] += k * (sin(t * 6.1f + 2.1f) * 0.6f + sin(t * 11.7f + 0.4f) * 0.4f)
        }
        var up = floatArrayOf(0f, 1f, 0f)
        if (roll != 0f) {
            val f = normalize(floatArrayOf(tgt[0] - pos[0], tgt[1] - pos[1], tgt[2] - pos[2]))
            val right = normalize(cross(f, up))
            val u0 = cross(right, f)
            val a = Math.toRadians(roll.toDouble()).toFloat()
            up = floatArrayOf(u0[0] * cos(a) + right[0] * sin(a), u0[1] * cos(a) + right[1] * sin(a), u0[2] * cos(a) + right[2] * sin(a))
        }
        val view = M4.lookAt(pos, tgt, up)
        val near = 0.05f
        val far = 600f
        val proj = M4.perspective(fov, aspect, near, far)
        val vp = M4.mul(proj, view)
        val dist = sqrt((tgt[0] - pos[0]).pow(2) + (tgt[1] - pos[1]).pow(2) + (tgt[2] - pos[2]).pow(2))
        val dof = c.dof
        val aperture = if (dof != null && quality.dof) dof.aperture else 0f
        return CameraFrame(pos, tgt, fov, near, far, view, proj, vp, M4.invert(vp), dof?.focusDistance ?: dist, aperture)
    }

    private fun catmull(p0: List<Float>, p1: List<Float>, p2: List<Float>, p3: List<Float>, t: Float): FloatArray = FloatArray(3) { k ->
        val t2 = t * t; val t3 = t2 * t
        0.5f * (2 * p1[k] + (-p0[k] + p2[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2 + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3)
    }

    private fun lerp(a: List<Float>, b: List<Float>, t: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * t }

    // ------------------------------------------------------------------ nodos

    private fun trackOf(a: AnimationSpec): Track? = tracks.getOrPut(a) { Track.from(a) }

    private fun visit(n: NodeSpec, parent: FloatArray, parentTime: Float, parentOpacity: Float, ctx: Ctx) {
        if (!n.visible) return
        if (n.from != null && parentTime < n.from) return
        if (n.to != null && parentTime >= n.to) return
        val t = (parentTime - (n.from ?: 0f)) * n.timeScale + n.timeOffset
        val pos = n.position.toFloatArray()
        val rot = n.rotation.toFloatArray()
        val scl = n.scale.toFloatArray()
        var opacity = 1f
        var emissiveMul = 1f
        for (a in n.animations) {
            val v = trackOf(a)?.sample(t) ?: continue
            when (a.property) {
                "position" -> v.copyInto(pos)
                "position.x" -> pos[0] = v[0]; "position.y" -> pos[1] = v[0]; "position.z" -> pos[2] = v[0]
                "rotation" -> v.copyInto(rot)
                "rotation.x" -> rot[0] = v[0]; "rotation.y" -> rot[1] = v[0]; "rotation.z" -> rot[2] = v[0]
                "scale" -> v.copyInto(scl)
                "scale.x" -> scl[0] = v[0]; "scale.y" -> scl[1] = v[0]; "scale.z" -> scl[2] = v[0]
                "opacity" -> opacity = v[0]
                "emissiveIntensity" -> emissiveMul = v[0]
            }
        }
        n.spin?.let { for (k in 0..2) rot[k] += it[k] * t }
        n.orbit?.let { o ->
            val a = Math.toRadians((o.phase + o.speed * t).toDouble())
            val tilt = Math.toRadians(o.tilt.toDouble())
            val x = (cos(a) * o.radius).toFloat(); val z0 = (sin(a) * o.radius).toFloat()
            pos[0] += o.center[0] + x
            pos[1] += o.center[1] + (z0 * sin(tilt)).toFloat()
            pos[2] += o.center[2] + (z0 * cos(tilt)).toFloat()
            if (o.faceForward) rot[1] += -(o.phase + o.speed * t) + (if (o.speed < 0f) 180f else 0f)
        }
        n.bob?.let { b -> pos[1] += b.amplitude * sin(2 * PI * (t / b.period + b.phase)).toFloat() }
        n.pulse?.let { b ->
            val beat = sin(2 * PI * (t / b.period + b.phase)).toFloat().coerceAtLeast(0f).pow(6)
            val k = 1f + b.amplitude * beat
            for (i in 0..2) scl[i] *= k
        }
        val local = M4.trs(pos, Quat.fromEulerDeg(rot[0], rot[1], rot[2]), scl)
        val world = M4.mul(parent, local)
        val alpha = parentOpacity * opacity.coerceIn(0f, 1f)
        if (n.id.isNotEmpty() && n.id !in ctx.positions) ctx.positions[n.id] = M4.transformPoint(world, 0f, 0f, 0f)
        if (alpha > 0.002f) {
            n.geometry?.let { g -> drawGeometry(n, g, world, t, alpha, emissiveMul, ctx) }
            n.model?.let { m -> drawModel(n, m, world, t, alpha, ctx) }
            n.particles?.let { ps ->
                ctx.particles += ParticleDraw(
                    ParticleFactory.key(ps), world, t + 1000f, ps.lifetime, ps.size,
                    Rgba.parse(ps.color).rgb(), Rgba.parseOr(ps.color2, Rgba.parse(ps.color)).rgb(),
                    ps.gravity.toFloatArray(), ps.swirl, ps.additive, ps.opacity * alpha,
                )
            }
        }
        for (c in n.children) visit(c, world, t, alpha, ctx)
    }

    private fun material(m: MaterialSpec?, alpha: Float, emissiveMul: Float, t: Float, base: FloatArray? = null, metallic: Float? = null, roughness: Float? = null, tint: String? = null): MaterialFrame {
        val spec = m ?: MaterialSpec()
        var c = Rgba.parse(spec.color)
        if (m == null && base != null) c = Rgba(base[0], base[1], base[2], base.getOrElse(3) { 1f })
        if (tint != null) c = Rgba.parse(tint).let { tc -> Rgba(c.r * tc.r, c.g * tc.g, c.b * tc.b, c.a) }
        val e = Rgba.parseOr(spec.emissive, Rgba.BLACK).scaled(spec.emissiveIntensity * emissiveMul).rgb()
        val opacity = spec.opacity * c.a * alpha
        return MaterialFrame(
            floatArrayOf(c.r, c.g, c.b, 1f),
            if (m == null && metallic != null) metallic else spec.metallic,
            if (m == null && roughness != null) roughness else spec.roughness,
            e, spec.unlit, ProceduralTextures.index(spec.texture), spec.image?.let { imageRef(it) }, spec.textureScale,
            spec.clouds, t * 0.004f, spec.rim, Rgba.parseOr(spec.rimColor, Rgba.parse("#9fd0ff")).rgb(), spec.doubleSided, opacity,
        )
    }

    private fun drawGeometry(n: NodeSpec, g: GeometrySpec, world: FloatArray, t: Float, alpha: Float, emissiveMul: Float, ctx: Ctx) {
        val key = MeshFactory.key(g, quality.detail)
        val mat = material(n.material, alpha, emissiveMul, t)
        val radius = MeshFactory.build(key).boundsRadius
        val inst = n.instances
        if (inst != null) {
            val lay = instanceLayouts.getOrPut(inst) { InstanceFactory.layout(inst) }
            val out = FloatArray(inst.count * 16)
            val revolve = Quat.fromEulerDeg(0f, inst.revolve * t, 0f)
            val revM = M4.trs(floatArrayOf(0f, 0f, 0f), revolve, floatArrayOf(1f, 1f, 1f))
            val tmp = FloatArray(16)
            var maxR = 0f
            for (i in 0 until inst.count) {
                val ax = floatArrayOf(lay.axes[i * 3], lay.axes[i * 3 + 1], lay.axes[i * 3 + 2])
                val ang = Math.toRadians((lay.phases[i] + lay.speeds[i] * t).toDouble())
                val h = (ang / 2)
                val q = floatArrayOf((ax[0] * sin(h)).toFloat(), (ax[1] * sin(h)).toFloat(), (ax[2] * sin(h)).toFloat(), cos(h).toFloat())
                val s = lay.scales[i]
                M4.trs(floatArrayOf(lay.positions[i * 3], lay.positions[i * 3 + 1], lay.positions[i * 3 + 2]), q, floatArrayOf(s, s, s), tmp)
                M4.mul(revM, tmp).copyInto(out, i * 16)
                maxR = maxOf(maxR, sqrt(lay.positions[i * 3].pow(2) + lay.positions[i * 3 + 1].pow(2) + lay.positions[i * 3 + 2].pow(2)) + radius * s)
            }
            ctx.draws += DrawItem(key, world, mat, instances = out, castShadow = n.castShadow, nodeId = n.id)
            if (n.castShadow) addCaster(ctx, world, maxR)
        } else {
            ctx.draws += DrawItem(key, world, mat, castShadow = n.castShadow, nodeId = n.id)
            if (n.castShadow) addCaster(ctx, world, radius)
        }
        n.material?.atmosphere?.let { a ->
            val s = 1.035f
            val sm = M4.mul(world, M4.trs(floatArrayOf(0f, 0f, 0f), Quat.identity(), floatArrayOf(s, s, s)))
            ctx.atmos += AtmosphereDraw(key, sm, Rgba.parse(a).rgb(), n.material.atmosphereStrength * alpha)
        }
    }

    private fun addCaster(ctx: Ctx, world: FloatArray, radius: Float) {
        val c = M4.transformPoint(world, 0f, 0f, 0f)
        ctx.casters += floatArrayOf(c[0], c[1], c[2], radius * M4.maxScale(world))
    }

    private fun drawModel(n: NodeSpec, spec: ModelSpec, world: FloatArray, t: Float, alpha: Float, ctx: Ctx) {
        val path = ProjectValidator.resolveModelPath(spec.asset, project)
        val model = models.model(path) ?: return
        val clip = spec.clip?.let { model.clip(it) } ?: if (spec.clip == null) null else null
        val locals = GltfPose.sampleLocals(model, clip, t * spec.clipSpeed, spec.loop)
        val globals = GltfPose.globals(model, locals)
        model.nodes.forEachIndexed { ni, node ->
            if (node.mesh < 0) return@forEachIndexed
            val skin = model.skins.getOrNull(node.skin)
            val joints = skin?.let { GltfPose.jointMatrices(model, it, globals) }
            model.meshes[node.mesh].forEachIndexed { pi, prim ->
                val m = if (prim.skinned && joints != null) world else M4.mul(world, globals[ni])
                val mat = material(n.material, alpha, 1f, t, prim.baseColor, prim.metallic.coerceIn(0f, 1f), prim.roughness.coerceIn(0f, 1f), spec.tint)
                val withTex = if (prim.baseColorTexture >= 0 && n.material == null) mat.copy(image = "m:$path#img${prim.baseColorTexture}") else mat
                ctx.draws += DrawItem(
                    MeshFactory.modelKey(path, node.mesh, pi), m, withTex,
                    skinned = prim.skinned && joints != null, joints = if (prim.skinned) joints else null,
                    castShadow = n.castShadow, nodeId = n.id,
                )
            }
        }
        if (n.castShadow) addCaster(ctx, world, model.boundsRadius)
    }

    // ------------------------------------------------------------------ textos

    private fun text(s: TextSpec, t: Float, sceneDuration: Float, positions: Map<String, FloatArray>, cam: CameraFrame): TextFrame? {
        val end = s.to ?: sceneDuration
        if (t < s.from || t >= end) return null
        val tau = t - s.from
        val ad = s.animDuration.coerceAtLeast(0.01f)
        val e = (tau / ad).coerceIn(0f, 1f)
        val x = ((end - t) / ad).coerceIn(0f, 1f)
        var content = s.text
        if (s.countFrom != null && s.countTo != null) {
            val k = Easing.outCubic((tau / ((end - s.from) * 0.7f).coerceAtLeast(0.1f)).coerceIn(0f, 1f))
            content = content.replace("{n}", formatNumber(s.countFrom + (s.countTo - s.countFrom) * k, s.decimals))
        }
        var opacity = 1f; var dy = 0f; var dx = 0f; var scale = 1f
        when (s.enter) {
            "fade" -> opacity *= Easing.inOutSine(e)
            "rise" -> { opacity *= e; dy += (1f - Easing.outCubic(e)) * 0.035f }
            "pop" -> { opacity *= (e * 2f).coerceAtMost(1f); scale *= spring(tau * 30f, 30, SpringConfig(damping = 11f, stiffness = 160f), 0.55f, 1f) }
            "slide" -> { opacity *= e; dx += (1f - Easing.outCubic(e)) * -0.25f }
            "zoom" -> { opacity *= e; scale *= 1.35f - 0.35f * Easing.outCubic(e) }
            "typewriter" -> {
                val total = content.length
                val dur = maxOf(ad, total * 0.035f)
                val shown = floor(total * (tau / dur).coerceIn(0f, 1f)).toInt()
                content = content.substring(0, shown.coerceIn(0, total))
                if (content.isEmpty()) return null
            }
        }
        when (s.exit) {
            "fade" -> opacity *= Easing.inOutSine(x)
            "fall" -> { opacity *= x; dy -= (1f - x) * 0.03f }
            "zoom" -> { opacity *= x; scale *= 1f + (1f - x) * 0.25f }
        }
        var cx = s.x; var cy = s.y
        s.follow?.let { id ->
            val p = positions[id] ?: return null
            val c = M4.transformPoint(cam.viewProj, p[0] + s.followOffset[0], p[1] + s.followOffset[1], p[2] + s.followOffset[2])
            if (c[3] <= 0.01f) return null
            cx = (c[0] / c[3]) * 0.5f + 0.5f
            cy = 0.5f - (c[1] / c[3]) * 0.5f
        }
        if (opacity <= 0.003f) return null
        return TextFrame(look(s, content), cx + dx, cy - dy, scale, opacity)
    }

    private fun look(s: TextSpec, content: String): TextLook {
        val (size, bold, spacing, upper) = when (s.style) {
            "subtitle" -> Quad(56f, false, 0.04f, false)
            "caption" -> Quad(54f, true, 0.01f, false)
            "label" -> Quad(40f, true, 0.06f, true)
            "kicker" -> Quad(40f, true, 0.22f, true)
            "number" -> Quad(150f, true, 0.02f, false)
            else -> Quad(92f, true, 0.05f, true)
        }
        val box = s.box ?: if (s.style == "caption" || s.style == "label") "#000000a6" else null
        val uppercase = s.uppercase ?: upper
        val color = Rgba.parse(s.color)
        val acc = Rgba.parse(s.accent ?: if (s.style == "kicker") accent else accent)
        val main = if (s.style == "kicker") acc else color
        return TextLook(
            text = if (uppercase) content.uppercase() else content,
            subtitle = s.subtitle?.let { if (uppercase) it.uppercase() else it },
            sizePx = s.size ?: size,
            subtitleSizePx = (s.size ?: size) * 0.5f,
            bold = bold, letterSpacing = spacing,
            color = floatArrayOf(main.r, main.g, main.b, main.a), accent = floatArrayOf(acc.r, acc.g, acc.b, acc.a),
            align = when (s.align) { "left" -> 1; "right" -> 2; else -> 0 },
            box = box?.let { Rgba.parse(it).let { b -> floatArrayOf(b.r, b.g, b.b, b.a) } },
            maxWidth = s.maxWidth,
        )
    }

    private data class Quad(val size: Float, val bold: Boolean, val spacing: Float, val upper: Boolean)

    companion object {
        /** Formato numérico en español: separador de miles "." y decimal ",". */
        fun formatNumber(v: Float, decimals: Int): String {
            val neg = v < 0
            val factor = 10.0.pow(decimals)
            val rounded = Math.round(abs(v) * factor) / factor
            val intPart = floor(rounded).toLong()
            val intStr = intPart.toString().reversed().chunked(3).joinToString(".").reversed()
            val dec = if (decimals > 0) "," + Math.round((rounded - intPart) * factor).toString().padStart(decimals, '0') else ""
            return (if (neg) "-" else "") + intStr + dec
        }

        private fun normalize(v: FloatArray): FloatArray {
            val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(1e-6f)
            return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
        }

        private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        private fun add(a: FloatArray, b: FloatArray) = floatArrayOf(a[0] + b[0], a[1] + b[1], a[2] + b[2])
    }
}
