package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.EnvironmentSpec
import com.viralstudio.ai.engine.project.GroundSpec
import com.viralstudio.ai.engine.project.LightSpec
import com.viralstudio.ai.engine.project.PostSpec

/** Presets de mundo e iluminación: pocas opciones bien ajustadas en lugar de valores sueltos. */
object Presets {

    val WORLDS = listOf("ciudad_dia", "ciudad_noche", "mapa", "estudio", "espacio", "tejido")
    val LIGHTS = listOf("sol", "nublado", "noche", "estudio", "dramatica")

    fun environment(world: String): EnvironmentSpec = when (world) {
        "ciudad_noche" -> EnvironmentSpec(
            type = "gradient", top = "#04060c", bottom = "#18202e", horizon = "#1a2233", stars = 0.15f,
            fogColor = "#141a24", fogDensity = 0.012f, ground = GroundSpec(color = "#1a1d22", size = 400f, roughness = 0.9f),
        )
        "mapa" -> EnvironmentSpec(
            type = "gradient", top = "#dfe3e8", bottom = "#e4e1db", horizon = "#e9e7e2",
            fogColor = "#e4e1db", fogDensity = 0.004f, ground = GroundSpec(color = "#d8d4cb", size = 600f, roughness = 1f),
        )
        "estudio" -> EnvironmentSpec(type = "studio", top = "#202226", bottom = "#0b0c0e", horizon = "#16181b", ground = GroundSpec(color = "#1b1c1f", size = 80f, roughness = 0.8f))
        "espacio" -> EnvironmentSpec(type = "space", stars = 0.7f, nebula = 0.25f)
        "tejido" -> EnvironmentSpec(type = "gradient", top = "#2a0d10", bottom = "#0a0304", horizon = "#1d0709", fogColor = "#1d0709", fogDensity = 0.03f)
        else -> EnvironmentSpec(
            type = "sky", top = "#5d8fd0", bottom = "#d6e3ee", horizon = "#eef2f4",
            fogColor = "#c9d6e0", fogDensity = 0.006f, ground = GroundSpec(color = "#6b7268", size = 500f, roughness = 0.95f),
        )
    }

    fun lights(preset: String): List<LightSpec> = when (preset) {
        "nublado" -> listOf(
            LightSpec("hemisphere", intensity = 1.1f, skyColor = "#dfe6ee", groundColor = "#55585c"),
            LightSpec("directional", intensity = 0.8f, direction = listOf(-0.3f, -1f, -0.4f), castShadow = true),
        )
        "noche" -> listOf(
            LightSpec("hemisphere", intensity = 0.35f, skyColor = "#3a4a6a", groundColor = "#101216"),
            LightSpec("directional", color = "#9fb4ff", intensity = 0.45f, direction = listOf(0.4f, -1f, 0.3f), castShadow = true),
        )
        "estudio" -> listOf(
            LightSpec("directional", intensity = 1.6f, direction = listOf(-0.5f, -0.8f, -0.6f), castShadow = true),
            LightSpec("directional", color = "#c9d8ff", intensity = 0.5f, direction = listOf(0.7f, -0.3f, -0.2f)),
            LightSpec("directional", intensity = 0.9f, direction = listOf(0f, -0.2f, 1f)),
            LightSpec("ambient", intensity = 0.15f),
        )
        "dramatica" -> listOf(
            LightSpec("directional", color = "#ffd9a8", intensity = 2.2f, direction = listOf(-0.9f, -0.45f, -0.2f), castShadow = true),
            LightSpec("hemisphere", intensity = 0.25f, skyColor = "#4a5a7a", groundColor = "#120c0a"),
        )
        else -> listOf(
            LightSpec("directional", color = "#fff3e2", intensity = 2.1f, direction = listOf(-0.45f, -1f, -0.35f), castShadow = true),
            LightSpec("hemisphere", intensity = 0.65f, skyColor = "#bcd2ec", groundColor = "#5b5a52"),
        )
    }

    /** Postproceso sobrio: el bloom sólo resalta luces reales (faros, pantallas). */
    fun post(world: String, lighting: String): PostSpec = when {
        world == "ciudad_noche" || lighting == "noche" -> PostSpec(exposure = 1.1f, bloom = 0.35f, bloomThreshold = 0.85f, vignette = 0.3f, contrast = 1.05f)
        world == "mapa" -> PostSpec(exposure = 1.0f, bloom = 0.1f, bloomThreshold = 0.95f, vignette = 0.12f, saturation = 1.05f)
        else -> PostSpec(exposure = 1.0f, bloom = 0.15f, bloomThreshold = 0.9f, vignette = 0.22f, contrast = 1.04f)
    }
}
