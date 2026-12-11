package com.viralstudio.ai.engine.compose

import kotlinx.serialization.Serializable

/**
 * Sonido de una composición: música, ambiente y efectos. Con [auto], el compilador coloca
 * efectos donde ocurre algo (frenadas, aceleraciones, apariciones, gráficos, cortes con
 * transición y el cierre). Todo se sintetiza (audio/SoundDesign): original y sin licencias.
 */
@Serializable
data class SoundSpec(
    /** Ver SoundCatalog.MUSIC (ninguno = sin música). */
    val music: String = "curiosidad",
    val musicGain: Float = 0.42f,
    /** Ver SoundCatalog.AMBIENCES (null = sin ambiente). */
    val ambience: String? = null,
    val ambienceGain: Float = 0.3f,
    val auto: Boolean = true,
    val cues: List<SoundCue> = emptyList(),
    /** Cierre sonoro intencionado tras la última frase (acorde + campana) y fundido final. */
    val outro: Boolean = true,
)

@Serializable
data class SoundCue(val at: Anchor, val id: String, val gain: Float = 0.5f)

/** Plan ya resuelto en tiempo absoluto (lo que mezclan Android y el PC). */
@Serializable
data class SoundPlan(
    val total: Float,
    val music: String,
    val musicGain: Float,
    val ambience: String?,
    val ambienceGain: Float,
    val cues: List<PlannedSound>,
    val seed: Int,
)

@Serializable
data class PlannedSound(val t: Float, val id: String, val gain: Float, val why: String = "")
