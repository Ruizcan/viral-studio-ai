package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.VideoProject

/** Petición de generación: lo que el usuario escribe y elige en la pantalla de proyecto. */
data class GenerationRequest(
    val idea: String,
    val style: String = "cinematico",
    /** 15, 30, 60 o 90 s. */
    val durationSeconds: Int = 30,
)

data class GenerationResult(
    val project: VideoProject,
    /** Avisos para el usuario (p. ej. "textos de relleno: edítalos"). */
    val notes: List<String>,
)

/**
 * Generador de proyectos enchufable. La app trae SOLO generadores deterministas; un modelo de
 * lenguaje local (ver docs/LOCAL_LLM.md) se integraría implementando esta interfaz con
 * [usesLanguageModel] = true. Ningún generador inventa que "entiende" la idea si no lo hace.
 */
interface ProjectGenerator {
    val id: String
    val label: String
    /** true sólo si el texto lo produce un modelo de lenguaje real. */
    val usesLanguageModel: Boolean
    /** Si es false, la UI lo muestra como no disponible con [unavailableReason]. */
    val available: Boolean get() = true
    val unavailableReason: String? get() = null
    fun generate(request: GenerationRequest, library: AssetLibrary): GenerationResult
}

/** Registro de generadores conocidos por la app. */
object Generators {
    val all: List<ProjectGenerator> = listOf(TemplateGenerator, LocalLlmGenerator)
}

/**
 * Hueco para un LLM local (llama.cpp / MediaPipe LLM Inference). No está incluido: el modelo
 * ocuparía de 0,7 a 2 GB y requiere pruebas en el teléfono. Se declara como no disponible.
 */
object LocalLlmGenerator : ProjectGenerator {
    override val id = "llm-local"
    override val label = "Modelo de lenguaje local"
    override val usesLanguageModel = true
    override val available = false
    override val unavailableReason = "La IA local se usa desde la pestaña «Fábrica» (genera videos narrativos y médicos completos). Este editor de proyectos 3D sigue usando plantillas o el JSON importado."
    override fun generate(request: GenerationRequest, library: AssetLibrary): GenerationResult =
        throw UnsupportedOperationException(unavailableReason)
}
