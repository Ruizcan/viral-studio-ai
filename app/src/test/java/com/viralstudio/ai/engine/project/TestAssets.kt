package com.viralstudio.ai.engine.project

import com.viralstudio.ai.engine.gltf.GltfModel
import java.io.File

/** Acceso a los assets reales de la app desde las pruebas JVM (sin Android). */
object TestAssets {
    val root: File = listOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }

    val library: AssetLibrary by lazy {
        AssetLibrary.parse(File(root, "library").listFiles { f -> f.extension == "json" }!!.associate { it.name to it.readText() })
    }

    private val cache = HashMap<String, GltfModel?>()

    val models = ModelProvider { path ->
        synchronized(cache) {
            cache.getOrPut(path) {
                val f = File(root, path)
                if (f.isFile) GltfModel.parse(f.readBytes()) else null
            }
        }
    }

    fun projectFiles(): List<File> = File(root, "projects").listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }

    fun project(name: String): VideoProject = ProjectJson.decodeFromString(VideoProject.serializer(), File(root, "projects/$name.json").readText())
}
