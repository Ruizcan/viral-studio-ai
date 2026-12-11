package com.viralstudio.ai.engine.compose

import com.viralstudio.ai.engine.project.AssetLibrary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reconoce, lee y compila composiciones declarativas importadas (sin Android). */
object CompositionLoader {
    val json = Json { ignoreUnknownKeys = false; explicitNulls = false; isLenient = false }

    /** Una composición tiene frases y planos; un proyecto v2, escenas. */
    fun isComposition(text: String): Boolean = runCatching {
        val o: JsonObject = Json.parseToJsonElement(text).jsonObject
        "lines" in o && "shots" in o && "scenes" !in o
    }.getOrDefault(false)

    sealed interface Result {
        data class Ok(val composition: Composition, val compiled: CompiledComposition) : Result
        data class Failed(val errors: List<String>) : Result
    }

    fun load(text: String, library: AssetLibrary): Result {
        val c = try {
            json.decodeFromString(Composition.serializer(), text)
        } catch (e: Exception) {
            return Result.Failed(listOf("JSON de composición no válido: ${e.message?.lineSequence()?.firstOrNull() ?: e.javaClass.simpleName}"))
        }
        return try {
            Result.Ok(c, CompositionCompiler.compile(c, library))
        } catch (e: CompositionException) {
            Result.Failed(e.errors)
        }
    }
}
