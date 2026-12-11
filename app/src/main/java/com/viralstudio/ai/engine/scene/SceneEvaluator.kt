package com.viralstudio.ai.engine.scene

import com.viralstudio.ai.core.math.Mat4
import com.viralstudio.ai.core.math.Vec3
import com.viralstudio.ai.core.timeline.Easing
import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.core.timeline.SpringConfig
import com.viralstudio.ai.core.timeline.interpolate
import com.viralstudio.ai.core.timeline.spring
import kotlin.math.cos
import kotlin.math.sin

data class CameraState(
    val eye: Vec3,
    val target: Vec3,
    val up: Vec3,
    val fovDeg: Float,
    val view: Mat4,
    val projection: Mat4,
) {
    val viewProjection: Mat4 = projection * view
}

data class PlanetState(val element: SceneElement.Planet, val model: Mat4, val rotationRad: Float)
data class RingState(val element: SceneElement.ParticleRing, val model: Mat4, val opacity: Float)
data class TitleState(val element: SceneElement.Title, val opacity: Float, val offsetY: Float, val scale: Float)

/** Todo lo necesario para dibujar UN frame. Es el equivalente a un render de React en Remotion. */
data class FrameState(
    val frame: Int,
    val timeSeconds: Float,
    val camera: CameraState,
    val sunDirection: Vec3,
    /** Posición del sol en NDC (x, y) y si está delante de la cámara. */
    val sunNdcX: Float,
    val sunNdcY: Float,
    /** 0 = sol oculto (detrás del planeta o de la cámara), 1 = totalmente visible. */
    val sunVisibility: Float,
    val planets: List<PlanetState>,
    val rings: List<RingState>,
    val titles: List<TitleState>,
)

/**
 * Evalúa una [Scene3D] en un frame concreto. Función PURA: mismo frame ⇒ mismo resultado.
 * Esto es lo que hace posible exportar con cualquier velocidad de render (más lento o más
 * rápido que tiempo real) obteniendo siempre el mismo video.
 */
object SceneEvaluator {
    const val NEAR = 0.05f
    const val FAR = 300f

    fun evaluate(scene: Scene3D, frame: Int): FrameState {
        val cfg = scene.config
        val f = frame.coerceIn(0, cfg.durationInFrames - 1)
        val time = f.toFloat() / cfg.fps
        val camera = evaluateCamera(scene, f.toFloat())
        val sunDir = scene.sun.direction.normalized()

        val planets = scene.elements.filterIsInstance<SceneElement.Planet>().map { p ->
            val rot = Math.toRadians((p.rotationDegPerSecond * time).toDouble()).toFloat()
            val model = Mat4.rotationZ(Math.toRadians(p.axialTiltDeg.toDouble()).toFloat()) *
                Mat4.rotationY(rot) * Mat4.scale(p.radius)
            PlanetState(p, model, rot)
        }

        val rings = scene.elements.filterIsInstance<SceneElement.ParticleRing>().map { r ->
            val fade = r.fadeFrames.coerceAtLeast(1).toFloat()
            val seq = r.visibility
            val opacity = if (!seq.isActive(f)) 0f else {
                val local = seq.localFrame(f).toFloat()
                val fadeIn = (local / fade).coerceIn(0f, 1f)
                val fadeOut = ((seq.durationInFrames - local) / fade).coerceIn(0f, 1f)
                Easing.inOutSine(minOf(fadeIn, fadeOut))
            }
            val model = Mat4.rotationZ(Math.toRadians(r.tiltDeg.toDouble()).toFloat())
            RingState(r, model, opacity)
        }

        val titles = scene.elements.filterIsInstance<SceneElement.Title>().map { t ->
            val seq = t.visibility
            if (!seq.isActive(f)) TitleState(t, 0f, 0f, 1f) else {
                val local = seq.localFrame(f).toFloat()
                val fade = t.fadeFrames.coerceAtLeast(1).toFloat()
                val enter = spring(local, cfg.fps, SpringConfig(damping = 14f, stiffness = 120f))
                val fadeOut = ((seq.durationInFrames - local) / fade).coerceIn(0f, 1f)
                val opacity = (local / fade).coerceIn(0f, 1f) * fadeOut
                TitleState(
                    element = t,
                    opacity = opacity,
                    offsetY = interpolate(enter, 0f to 1f, -0.06f to 0f),
                    scale = interpolate(enter, 0f to 1f, 0.92f to 1f),
                )
            }
        }

        // Proyección del sol en pantalla y oclusión por el planeta.
        val sunFar = camera.eye + sunDir * 200f
        val clip = camera.viewProjection.transformPoint(sunFar)
        var visibility = 0f
        var ndcX = 0f
        var ndcY = 0f
        if (clip[3] > 0f) {
            ndcX = clip[0] / clip[3]
            ndcY = clip[1] / clip[3]
            visibility = 1f
            planets.firstOrNull()?.let { p ->
                // Distancia mínima entre el rayo ojo→sol y el centro del planeta (en el origen).
                val toCenter = Vec3.ZERO - camera.eye
                val tClosest = toCenter dot sunDir
                if (tClosest > 0f) {
                    val closest = camera.eye + sunDir * tClosest
                    val d = closest.length()
                    val r = p.element.radius
                    visibility *= smoothstep(r * 0.985f, r * 1.12f, d)
                }
            }
        }

        return FrameState(f, time, camera, sunDir, ndcX, ndcY, visibility, planets, rings, titles)
    }

    fun evaluateCamera(scene: Scene3D, frame: Float): CameraState {
        val kfs = scene.camera.keyframes
        val a: CameraKeyframe
        val b: CameraKeyframe
        val t: Float
        when {
            frame <= kfs.first().frame -> { a = kfs.first(); b = a; t = 0f }
            frame >= kfs.last().frame -> { a = kfs.last(); b = a; t = 0f }
            else -> {
                var i = 0
                while (frame > kfs[i + 1].frame) i++
                a = kfs[i]; b = kfs[i + 1]
                val raw = (frame - a.frame) / (b.frame - a.frame).toFloat()
                t = Easing.byName(b.easing)(raw)
            }
        }
        fun lerp(x: Float, y: Float) = x + (y - x) * t
        val distance = lerp(a.distance, b.distance)
        val yaw = Math.toRadians(lerp(a.yawDeg, b.yawDeg).toDouble())
        val pitch = Math.toRadians(lerp(a.pitchDeg, b.pitchDeg).toDouble())
        val roll = Math.toRadians(lerp(a.rollDeg, b.rollDeg).toDouble()).toFloat()
        val fov = lerp(a.fovDeg, b.fovDeg)
        val target = Vec3(0f, lerp(a.targetY, b.targetY), 0f)

        var eye = target + Vec3(
            (distance * cos(pitch) * sin(yaw)).toFloat(),
            (distance * sin(pitch)).toFloat(),
            (distance * cos(pitch) * cos(yaw)).toFloat(),
        )
        var lookTarget = target
        if (scene.camera.shake > 0f) {
            val s = shake(scene.camera.shakeSeed, frame / scene.config.fps) * (scene.camera.shake * 0.012f * distance)
            eye += s
            lookTarget += s * 0.5f
        }
        val forward = (lookTarget - eye).normalized()
        val right = (forward cross Vec3.UP).normalized()
        val baseUp = right cross forward
        val up = (baseUp * cos(roll) + right * sin(roll)).normalized()
        val view = Mat4.lookAt(eye, lookTarget, up)
        val proj = Mat4.perspective(fov, scene.config.aspect, NEAR, FAR)
        return CameraState(eye, lookTarget, up, fov, view, proj)
    }

    /** Ruido suave determinista: suma de senoides con fases sembradas. */
    private fun shake(seed: Long, t: Float): Vec3 {
        val rnd = SeededRandom(seed)
        fun axis(): Float {
            var v = 0f
            for (k in 1..3) {
                val freq = rnd.range(0.15f, 0.6f) * k
                val phase = rnd.range(0f, 6.2831855f)
                v += sin(t * freq * 6.2831855f + phase) / k
            }
            return v
        }
        return Vec3(axis(), axis(), axis())
    }

    fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
