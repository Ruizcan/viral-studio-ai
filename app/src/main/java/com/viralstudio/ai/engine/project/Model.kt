package com.viralstudio.ai.engine.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/*
 * Esquema de proyecto v2 ("VideoProject"): un video completo descrito sólo con datos.
 * Cualquier video nuevo (escenas, objetos, cámaras, luces, animaciones, textos y
 * transiciones) se crea escribiendo JSON, sin cambiar código Kotlin.
 *
 * Unidades: distancias en unidades de escena (≈ metros), ángulos en GRADOS, tiempos en
 * SEGUNDOS relativos al inicio de la escena (o de la secuencia/nodo que los contiene),
 * colores en hexadecimal "#RRGGBB" o "#RRGGBBAA".
 *
 * El esquema JSON formal está en skills/viral-studio-3d/schema/video-project.schema.json.
 */

const val PROJECT_SCHEMA_VERSION = 2

/** Formato JSON del proyecto: tolerante con claves desconocidas para poder evolucionar. */
val ProjectJson = Json {
    ignoreUnknownKeys = false
    encodeDefaults = false
    prettyPrint = true
    explicitNulls = false
    allowTrailingComma = true
}

@Serializable
data class VideoProject(
    val schemaVersion: Int = PROJECT_SCHEMA_VERSION,
    val id: String,
    val title: String,
    val description: String = "",
    /** Guion o locución: una línea por idea. Es informativo (no hay síntesis de voz). */
    val script: List<String> = emptyList(),
    /** cinematico | documental | neon | pastel */
    val style: String = "cinematico",
    /** bajo | medio | alto (puede cambiarse en la app al exportar). */
    val quality: String = "medio",
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    /**
     * Duración final deseada. Si se indica, el tiempo de TODO el proyecto se escala
     * uniformemente (escenas, keyframes, textos) para durar exactamente esto.
     */
    val targetDurationSeconds: Float? = null,
    val seed: Long = 1,
    val assets: List<AssetRef> = emptyList(),
    /** Componentes reutilizables locales: nombre → plantilla. */
    val components: Map<String, ComponentSpec> = emptyMap(),
    val scenes: List<SceneSpec>,
    /** Metadatos libres (autor, generador, licencia…). */
    val meta: Map<String, String> = emptyMap(),
)

/** Referencia a un recurso externo: modelo glTF/GLB o imagen. */
@Serializable
data class AssetRef(
    val id: String,
    /** gltf | image */
    val type: String,
    /** "library/models/persona.glb" (dentro de la app) o "user:archivo.glb" (importado). */
    val path: String,
    val license: String = "",
)

/**
 * Componente reutilizable (equivalente a un componente de React/Remotion): un árbol de
 * nodos con parámetros. En sus nodos, cualquier cadena "$nombre" se sustituye por el valor
 * del parámetro (o su valor por defecto) al instanciarlo.
 */
@Serializable
data class ComponentSpec(
    val description: String = "",
    val params: Map<String, JsonElement> = emptyMap(),
    val nodes: List<JsonElement>,
)

@Serializable
data class SceneSpec(
    val id: String,
    val name: String = "",
    val durationSeconds: Float,
    val environment: EnvironmentSpec = EnvironmentSpec(),
    val camera: CameraSpec = CameraSpec(),
    val lights: List<LightSpec> = emptyList(),
    val nodes: List<NodeSpec> = emptyList(),
    val texts: List<TextSpec> = emptyList(),
    /** Motion graphics (contadores, flechas, gráficos, minimapas, subtítulos por palabra…). */
    val graphics: List<GraphicSpec> = emptyList(),
    /** Transición DE ENTRADA desde la escena anterior (se superpone con su final). */
    val transition: TransitionSpec? = null,
    val post: PostSpec? = null,
    /** Notas del guion para esta escena (informativas). */
    val narration: String = "",
)

@Serializable
data class EnvironmentSpec(
    /** space | gradient | sky | studio | image */
    val type: String = "space",
    val top: String? = null,
    val bottom: String? = null,
    val horizon: String? = null,
    /** Densidad de estrellas 0..1 (space/sky nocturno). */
    val stars: Float? = null,
    /** Intensidad de nebulosa 0..1 (space). */
    val nebula: Float = 0f,
    val nebulaColor: String? = null,
    val fogColor: String? = null,
    /** Densidad de niebla exponencial (0 = sin niebla). */
    val fogDensity: Float = 0f,
    /** Suelo infinito opcional que recibe sombras. */
    val ground: GroundSpec? = null,
    /** Imagen de fondo (type = image): id de un asset de tipo image. */
    val image: String? = null,
)

@Serializable
data class GroundSpec(
    val color: String = "#3a4a3a",
    val y: Float = 0f,
    val size: Float = 200f,
    val roughness: Float = 0.95f,
    /** Textura procedural opcional (grass, sand, rock, water, checker…). */
    val texture: String? = null,
    val textureScale: Float = 40f,
)

@Serializable
data class CameraSpec(
    val fov: Float = 40f,
    val keyframes: List<CameraKey> = listOf(CameraKey(0f, listOf(0f, 1.5f, 8f), listOf(0f, 0f, 0f))),
    /** Temblor de cámara (amplitud en grados), determinista. */
    val shake: Float = 0f,
    /** Profundidad de campo. */
    val dof: DofSpec? = null,
    /** Trayectoria suave Catmull-Rom entre posiciones (true) o tramos rectos (false). */
    val smooth: Boolean = true,
)

@Serializable
data class CameraKey(
    val t: Float,
    val position: List<Float>,
    val target: List<Float>,
    val fov: Float? = null,
    /** Alabeo en grados. */
    val roll: Float = 0f,
    /** Curva del tramo que EMPIEZA en este keyframe. */
    val easing: String = "inOutCubic",
)

@Serializable
data class DofSpec(
    /** Distancia de enfoque; si es null se enfoca el "target" de la cámara. */
    val focusDistance: Float? = null,
    /** Fuerza del desenfoque 0..1. */
    val aperture: Float = 0.35f,
)

@Serializable
data class LightSpec(
    /** directional | point | ambient | hemisphere */
    val type: String,
    val color: String = "#ffffff",
    val intensity: Float = 1f,
    val direction: List<Float> = listOf(-0.4f, -1f, -0.3f),
    val position: List<Float> = listOf(0f, 3f, 0f),
    val range: Float = 10f,
    val skyColor: String? = null,
    val groundColor: String? = null,
    val castShadow: Boolean = false,
    /** Animaciones de "intensity" o "position". */
    val animations: List<AnimationSpec> = emptyList(),
)

@Serializable
data class NodeSpec(
    val id: String = "",
    val position: List<Float> = listOf(0f, 0f, 0f),
    /** Euler XYZ en grados. */
    val rotation: List<Float> = listOf(0f, 0f, 0f),
    @Serializable(with = FlexVec3Serializer::class)
    val scale: List<Float> = listOf(1f, 1f, 1f),
    val geometry: GeometrySpec? = null,
    val material: MaterialSpec? = null,
    /** Modelo glTF/GLB con animación esquelética opcional. */
    val model: ModelSpec? = null,
    /** Instancia de un componente local o de la biblioteca ("planetas.tierra"). */
    val component: String? = null,
    val params: Map<String, JsonElement> = emptyMap(),
    val children: List<NodeSpec> = emptyList(),
    val animations: List<AnimationSpec> = emptyList(),
    /** Rotación continua en grados/segundo (XYZ). */
    val spin: List<Float>? = null,
    val orbit: OrbitSpec? = null,
    /** Flotación senoidal: amplitud (unidades) y periodo (s) en Y. */
    val bob: BobSpec? = null,
    /** Pulso de escala (latido): amplitud relativa y periodo (s). */
    val pulse: BobSpec? = null,
    /** Secuencia: visible sólo entre from y to (s). Dentro, el tiempo local empieza en 0. */
    val from: Float? = null,
    val to: Float? = null,
    /** Desplaza el tiempo local del subárbol (s) y lo acelera/frena. */
    val timeOffset: Float = 0f,
    val timeScale: Float = 1f,
    val instances: InstanceSpec? = null,
    val particles: ParticleSpec? = null,
    val castShadow: Boolean = true,
    val visible: Boolean = true,
)

@Serializable
data class GeometrySpec(
    /**
     * sphere | box | roundedBox | cylinder | cone | capsule | torus | plane | disk | ring |
     * lathe | tube | helix | terrain | rock | blob | tissue | branch | bundle
     */
    val type: String,
    val radius: Float = 1f,
    val width: Float = 1f,
    val height: Float = 1f,
    val depth: Float = 1f,
    val radiusTop: Float? = null,
    val radiusBottom: Float? = null,
    val innerRadius: Float = 0.5f,
    val tube: Float = 0.25f,
    val cornerRadius: Float = 0.1f,
    val segments: Int = 48,
    val rings: Int = 24,
    /** Perfil de revolución (lathe): lista de [radio, y]. */
    val profile: List<List<Float>> = emptyList(),
    /** Recorrido del tubo: lista de [x, y, z]. */
    val path: List<List<Float>> = emptyList(),
    val turns: Float = 3f,
    /** Amplitud del relieve (terrain, rock, blob). */
    val amplitude: Float = 0.3f,
    val frequency: Float = 1.5f,
    val seed: Long = 1,
    /** Sombreado plano (aspecto low-poly). */
    val flat: Boolean = false,
    /** tissue: relieve de la cara inferior (para que encaje con la capa de debajo). */
    val amplitudeBottom: Float = 0f,
    val seedBottom: Long? = null,
    /** branch: ramas por nivel · bundle: número de fibras. */
    val count: Int = 3,
    /** branch: niveles de ramificación (0–3). */
    val levels: Int = 2,
    /** branch: longitud de cada rama respecto de su rama madre. */
    val branchLength: Float = 0.4f,
    /** branch: ramas sólo en el plano XY. */
    val planar: Boolean = false,
    /** Corte transversal: elimina la mitad z > 0 y la cierra con una cara plana (vista interior). */
    val cut: Boolean = false,
)

@Serializable
data class MaterialSpec(
    val color: String = "#cccccc",
    val metallic: Float = 0f,
    val roughness: Float = 0.6f,
    val emissive: String? = null,
    val emissiveIntensity: Float = 0f,
    val opacity: Float = 1f,
    /** Sin iluminación (color plano + emisivo). */
    val unlit: Boolean = false,
    /**
     * Textura procedural: earth | moon | mars | mercury | venus | jupiter | saturn | uranus |
     * neptune | sun | brain | skin | wood | marble | rock | sand | grass | water | leaves |
     * metal | checker | stripes | noise | nebula
     */
    val texture: String? = null,
    /** Imagen (id de asset de tipo image) como textura de color. */
    val image: String? = null,
    val textureScale: Float = 1f,
    /** Nubes animadas sobre la textura (0..1), para planetas. */
    val clouds: Float = 0f,
    /** Halo atmosférico alrededor (planetas). */
    val atmosphere: String? = null,
    val atmosphereStrength: Float = 1f,
    /** Brillo de borde (Fresnel). */
    val rim: Float = 0f,
    val rimColor: String? = null,
    val doubleSided: Boolean = false,
)

@Serializable
data class ModelSpec(
    /** Id de un asset de tipo gltf del proyecto o de la biblioteca ("library:persona"). */
    val asset: String,
    /** Nombre del clip de animación (idle, walk, wave…). */
    val clip: String? = null,
    val clipSpeed: Float = 1f,
    val loop: Boolean = true,
    /** Tinte multiplicado sobre el color base de todas las mallas. */
    val tint: String? = null,
)

@Serializable
data class AnimationSpec(
    /**
     * position | position.x|y|z | rotation | rotation.x|y|z | scale | scale.x|y|z |
     * opacity | emissiveIntensity | intensity (luces)
     */
    val property: String,
    val keyframes: List<KeyframeSpec>,
    /** Repite la animación con periodo = último t. */
    val loop: Boolean = false,
)

@Serializable
data class KeyframeSpec(
    val t: Float,
    /** Número o lista [x, y, z]. */
    val v: JsonElement,
    /** Curva del tramo que EMPIEZA en este keyframe. */
    val easing: String = "inOutCubic",
)

@Serializable
data class OrbitSpec(
    val radius: Float,
    /** Grados por segundo. */
    val speed: Float = 20f,
    val phase: Float = 0f,
    /** Inclinación del plano orbital (grados). */
    val tilt: Float = 0f,
    val center: List<Float> = listOf(0f, 0f, 0f),
    /** Orienta el nodo (+Z) en la dirección del movimiento. */
    val faceForward: Boolean = false,
)

@Serializable
data class BobSpec(val amplitude: Float = 0.1f, val period: Float = 2f, val phase: Float = 0f)

@Serializable
data class InstanceSpec(
    val count: Int,
    /** ring | circle | sphere | box | grid | disk | cluster */
    val distribution: String = "sphere",
    val radius: Float = 5f,
    val innerRadius: Float = 0f,
    val size: List<Float> = listOf(10f, 1f, 10f),
    val scaleMin: Float = 0.6f,
    val scaleMax: Float = 1.4f,
    /** Rotación propia aleatoria de cada instancia (grados/s máximos). */
    val spin: Float = 0f,
    /** Velocidad de giro de todo el conjunto alrededor de Y (grados/s). */
    val revolve: Float = 0f,
    val thickness: Float = 0.2f,
    val seed: Long = 1,
)

@Serializable
data class ParticleSpec(
    val count: Int = 300,
    /** point | sphere | ring | box | disk */
    val emitter: String = "sphere",
    val radius: Float = 1f,
    val size: Float = 0.06f,
    val color: String = "#ffffff",
    val color2: String? = null,
    val lifetime: Float = 3f,
    val speed: Float = 1f,
    val direction: List<Float> = listOf(0f, 1f, 0f),
    /** Apertura del cono de emisión en grados (180 = todas las direcciones). */
    val spread: Float = 180f,
    val gravity: List<Float> = listOf(0f, 0f, 0f),
    /** Giro alrededor del eje Y (grados/s) para remolinos. */
    val swirl: Float = 0f,
    val additive: Boolean = true,
    val opacity: Float = 1f,
    val seed: Long = 1,
)

@Serializable
data class TextSpec(
    val text: String,
    val subtitle: String? = null,
    /** title | subtitle | caption | label | kicker | number */
    val style: String = "title",
    /** Centro del bloque en pantalla (0..1, origen arriba-izquierda). */
    val x: Float = 0.5f,
    val y: Float = 0.75f,
    /** Tamaño del texto en px a 1080 de ancho (por defecto según el estilo). */
    val size: Float? = null,
    val color: String = "#ffffff",
    val accent: String? = null,
    /** center | left | right */
    val align: String = "center",
    val from: Float = 0f,
    /** Fin (s); por defecto el final de la escena. */
    val to: Float? = null,
    /** fade | rise | pop | typewriter | slide | zoom | none */
    val enter: String = "rise",
    /** fade | fall | zoom | none */
    val exit: String = "fade",
    val animDuration: Float = 0.5f,
    /** Caja de fondo detrás del texto ("#00000099"). */
    val box: String? = null,
    val uppercase: Boolean? = null,
    val maxWidth: Float = 0.86f,
    /** Etiqueta 3D: sigue la posición en pantalla de este nodo. */
    val follow: String? = null,
    val followOffset: List<Float> = listOf(0f, 0f, 0f),
    /** Contador animado: el texto incluye "{n}" que se sustituye por el número. */
    val countFrom: Float? = null,
    val countTo: Float? = null,
    val decimals: Int = 0,
)

@Serializable
data class TransitionSpec(
    /** fade | crossfade | wipe | slide | zoom | flash | blur | none */
    val type: String = "crossfade",
    val duration: Float = 0.6f,
    /** left | right | up | down (wipe/slide) */
    val direction: String = "left",
    val color: String? = null,
)

@Serializable
data class PostSpec(
    val exposure: Float? = null,
    val bloom: Float? = null,
    val bloomThreshold: Float? = null,
    val saturation: Float? = null,
    val contrast: Float? = null,
    val vignette: Float? = null,
    val grain: Float? = null,
    val tint: String? = null,
)

/** Acepta un número (escala uniforme) o una lista [x, y, z]. */
object FlexVec3Serializer : JsonTransformingSerializer<List<Float>>(ListSerializer(Float.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) buildJsonArray { repeat(3) { add(element) } } else element
}
