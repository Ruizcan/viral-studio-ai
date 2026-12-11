package com.viralstudio.ai.engine.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Biblioteca de assets 3D extensible: cada categoría es un JSON en assets/library/ con
 * componentes (árboles de nodos procedurales) o modelos GLB. Añadir un asset = añadir datos.
 */
@Serializable
data class LibraryCategory(
    val category: String,
    val label: String,
    val items: List<LibraryItem>,
)

@Serializable
data class LibraryItem(
    /** "categoria.nombre" */
    val id: String,
    val name: String,
    val description: String = "",
    /** Licencia: los assets incluidos son originales y procedurales. */
    val license: String = "Original del proyecto (procedural)",
    val tags: List<String> = emptyList(),
    val params: Map<String, JsonElement> = emptyMap(),
    val nodes: List<JsonElement>,
    /** Clips disponibles (modelos animados). */
    val clips: List<String> = emptyList(),
    /** Encuadre sugerido para la vista previa: distancia de cámara y altura del centro. */
    val previewDistance: Float = 4f,
    val previewHeight: Float = 0f,
) {
    fun asComponent() = ComponentSpec(description, params, nodes)
}

class AssetLibrary(val categories: List<LibraryCategory>) {
    private val byId: Map<String, LibraryItem> = categories.flatMap { it.items }.associateBy { it.id }

    fun item(id: String): LibraryItem? = byId[id]
    val items: Collection<LibraryItem> get() = byId.values
    val size: Int get() = byId.size

    companion object {
        /** Orden y nombres de las categorías pedidas. */
        val CATEGORY_ORDER = listOf(
            "anatomia", "histologia", "instrumental", "esqueletos", "planetas", "espacio", "animales",
            "personajes", "frutas", "objetos", "tecnologia", "naturaleza",
        )

        val EMPTY = AssetLibrary(emptyList())

        /** [files]: nombre de archivo → contenido JSON. */
        fun parse(files: Map<String, String>): AssetLibrary {
            val cats = files.entries.sortedBy { (name, _) ->
                CATEGORY_ORDER.indexOf(name.substringAfterLast('/').removeSuffix(".json")).let { if (it < 0) 99 else it }
            }.map { (name, text) ->
                try {
                    ProjectJson.decodeFromString(LibraryCategory.serializer(), text)
                } catch (e: Exception) {
                    throw IllegalArgumentException("Biblioteca '$name' inválida: ${e.message}", e)
                }
            }
            val dup = cats.flatMap { it.items }.groupBy { it.id }.filter { it.value.size > 1 }.keys
            require(dup.isEmpty()) { "Ids de biblioteca duplicados: $dup" }
            return AssetLibrary(cats)
        }

        /** Ruta interna del GLB de un modelo de biblioteca ("library:persona"). */
        fun modelPath(asset: String): String? =
            if (asset.startsWith("library:")) "library/models/${asset.removePrefix("library:")}.glb" else null
    }
}
