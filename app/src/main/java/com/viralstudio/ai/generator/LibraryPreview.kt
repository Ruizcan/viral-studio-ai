package com.viralstudio.ai.generator

import com.viralstudio.ai.engine.project.CameraKey
import com.viralstudio.ai.engine.project.CameraSpec
import com.viralstudio.ai.engine.project.EnvironmentSpec
import com.viralstudio.ai.engine.project.GroundSpec
import com.viralstudio.ai.engine.project.LibraryItem
import com.viralstudio.ai.engine.project.LightSpec
import com.viralstudio.ai.engine.project.ModelSpec
import com.viralstudio.ai.engine.project.NodeSpec
import com.viralstudio.ai.engine.project.SceneSpec
import com.viralstudio.ai.engine.project.TextSpec
import com.viralstudio.ai.engine.project.VideoProject

/** Proyectos de una escena para previsualizar un asset (biblioteca o modelo importado). */
object LibraryPreview {
    private val lights = listOf(
        LightSpec("directional", "#fff4e6", 2.4f, listOf(-0.5f, -0.7f, -0.5f), castShadow = true),
        LightSpec("hemisphere", skyColor = "#a9b8d8", groundColor = "#20202a", intensity = 0.7f),
    )

    private fun scene(node: NodeSpec, distance: Float, height: Float, label: String) = SceneSpec(
        id = "vista", durationSeconds = 8f,
        environment = EnvironmentSpec(type = "studio"),
        camera = CameraSpec(fov = 38f, keyframes = listOf(
            CameraKey(0f, listOf(-distance * 0.6f, height + distance * 0.3f, distance * 0.8f), listOf(0f, height, 0f), easing = "inOutSine"),
            CameraKey(8f, listOf(distance * 0.6f, height + distance * 0.2f, distance * 0.8f), listOf(0f, height, 0f)),
        )),
        lights = lights,
        nodes = listOf(node),
        texts = listOf(TextSpec(label, style = "label", y = 0.92f, enter = "none", exit = "none")),
    )

    fun item(item: LibraryItem): VideoProject = VideoProject(
        id = "vista-" + item.id.replace('.', '-'), title = item.name, quality = "bajo",
        scenes = listOf(scene(NodeSpec(id = "x", component = item.id), item.previewDistance, item.previewHeight, item.id)),
    )

    /** Modelo glTF importado ("user:archivo.glb"); [radius] y [clip] se obtienen al cargarlo. */
    fun model(path: String, radius: Float, clip: String?): VideoProject {
        val r = radius.coerceIn(0.05f, 1000f)
        val s = 1f / r // normaliza el tamaño a ~1 unidad de radio
        val node = NodeSpec(id = "x", scale = listOf(s, s, s), model = ModelSpec(asset = path, clip = clip))
        return VideoProject(
            id = "vista-modelo", title = path.removePrefix("user:"), quality = "bajo",
            scenes = listOf(scene(node, 3.2f, 0f, path.removePrefix("user:")).copy(
                environment = EnvironmentSpec(type = "studio", ground = GroundSpec(color = "#2a2c33", y = -1f)),
            )),
        )
    }
}
