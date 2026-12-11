package com.viralstudio.ai.preview

import android.content.Context
import android.content.res.AssetManager
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.opengl.GLES30
import com.viralstudio.ai.export.FrameRenderer
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.export.Scene3DSource
import com.viralstudio.ai.engine.scene.Scene3D
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Renderer de la vista previa. Usa EXACTAMENTE el mismo [FrameRenderer] que el exportador,
 * por lo que lo que se ve es lo que se exporta (a menor resolución para ir fluido).
 */
class PreviewRenderer(
    private val assets: AssetManager,
    private val onFrame: (Int) -> Unit,
    private val onError: (String) -> Unit,
) : GLSurfaceView.Renderer {

    /**
     * Reloj de audio (ms) de la narración cuando suena; null = usar el reloj de pared. Con él la
     * imagen sigue a la voz aunque el teléfono no llegue a 30 fps: se saltan fotogramas, no se
     * desincroniza.
     */
    @Volatile var audioClock: (() -> Long?)? = null
    /** Se llama (en el hilo GL) cuando la reproducción vuelve al principio. */
    @Volatile var onLoop: (() -> Unit)? = null
    /** Fotogramas dibujados por segundo REALES de la vista previa (medidos cada ~1 s). */
    @Volatile var measuredFps: Float = 0f
        private set
    /** Tiempo medio de GPU+CPU por fotograma de la vista previa (ms). */
    @Volatile var frameMs: Float = 0f
        private set
    private var fpsWindowStart = 0L
    private var fpsFrames = 0
    private var fpsWorkNs = 0L

    @Volatile private var pendingSource: FrameSource? = null
    @Volatile private var activeSource: FrameSource? = null
    @Volatile var playing: Boolean = true
        private set
    @Volatile private var seekFrame: Int = 0

    private var renderer: FrameRenderer? = null
    private var width = 1
    private var height = 1
    private var playStartMs = 0L
    private var playStartFrame = 0
    private var currentFrame = 0
    private var failed = false

    fun setScene(scene: Scene3D) = setSource(Scene3DSource(scene))

    /** Cambia lo que se muestra (escena v1 o proyecto v2). Se aplica en el hilo GL. */
    fun setSource(source: FrameSource) {
        pendingSource = source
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
        // Contexto nuevo (p. ej. tras volver de segundo plano): los recursos anteriores ya no
        // existen; se recrean al aplicar de nuevo la fuente activa.
        renderer = null
        failed = false
        activeSource?.let { if (pendingSource == null) pendingSource = it }
        playStartMs = SystemClock.elapsedRealtime()
        playStartFrame = currentFrame
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
    }

    override fun onDrawFrame(gl: GL10?) {
        pendingSource?.let { s ->
            pendingSource = null
            try {
                val errors = s.validate()
                require(errors.isEmpty()) { errors.joinToString() }
                val old = renderer
                val reused = old?.let { s.reuse(it) }
                if (reused == null) {
                    runCatching { old?.release() }
                    renderer = null
                    renderer = s.open(assets)
                } else {
                    renderer = reused
                }
                activeSource = s
                failed = false
            } catch (e: Exception) {
                failed = true
                onError("No se pudo preparar la vista previa: ${e.message}")
                return
            }
        }
        val r = renderer ?: return
        val source = activeSource ?: return
        if (failed) return
        val cfg = source.config
        val total = cfg.durationInFrames
        val frame = if (playing) {
            val now = SystemClock.elapsedRealtime()
            val ac = audioClock?.invoke()
            if (ac != null) {
                // Mientras suena la voz manda su reloj; el de pared continúa desde aquí si acaba.
                val f = (ac * cfg.fps / 1000L).toInt().coerceIn(0, total - 1)
                playStartFrame = f; playStartMs = now
                f
            } else {
                val elapsed = now - playStartMs
                ((playStartFrame + elapsed * cfg.fps / 1000L) % total).toInt()
            }
        } else {
            seekFrame.coerceIn(0, total - 1)
        }
        if (playing && frame + 2 < currentFrame) onLoop?.invoke()
        currentFrame = frame
        try {
            val w0 = System.nanoTime()
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            r.render(frame, width, height)
            fpsWorkNs += System.nanoTime() - w0
            fpsFrames++
            val now = SystemClock.elapsedRealtime()
            if (fpsWindowStart == 0L) fpsWindowStart = now
            if (now - fpsWindowStart >= 1000L) {
                measuredFps = fpsFrames * 1000f / (now - fpsWindowStart)
                frameMs = fpsWorkNs / 1e6f / fpsFrames.coerceAtLeast(1)
                fpsFrames = 0; fpsWorkNs = 0L; fpsWindowStart = now
            }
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
