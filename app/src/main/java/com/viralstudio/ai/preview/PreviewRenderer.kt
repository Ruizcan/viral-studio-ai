package com.viralstudio.ai.preview

import android.content.Context
import android.content.res.AssetManager
import android.opengl.GLSurfaceView
import android.os.SystemClock
import com.viralstudio.ai.engine.gl.SceneRenderer
import com.viralstudio.ai.engine.scene.Scene3D
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Renderer de la vista previa. Usa EXACTAMENTE el mismo [SceneRenderer] que el exportador,
 * por lo que lo que se ve es lo que se exporta (a menor resolución para ir fluido).
 */
class PreviewRenderer(
    private val assets: AssetManager,
    private val onFrame: (Int) -> Unit,
    private val onError: (String) -> Unit,
) : GLSurfaceView.Renderer {

    @Volatile private var pendingScene: Scene3D? = null
    @Volatile private var activeScene: Scene3D? = null
    @Volatile var playing: Boolean = true
        private set
    @Volatile private var seekFrame: Int = 0

    private var renderer: SceneRenderer? = null
    private var width = 1
    private var height = 1
    private var playStartMs = 0L
    private var playStartFrame = 0
    private var currentFrame = 0
    private var failed = false

    fun setScene(scene: Scene3D) {
        pendingScene = scene
    }

    fun play() {
        if (!playing) {
            playStartFrame = currentFrame
            playStartMs = SystemClock.elapsedRealtime()
            playing = true
        }
    }

    fun pause() {
        seekFrame = currentFrame
        playing = false
    }

    fun seek(frame: Int) {
        seekFrame = frame
        currentFrame = frame
        playStartFrame = frame
        playStartMs = SystemClock.elapsedRealtime()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Contexto nuevo (p. ej. tras volver de segundo plano): recrear recursos de GPU.
        renderer = try {
            SceneRenderer(assets)
        } catch (e: Exception) {
            failed = true
            onError("No se pudo inicializar OpenGL ES 3: ${e.message}")
            null
        }
        activeScene?.let { if (pendingScene == null) pendingScene = it }
        playStartMs = SystemClock.elapsedRealtime()
        playStartFrame = currentFrame
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
    }

    override fun onDrawFrame(gl: GL10?) {
        val r = renderer ?: return
        if (failed) return
        pendingScene?.let { s ->
            pendingScene = null
            try {
                r.setScene(s)
                activeScene = s
            } catch (e: Exception) {
                onError("Escena inválida: ${e.message}")
                return
            }
        }
        val scene = activeScene ?: return
        val total = scene.config.durationInFrames
        val frame = if (playing) {
            val elapsed = SystemClock.elapsedRealtime() - playStartMs
            ((playStartFrame + elapsed * scene.config.fps / 1000L) % total).toInt()
        } else {
            seekFrame.coerceIn(0, total - 1)
        }
        currentFrame = frame
        try {
            r.render(frame, width, height)
        } catch (e: Exception) {
            failed = true
            onError("Error de render: ${e.message}")
            return
        }
        onFrame(frame)
    }
}

class PreviewSurfaceView(context: Context, val previewRenderer: PreviewRenderer) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        // Media resolución (540×960): suficiente para encuadrar y fluida en gama media.
        holder.setFixedSize(PREVIEW_WIDTH, PREVIEW_HEIGHT)
        setRenderer(previewRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    companion object {
        const val PREVIEW_WIDTH = 540
        const val PREVIEW_HEIGHT = 960
    }
}
