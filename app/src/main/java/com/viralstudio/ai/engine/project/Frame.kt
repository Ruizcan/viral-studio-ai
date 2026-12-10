package com.viralstudio.ai.engine.project

import kotlinx.serialization.Serializable

/*
 * Resultado de evaluar un proyecto en un frame: datos puros (sin OpenGL) que describen
 * EXACTAMENTE qué dibujar. Lo consumen el renderer de Android (GLES 3) y el arnés WebGL2
 * de verificación, con los mismos shaders.
 */

@Serializable
data class FrameScene(
    val frame: Int,
    val primary: SceneFrame,
    /** Escena entrante durante una transición. */
    val secondary: SceneFrame? = null,
    val transition: TransitionFrame? = null,
)

@Serializable
data class TransitionFrame(
    /** 0 fade, 1 crossfade, 2 wipe, 3 slide, 4 zoom, 5 flash, 6 blur */
    val type: Int,
    val progress: Float,
    /** Dirección unitaria en pantalla (wipe/slide). */
    val dirX: Float,
    val dirY: Float,
    val color: FloatArray,
)

@Serializable
data class SceneFrame(
    val sceneIndex: Int,
    val sceneId: String,
    val time: Float,
    val camera: CameraFrame,
    val env: EnvFrame,
    val lights: LightsFrame,
    val shadow: ShadowFrame? = null,
    val draws: List<DrawItem>,
    val atmospheres: List<AtmosphereDraw>,
    val particles: List<ParticleDraw>,
    val texts: List<TextFrame>,
    val post: PostFrame,
    /** Primitivas de motion graphics en px del lienzo 1080×1920, en orden de dibujo. */
    val overlay: List<OverlayOp> = emptyList(),
    /** Cuántas de las últimas primitivas de [overlay] son subtítulos (para el QC; no se serializa). */
    @kotlinx.serialization.Transient val subtitleOps: Int = 0,
    /** Posiciones mundiales de los nodos con id (para el QC; no se serializa). */
    @kotlinx.serialization.Transient val positions: Map<String, FloatArray> = emptyMap(),
)

@Serializable
data class CameraFrame(
    val position: FloatArray,
    val target: FloatArray,
    val fov: Float,
    val near: Float,
    val far: Float,
    val view: FloatArray,
    val proj: FloatArray,
    val viewProj: FloatArray,
    val invViewProj: FloatArray,
    /** Distancia de enfoque (DOF) y fuerza 0..1 (0 = sin DOF). */
    val focus: Float,
    val aperture: Float,
)

@Serializable
data class EnvFrame(
    /** 0 space, 1 gradient, 2 sky, 3 studio, 4 image */
    val type: Int,
    val top: FloatArray,
    val bottom: FloatArray,
    val horizon: FloatArray,
    val stars: Float,
    val nebula: Float,
    val nebulaColor: FloatArray,
    val fogColor: FloatArray,
    val fogDensity: Float,
    val image: String? = null,
    val seed: Float,
    /** Dirección hacia el sol principal (para el disco solar del cielo). */
    val sunDir: FloatArray,
)

@Serializable
data class LightsFrame(
    /** Hasta 2 luces direccionales: dirección HACIA la luz (3) + color·intensidad (3). */
    val dirCount: Int,
    val dirs: FloatArray,
    /** Hasta 4 puntuales: posición (3) + alcance (1) y color·intensidad (3) + 0 (1). */
    val pointCount: Int,
    val points: FloatArray,
    val sky: FloatArray,
    val ground: FloatArray,
)

@Serializable
data class ShadowFrame(
    val lightViewProj: FloatArray,
    /** Tamaño de un texel en unidades de mundo (para el sesgo). */
    val texelWorld: Float,
)

@Serializable
data class MaterialFrame(
    val color: FloatArray,
    val metallic: Float,
    val roughness: Float,
    val emissive: FloatArray,
    val unlit: Boolean,
    /** Índice de textura procedural (ver [ProceduralTextures]) o -1. */
    val texture: Int,
    /** Imagen: "user:x.png", "asset:id" o "m:<modelo>#img<i>". */
    val image: String? = null,
    val textureScale: Float,
    val clouds: Float,
    val cloudShift: Float,
    val rim: Float,
    val rimColor: FloatArray,
    val doubleSided: Boolean,
    val opacity: Float,
)

@Serializable
data class DrawItem(
    val mesh: String,
    val model: FloatArray,
    val material: MaterialFrame,
    val skinned: Boolean = false,
    val joints: FloatArray? = null,
    /** Matrices de instancia (16 floats cada una). */
    val instances: FloatArray? = null,
    val castShadow: Boolean = true,
    val nodeId: String = "",
)

@Serializable
data class AtmosphereDraw(
    val mesh: String,
    val model: FloatArray,
    val color: FloatArray,
    val strength: Float,
)

@Serializable
data class ParticleDraw(
    val key: String,
    val model: FloatArray,
    val time: Float,
    val lifetime: Float,
    val size: Float,
    val color: FloatArray,
    val color2: FloatArray,
    val gravity: FloatArray,
    val swirl: Float,
    val additive: Boolean,
    val opacity: Float,
)

/** Aspecto de un texto (determina su textura). */
@Serializable
data class TextLook(
    val text: String,
    val subtitle: String? = null,
    val sizePx: Float,
    val subtitleSizePx: Float,
    val bold: Boolean,
    val letterSpacing: Float,
    val color: FloatArray,
    val accent: FloatArray,
    /** 0 centro, 1 izquierda, 2 derecha */
    val align: Int,
    val box: FloatArray? = null,
    val maxWidth: Float,
    val shadow: Boolean = true,
) {
    /** Clave estable para cachear la textura. */
    val key: String
        get() = listOf(text, subtitle ?: "", sizePx, subtitleSizePx, bold, letterSpacing, color.toList(), accent.toList(), align, box?.toList() ?: "", maxWidth, shadow).joinToString("|")
}

@Serializable
data class TextFrame(
    val look: TextLook,
    /** Centro en pantalla (0..1, origen arriba-izquierda). */
    val x: Float,
    val y: Float,
    val scale: Float,
    val opacity: Float,
)

@Serializable
data class PostFrame(
    val exposure: Float,
    val bloom: Float,
    val bloomThreshold: Float,
    val saturation: Float,
    val contrast: Float,
    val vignette: Float,
    val grain: Float,
    val tint: FloatArray,
)
