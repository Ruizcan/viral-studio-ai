package com.viralstudio.ai.engine.project

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Expande componentes (locales y de la biblioteca) en árboles de nodos concretos.
 * Sustitución de parámetros: un valor "$param" se reemplaza por el valor del parámetro
 * (conservando su tipo); "$param" dentro de un texto más largo se reemplaza como texto.
 */
object ProjectResolver {
    private const val MAX_DEPTH = 8

    class Result(val project: VideoProject, val errors: List<ValidationError>)

    fun resolve(project: VideoProject, library: AssetLibrary): Result {
        val errors = ArrayList<ValidationError>()
        val scenes = project.scenes.mapIndexed { si, s ->
            s.copy(nodes = s.nodes.mapIndexed { ni, n -> expand(n, project, library, "scenes[$si].nodes[$ni]", 0, errors) })
        }
        return Result(project.copy(scenes = scenes), errors)
    }

    private fun expand(node: NodeSpec, project: VideoProject, library: AssetLibrary, path: String, depth: Int, errors: MutableList<ValidationError>): NodeSpec {
        val kids = node.children.mapIndexed { i, c -> expand(c, project, library, "$path.children[$i]", depth, errors) }
        val compName = node.component ?: return node.copy(children = kids)
        if (depth >= MAX_DEPTH) {
            errors += ValidationError("$path.component", "Componentes anidados demasiado profundos (¿referencia circular en '$compName'?)")
            return node.copy(component = null, children = kids)
        }
        val template = project.components[compName] ?: library.item(compName)?.asComponent()
        if (template == null) {
            errors += ValidationError("$path.component", "Componente desconocido '$compName' (ni en 'components' ni en la biblioteca)")
            return node.copy(component = null, children = kids)
        }
        val unknown = node.params.keys - template.params.keys
        if (unknown.isNotEmpty()) errors += ValidationError("$path.params", "Parámetros no declarados en '$compName': ${unknown.joinToString()}")
        val values = template.params + node.params
        val nodes = template.nodes.mapIndexedNotNull { i, raw ->
            val substituted = substitute(raw, values)
            try {
                ProjectJson.decodeFromJsonElement(NodeSpec.serializer(), substituted)
            } catch (e: Exception) {
                errors += ValidationError("$path(component $compName).nodes[$i]", "Nodo de componente inválido: ${e.message?.lineSequence()?.firstOrNull()}")
                null
            }
        }.mapIndexed { i, n -> expand(n, project, library, "$path(component $compName).nodes[$i]", depth + 1, errors) }
        return node.copy(component = null, params = emptyMap(), children = nodes + kids)
    }

    fun substitute(e: JsonElement, values: Map<String, JsonElement>): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { substitute(it.value, values) })
        is JsonArray -> JsonArray(e.map { substitute(it, values) })
        is JsonPrimitive -> {
            val s = if (e.isString) e.content else null
            when {
                s == null -> e
                s.startsWith("$") && values.containsKey(s.substring(1)) -> values.getValue(s.substring(1))
                s.contains("$") -> {
                    var out: String = s
                    for ((k, v) in values) {
                        val text = (v as? JsonPrimitive)?.contentOrNull ?: v.toString()
                        out = out.replace("$$k", text)
                    }
                    JsonPrimitive(out)
                }
                else -> e
            }
        }
    }
}
