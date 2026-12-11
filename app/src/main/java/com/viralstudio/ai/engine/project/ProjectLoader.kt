package com.viralstudio.ai.engine.project

import kotlinx.serialization.SerializationException

/**
 * Carga un proyecto desde texto JSON y devuelve TODOS los problemas encontrados (sintaxis,
 * campos desconocidos, referencias, rangos) con su ruta JSON, en español. Lo usan la pantalla
 * de importación y las pruebas: un proyecto con errores nunca llega al renderer.
 */
object ProjectLoader {
    class Result(val project: VideoProject?, val errors: List<ValidationError>) {
        val ok: Boolean get() = project != null && errors.isEmpty()
    }

    fun parse(json: String): Result = try {
        Result(ProjectJson.decodeFromString(VideoProject.serializer(), json), emptyList())
    } catch (e: SerializationException) {
        Result(null, listOf(ValidationError("$", "JSON no válido: " + (e.message ?: "error de sintaxis").lineSequence().first())))
    } catch (e: IllegalArgumentException) {
        Result(null, listOf(ValidationError("$", "JSON no válido: " + (e.message ?: "valor inesperado").lineSequence().first())))
    }

    /** Analiza, expande componentes y valida contra la biblioteca y los modelos disponibles. */
    fun load(json: String, library: AssetLibrary, models: ModelProvider): Result {
        val parsed = parse(json)
        val p = parsed.project ?: return parsed
        return validate(p, library, models)
    }

    fun validate(p: VideoProject, library: AssetLibrary, models: ModelProvider): Result {
        val res = ProjectResolver.resolve(p, library)
        val errors = res.errors + ProjectValidator.validate(res.project) { path -> models.model(path)?.clipNames }
        return Result(p, errors)
    }
}
