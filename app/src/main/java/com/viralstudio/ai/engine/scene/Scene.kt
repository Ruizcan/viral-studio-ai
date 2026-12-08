package com.viralstudio.ai.engine.scene

import com.viralstudio.ai.core.math.Vec3
import com.viralstudio.ai.core.timeline.EasingName
import com.viralstudio.ai.core.timeline.Sequence
import com.viralstudio.ai.core.timeline.VideoConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Modelo DECLARATIVO de una escena 3D. Una escena es sólo datos: no contiene código de
 * renderizado ni estado mutable. El motor la evalúa frame a frame ([SceneEvaluator]) y la
 * dibuja con OpenGL ES ([com.viralstudio.ai.engine.gl.SceneRenderer]).
 *
 * Al ser serializable a JSON, una Skill (o un agente de IA) puede producir escenas sin tocar
 * el motor, igual que un agente produce componentes React para Remotion.
 */
@Serializable
data class Scene3D(
    val config: VideoConfig,
    val camera: CameraTrack,
    val sun: SunLight,
    val elements: List<SceneElement>,
    /** Exposición para el mapeo tonal (ACES). */
    val exposure: Float = 1.0f,
    /** Intensidad del viñeteado final, 0 = sin viñeta. */
    val vignette: Float = 0.35f,
) {
    /** Devuelve la lista de problemas de la escena; vacía si es válida. */
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        val kfs = camera.keyframes
        if (kfs.isEmpty()) errors += "La cámara necesita al menos un keyframe"
        for (i in 1 until kfs.size) {
            if (kfs[i].frame <= kfs[i - 1].frame) errors += "Keyframes de cámara desordenados en el índice $i"
        }
        kfs.forEach {
            if (it.frame !in 0..config.durationInFrames) errors += "Keyframe fuera de la duración: frame ${it.frame}"
            if (it.distance <= 0f) errors += "Distancia de cámara inválida: ${it.distance}"
            if (it.fovDeg !in 10f..120f) errors += "FOV fuera de rango: ${it.fovDeg}"
        }
        if (elements.count { it is SceneElement.Planet } > MAX_PLANETS) errors += "Máximo $MAX_PLANETS planetas"
        if (elements.count { it is SceneElement.Background } > 1) errors += "Sólo se admite un fondo"
        elements.forEach { e ->
            when (e) {
                is SceneElement.Starfield -> if (e.count !in 0..MAX_STARS) errors += "Estrellas fuera de rango (0..$MAX_STARS)"
                is SceneElement.ParticleRing -> {
                    if (e.count !in 0..MAX_PARTICLES) errors += "Partículas fuera de rango (0..$MAX_PARTICLES)"
                    if (e.innerRadius >= e.outerRadius) errors += "El radio interior del anillo debe ser menor que el exterior"
                }
                is SceneElement.Planet -> {
                    if (e.radius <= 0f) errors += "Radio de planeta inválido"
                    if (e.cloudCoverage !in 0f..1f) errors += "Cobertura de nubes debe estar en [0,1]"
                }
                is SceneElement.Title -> if (e.text.isBlank() && e.subtitle.isBlank()) errors += "Título vacío"
                is SceneElement.Background -> Unit
            }
        }
        return errors
    }

    fun toJson(): String = SceneJson.encodeToString(serializer(), this)

    companion object {
        const val MAX_PLANETS = 1
        const val MAX_STARS = 6000
        const val MAX_PARTICLES = 8000

        fun fromJson(json: String): Scene3D = SceneJson.decodeFromString(serializer(), json)
    }
}

val SceneJson = Json {
    prettyPrint = false
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}

@Serializable
data class ColorRgb(val r: Float, val g: Float, val b: Float) {
    fun toArray() = floatArrayOf(r, g, b)

    companion object {
        fun hex(v: Int) = ColorRgb(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f)
    }
}

/**
 * Keyframe de cámara en coordenadas esféricas alrededor de un objetivo. Interpolar en
 * esféricas produce órbitas suaves (lo natural en cinematografía espacial).
 */
@Serializable
data class CameraKeyframe(
    val frame: Int,
    val distance: Float,
    val yawDeg: Float,
    val pitchDeg: Float,
    val fovDeg: Float = 40f,
    val rollDeg: Float = 0f,
    /** Desplazamiento vertical del punto observado (encuadre del sujeto). */
    val targetY: Float = 0f,
    /** Easing del tramo que TERMINA en este keyframe. */
    val easing: EasingName = EasingName.IN_OUT_CUBIC,
)

@Serializable
data class CameraTrack(
    val keyframes: List<CameraKeyframe>,
    /** Vibración de "cámara en mano" determinista (0 = estática). */
    val shake: Float = 0f,
    val shakeSeed: Long = 7L,
)

@Serializable
data class SunLight(
    /** Dirección HACIA el sol (no necesita estar normalizada). */
    val direction: Vec3,
    val color: ColorRgb = ColorRgb(1f, 0.96f, 0.88f),
    val intensity: Float = 1.2f,
    /** Intensidad del halo/destello del sol en pantalla. */
    val glow: Float = 1f,
)

@Serializable
sealed interface SceneElement {

    @Serializable
    @SerialName("background")
    data class Background(
        val topColor: ColorRgb = ColorRgb.hex(0x02030A),
        val bottomColor: ColorRgb = ColorRgb.hex(0x070B1E),
        val nebulaColor: ColorRgb = ColorRgb.hex(0x3A1E6E),
        val nebulaIntensity: Float = 0.35f,
        val seed: Long = 1L,
    ) : SceneElement

    @Serializable
    @SerialName("starfield")
    data class Starfield(
        val count: Int = 2500,
        val seed: Long = 1L,
        val radius: Float = 80f,
        val twinkle: Float = 1f,
    ) : SceneElement

    @Serializable
    @SerialName("planet")
    data class Planet(
        val radius: Float = 1f,
        val rotationDegPerSecond: Float = 6f,
        val axialTiltDeg: Float = 23.4f,
        val cloudCoverage: Float = 0.45f,
        val seed: Long = 1L,
        val oceanDeep: ColorRgb = ColorRgb.hex(0x031A3D),
        val oceanShallow: ColorRgb = ColorRgb.hex(0x0E5A8A),
        val landLow: ColorRgb = ColorRgb.hex(0x2F5E24),
        val landHigh: ColorRgb = ColorRgb.hex(0x6B5A3A),
        val atmosphereColor: ColorRgb = ColorRgb.hex(0x4DA6FF),
        /** Grosor relativo de la capa atmosférica (0.02..0.2 del radio). */
        val atmosphereThickness: Float = 0.08f,
        val cityLights: Float = 1f,
    ) : SceneElement

    @Serializable
    @SerialName("particleRing")
    data class ParticleRing(
        val count: Int = 2500,
        val innerRadius: Float = 1.6f,
        val outerRadius: Float = 2.6f,
        val thickness: Float = 0.08f,
        val tiltDeg: Float = 18f,
        val seed: Long = 1L,
        val colorA: ColorRgb = ColorRgb.hex(0xFFC46B),
        val colorB: ColorRgb = ColorRgb.hex(0x6BD8FF),
        val sizePx: Float = 4f,
        /** Velocidad angular base (radianes por segundo) en el radio interior. */
        val speed: Float = 0.5f,
        val visibility: Sequence,
        val fadeFrames: Int = 30,
    ) : SceneElement

    @Serializable
    @SerialName("title")
    data class Title(
        val text: String,
        val subtitle: String = "",
        val visibility: Sequence,
        val fadeFrames: Int = 18,
        /** Posición vertical del centro del bloque, en NDC (-1 abajo, 1 arriba). */
        val y: Float = 0.62f,
        val accent: ColorRgb = ColorRgb.hex(0x7FD4FF),
    ) : SceneElement
}
