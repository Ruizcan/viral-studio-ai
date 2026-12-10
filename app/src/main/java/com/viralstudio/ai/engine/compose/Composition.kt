package com.viralstudio.ai.engine.compose

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * Composición declarativa universal (Etapa A).
 *
 * Una Composition describe QUÉ ocurre y CUÁNDO, no cómo dibujarlo: entidades (con jerarquía,
 * capas y restricciones), trayectorias, eventos anclados a frases de la narración y planos de
 * cámara con tipo semántico. CompositionCompiler la traduce, de forma determinista, a un
 * VideoProject del motor 3D (un plano = una escena del motor, con el tiempo de las entidades
 * continuo entre planos). La IA sólo elige operaciones de esta lista cerrada: no se ejecuta
 * código generado ni se piden miles de keyframes al modelo.
 */
@Serializable
data class Composition(
    val id: String,
    val title: String,
    /** Frases de la narración, en orden. */
    val lines: List<String>,
    /**
     * Tiempos reales [inicio, fin] (s) de cada frase, medidos en el audio. Si faltan, se
     * ESTIMAN por número de palabras y el informe lo marca como estimación.
     */
    val lineTimes: List<List<Float>>? = null,
    /** Inicio real (s) de cada palabra por frase, si el alineador lo ofrece. */
    val wordTimes: List<List<Float>>? = null,
    /** Preset de mundo: ciudad_dia | ciudad_noche | mapa | estudio | espacio | tejido */
    val world: String = "ciudad_dia",
    /** Preset de luz: sol | nublado | noche | estudio | dramatica */
    val lighting: String = "sol",
    val entities: List<EntitySpec> = emptyList(),
    val paths: Map<String, PathSpec> = emptyMap(),
    val roads: List<RoadSpec> = emptyList(),
    val events: List<EventSpec> = emptyList(),
    val shots: List<ShotSpec>,
    val overlays: List<OverlaySpec> = emptyList(),
    /** Subtítulos por frase con los tiempos de [lineTimes]. */
    val captions: Boolean = true,
    /** Silencio al final (s) tras la última frase. */
    val tail: Float = 0.8f,
    val seed: Long = 1,
)

@Serializable
data class EntitySpec(
    val id: String,
    /**
     * lib:<id de biblioteca> (p. ej. lib:naturaleza.arbol) · proc:<arquetipo procedural>
     * (auto, camion, autobus, edificio, pin, semaforo, farola, marcador) · glb:<modelo>
     * (persona, robot, esqueleto) · forma:<geometría> (box, sphere, cylinder…)
     */
    val asset: String,
    val parent: String? = null,
    val at: List<Float> = listOf(0f, 0f, 0f),
    /** Euler XYZ en grados. */
    val rot: List<Float> = listOf(0f, 0f, 0f),
    val scale: Float = 1f,
    /** Tamaño [ancho, alto, fondo] para formas y arquetipos que lo admiten. */
    val size: List<Float>? = null,
    val color: String? = null,
    val emissive: String? = null,
    /** Clip de animación para modelos glb. */
    val clip: String? = null,
    /** Parámetros para componentes de biblioteca. */
    val params: Map<String, JsonElement> = emptyMap(),
    /** fondo | escena | primer_plano (orden semántico; informativo para el director). */
    val layer: String = "escena",
    val follow: FollowSpec? = null,
    /** Radio aproximado (m) para encuadrar; si falta se deduce del tipo. */
    val radius: Float? = null,
    val castShadow: Boolean = true,
)

/** Restricción "seguir trayectoria" con perfil de velocidad gobernado por eventos. */
@Serializable
data class FollowSpec(
    val path: String,
    /** Velocidad inicial (m/s). */
    val speed: Float = 8f,
    /** Desplazamiento lateral respecto del eje (m, + = derecha del sentido de marcha). */
    val lane: Float = 0f,
    /** Distancia inicial recorrida sobre la trayectoria (m). */
    val start: Float = 0f,
    /** Al llegar al final vuelve a empezar (si la trayectoria es cerrada) o se detiene. */
    val loop: Boolean = false,
)

@Serializable
data class PathSpec(
    val points: List<List<Float>>,
    val closed: Boolean = false,
)

/** Carretera generada a lo largo de una trayectoria. */
@Serializable
data class RoadSpec(
    val path: String,
    val width: Float = 7f,
    val lanes: Int = 2,
    val color: String = "#2b2e33",
    val marking: String = "#e8e4d4",
)

/**
 * Momento del video: una frase (y opcionalmente unas palabras dentro de ella) más un
 * desfase, o un tiempo absoluto [t] en segundos.
 */
@Serializable
data class Anchor(
    val line: Int? = null,
    val phrase: String? = null,
    val offset: Float = 0f,
    val t: Float? = null,
    /** Ancla al FINAL de la frase en lugar de a su inicio. */
    val end: Boolean = false,
)

@Serializable
data class EventSpec(
    val at: Anchor,
    val target: String,
    /** aparecer | desaparecer | mover_a | escalar | brillar | detener | acelerar | girar */
    val op: String,
    val value: Float? = null,
    val to: List<Float>? = null,
    val duration: Float = 0.6f,
)

@Serializable
data class ShotSpec(
    val at: Anchor,
    /**
     * general | medio | primer_plano | detalle | cenital | seguimiento | orbital | travelling |
     * dolly | revelacion | subjetiva
     */
    val type: String,
    val subject: String? = null,
    /** Punto alternativo al sujeto. */
    val target: List<Float>? = null,
    /** Distancia de encuadre (m); si falta se deduce del tipo y del tamaño del sujeto. */
    val distance: Float? = null,
    /** Lado desde el que se mira (grados alrededor de Y). */
    val angle: Float = 0f,
    /** none (corte) | crossfade | fade | wipe | slide | zoom | flash | blur */
    val transition: String = "none",
    val fov: Float? = null,
    val dof: Boolean = false,
)

@Serializable
data class OverlaySpec(
    val text: String,
    val at: Anchor,
    val until: Anchor? = null,
    val duration: Float? = null,
    /** title | subtitle | caption | label | kicker | number */
    val style: String = "label",
    /** Etiqueta pegada a una entidad. */
    val follow: String? = null,
    val x: Float = 0.5f,
    val y: Float = 0.2f,
    val enter: String = "pop",
    val box: String? = null,
    val countFrom: Float? = null,
    val countTo: Float? = null,
)
