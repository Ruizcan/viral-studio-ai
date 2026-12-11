package com.viralstudio.ai.export

import android.content.res.AssetManager
import com.viralstudio.ai.core.timeline.VideoConfig
import com.viralstudio.ai.engine.gl.SceneRenderer
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.scene.Scene3D
import com.viralstudio.ai.render.ProjectAssets
import com.viralstudio.ai.render.ProjectRenderer

/** Dibuja frames en el framebuffer enlazado. Vive en el hilo del contexto EGL. */
interface FrameRenderer {
    fun render(frame: Int, width: Int, height: Int)
    /** Tiempo de CPU acumulado evaluando la escena (para separar CPU / GPU / codificador). */
    val evalNanos: Long get() = 0L
    fun release()
}

/** Algo que se puede exportar a video: una escena v1 (Skill) o un proyecto JSON v2. */
interface FrameSource {
    val config: VideoConfig
    val label: String
    fun validate(): List<String> = emptyList()
    /** Crea los recursos de GPU. Llamar con el contexto EGL actual. */
    fun open(assets: AssetManager): FrameRenderer

    /**
     * Si [previous] puede seguir usándose con esta fuente (p. ej. se editó un texto del mismo
     * proyecto), lo adapta y lo devuelve: la vista previa conserva mallas y texturas horneadas.
     */
    fun reuse(previous: FrameRenderer): FrameRenderer? = null
}

/** Escena de la fase 1 (Skills): mismo renderer y resultado que antes. */
class Scene3DSource(val scene: Scene3D, override val label: String = "escena") : FrameSource {
    override val config: VideoConfig get() = scene.config
    override fun validate(): List<String> = scene.validate()
    override fun open(assets: AssetManager): FrameRenderer {
        val r = SceneRenderer(assets)
        r.setScene(scene)
        return object : FrameRenderer {
            override fun render(frame: Int, width: Int, height: Int) { r.render(frame, width, height) }
            override fun release() = r.release()
        }
    }
}

/**
 * Proyecto JSON v2. Al abrirse precarga (sube a GPU) los recursos de un frame central de cada
 * escena, de modo que el cambio de escena no provoca esperas durante la exportación.
 */
class ProjectSource(
    val evaluator: ProjectEvaluator,
    private val projectAssets: ProjectAssets,
    override val label: String = evaluator.project.id,
) : FrameSource {
    override val config: VideoConfig get() = evaluator.timeline.config

    override fun open(assets: AssetManager): FrameRenderer =
        ProjectFrameRenderer(ProjectRenderer(projectAssets, evaluator.quality), evaluator).also { it.preload() }

    override fun reuse(previous: FrameRenderer): FrameRenderer? {
        val p = previous as? ProjectFrameRenderer ?: return null
        if (p.renderer.quality != evaluator.quality) return null
        p.evaluator = evaluator
        return p
    }
}

class ProjectFrameRenderer(val renderer: ProjectRenderer, var evaluator: ProjectEvaluator) : FrameRenderer {
    private var eval = 0L
    override val evalNanos: Long get() = eval

    /** Sube a GPU los recursos de un frame central de cada escena. */
    fun preload() {
        val tl = evaluator.timeline
        val total = tl.durationInFrames
        for (i in evaluator.project.scenes.indices) {
            val start = tl.sceneStartFrame(i)
            val mid = (start + (evaluator.project.scenes[i].durationSeconds * tl.stretch * tl.config.fps / 2).toInt())
                .coerceIn(0, total - 1)
            renderer.prepare(evaluator.evaluate(mid))
        }
    }

    override fun render(frame: Int, width: Int, height: Int) {
        val t0 = System.nanoTime()
        val fs = evaluator.evaluate(frame.coerceIn(0, evaluator.timeline.durationInFrames - 1))
        eval += System.nanoTime() - t0
        renderer.render(fs, width, height)
    }

    override fun release() = renderer.release()
}
