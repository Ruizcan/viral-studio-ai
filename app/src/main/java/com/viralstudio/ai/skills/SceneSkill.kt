package com.viralstudio.ai.skills

import com.viralstudio.ai.engine.scene.Scene3D
import kotlinx.serialization.Serializable

/**
 * Parámetros que el usuario (o un agente automático) entrega a una Skill.
 * Todos son opcionales para la Skill: cada una documenta cuáles usa.
 */
@Serializable
data class SkillParams(
    val title: String = "Planeta Tierra",
    val subtitle: String = "Nuestro hogar en el cosmos",
    val durationSeconds: Int = 12,
    val seed: Long = 1L,
    /** 0..1: densidad de partículas (afecta al rendimiento). */
    val particleDensity: Float = 0.6f,
    /** 0..1: cobertura de nubes. */
    val cloudCoverage: Float = 0.45f,
) {
    fun validate(): List<String> = buildList {
        if (durationSeconds !in MIN_DURATION..MAX_DURATION) add("La duración debe estar entre $MIN_DURATION y $MAX_DURATION s")
        if (particleDensity !in 0f..1f) add("La densidad de partículas debe estar entre 0 y 1")
        if (cloudCoverage !in 0f..1f) add("La cobertura de nubes debe estar entre 0 y 1")
        if (title.length > 60) add("El título no puede superar 60 caracteres")
        if (subtitle.length > 80) add("El subtítulo no puede superar 80 caracteres")
    }

    companion object {
        const val MIN_DURATION = 5
        const val MAX_DURATION = 60
    }
}

/**
 * Una Skill de escena: conocimiento empaquetado que transforma parámetros de alto nivel en
 * una escena 3D declarativa. Es el análogo en Android de las Agent Skills de Remotion: la
 * Skill no dibuja nada, sólo describe QUÉ debe aparecer en cada frame.
 */
interface SceneSkill {
    val id: String
    val displayName: String
    val description: String
    fun build(params: SkillParams): Scene3D
}

object SkillRegistry {
    val all: List<SceneSkill> = listOf(EarthCinematicSkill)
    fun byId(id: String): SceneSkill? = all.firstOrNull { it.id == id }
}
