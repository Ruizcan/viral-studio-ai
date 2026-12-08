package com.viralstudio.ai.skills

import com.viralstudio.ai.core.math.Vec3
import com.viralstudio.ai.core.timeline.EasingName
import com.viralstudio.ai.core.timeline.SeededRandom
import com.viralstudio.ai.core.timeline.Sequence
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.engine.scene.CameraKeyframe
import com.viralstudio.ai.engine.scene.CameraTrack
import com.viralstudio.ai.engine.scene.ColorRgb
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.engine.scene.SceneElement
import com.viralstudio.ai.engine.scene.SceneEvaluator
import com.viralstudio.ai.engine.scene.SunLight

/**
 * Skill "Tierra cinematográfica": aproximación desde el espacio profundo, órbita hasta el
 * terminador con amanecer sobre el limbo, anillo de partículas y alejamiento final.
 *
 * Estructura (proporcional a la duración):
 *  - 0 %–30 %  : establecimiento — planeta pequeño, campo de estrellas, entra el título.
 *  - 30 %–65 % : aproximación — dolly-in con easing cinematográfico, aparece el anillo.
 *  - 65 %–85 % : primer plano — órbita hacia el lado nocturno, el sol asoma tras el limbo.
 *  - 85 %–100 %: salida — alejamiento suave y título final.
 *
 * La semilla varía de forma determinista la órbita, la luz y la paleta.
 */
object EarthCinematicSkill : SceneSkill {
    override val id = "earth-cinematic"
    override val displayName = "Tierra cinematográfica"
    override val description =
        "Aproximación orbital al planeta Tierra con nubes animadas, luces nocturnas, atmósfera, " +
            "amanecer tras el limbo, anillo de partículas y títulos."

    private val nebulaPalette = listOf(0x3A1E6E, 0x1E3A6E, 0x5A1E4E, 0x1E5A5A, 0x4A2A10)
    private val ringPalette = listOf(0xFFC46B to 0x6BD8FF, 0xFF8A5B to 0xB18CFF, 0x7CFFB2 to 0x6BB8FF, 0xFFE08A to 0xFF6BA8)

    override fun build(params: SkillParams): Scene3D {
        val errors = params.validate()
        require(errors.isEmpty()) { errors.joinToString() }
        val cfg = VideoConfig.tiktok(params.durationSeconds)
        val n = cfg.durationInFrames
        fun at(p: Float) = (n * p).toInt().coerceIn(0, n)
        val rnd = SeededRandom(params.seed)

        val yawBase = rnd.range(-25f, 25f)
        val dir = if (rnd.nextFloat() < 0.5f) 1f else -1f
        val pitchBase = rnd.range(-4f, 10f)

        val keyframes = listOf(
            CameraKeyframe(at(0f), distance = 15f, yawDeg = yawBase - 70f * dir, pitchDeg = pitchBase + 16f, fovDeg = 34f, targetY = 0.55f, rollDeg = -4f * dir),
            CameraKeyframe(at(0.30f), distance = 7.5f, yawDeg = yawBase - 35f * dir, pitchDeg = pitchBase + 10f, fovDeg = 38f, targetY = 0.45f, easing = EasingName.CINEMATIC),
            CameraKeyframe(at(0.62f), distance = 3.4f, yawDeg = yawBase + 5f * dir, pitchDeg = pitchBase + 2f, fovDeg = 42f, targetY = 0.15f, rollDeg = 3f * dir, easing = EasingName.IN_OUT_CUBIC),
            CameraKeyframe(at(0.82f), distance = 3.0f, yawDeg = yawBase + 25f * dir, pitchDeg = pitchBase - 2f, fovDeg = 44f, targetY = 0.05f, rollDeg = 5f * dir, easing = EasingName.IN_OUT_SINE),
            CameraKeyframe(at(1f), distance = 5.6f, yawDeg = yawBase + 30f * dir, pitchDeg = pitchBase + 3f, fovDeg = 40f, targetY = 0.25f, rollDeg = 0f, easing = EasingName.IN_OUT_CUBIC),
        )

        val (ringA, ringB) = ringPalette[(rnd.nextFloat() * ringPalette.size).toInt().coerceAtMost(ringPalette.size - 1)]
        val nebula = nebulaPalette[(rnd.nextFloat() * nebulaPalette.size).toInt().coerceAtMost(nebulaPalette.size - 1)]

        val particleCount = (600 + params.particleDensity * 4400).toInt()
        val elements = buildList {
            add(SceneElement.Background(nebulaColor = ColorRgb.hex(nebula), nebulaIntensity = 0.32f, seed = params.seed))
            add(SceneElement.Starfield(count = 3000, seed = params.seed + 11))
            add(
                SceneElement.Planet(
                    rotationDegPerSecond = 5f,
                    cloudCoverage = params.cloudCoverage,
                    seed = params.seed,
                ),
            )
            if (particleCount > 0) {
                add(
                    SceneElement.ParticleRing(
                        count = particleCount,
                        innerRadius = 1.55f,
                        outerRadius = 2.5f,
                        thickness = 0.06f,
                        tiltDeg = rnd.range(12f, 26f) * dir,
                        seed = params.seed + 29,
                        colorA = ColorRgb.hex(ringA),
                        colorB = ColorRgb.hex(ringB),
                        sizePx = 6f,
                        speed = 0.35f,
                        visibility = Sequence(at(0.22f), n - at(0.22f)),
                        fadeFrames = cfg.fps * 2,
                    ),
                )
            }
            if (params.title.isNotBlank() || params.subtitle.isNotBlank()) {
                add(
                    SceneElement.Title(
                        text = params.title,
                        subtitle = params.subtitle,
                        visibility = Sequence(at(0.06f), at(0.40f) - at(0.06f)),
                        fadeFrames = (cfg.fps * 0.6f).toInt(),
                        y = 0.66f,
                    ),
                )
                add(
                    SceneElement.Title(
                        text = params.title,
                        subtitle = "",
                        visibility = Sequence(at(0.86f), n - at(0.86f)),
                        fadeFrames = (cfg.fps * 0.6f).toInt(),
                        y = 0.80f,
                        accent = ColorRgb.hex(ringB),
                    ),
                )
            }
        }

        val draft = Scene3D(
            config = cfg,
            camera = CameraTrack(keyframes, shake = 0.35f, shakeSeed = params.seed + 3),
            sun = SunLight(direction = Vec3(0f, 0f, -1f), intensity = 1.25f, glow = 1f),
            elements = elements,
            exposure = 1.1f,
            vignette = 0.4f,
        )
        // Amanecer orbital: el sol se coloca DETRÁS del planeta, ligeramente por encima de su
        // centro visto desde la posición final de la cámara. Durante el primer plano (planeta
        // grande en pantalla) el disco solar queda eclipsado; al alejarse la cámara el planeta
        // se encoge y el sol asoma por el limbo superior: el momento cumbre del video.
        val endCam = SceneEvaluator.evaluateCamera(draft, (n - 1).toFloat())
        val forward = (Vec3.ZERO - endCam.eye).normalized()
        val alpha = Math.toRadians(rnd.range(12.5f, 14.5f).toDouble())
        val sunDir = (forward * kotlin.math.cos(alpha).toFloat() + endCam.up * kotlin.math.sin(alpha).toFloat()).normalized()
        return draft.copy(sun = draft.sun.copy(direction = sunDir))
    }
}
