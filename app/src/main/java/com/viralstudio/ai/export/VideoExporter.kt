package com.viralstudio.ai.export

import android.content.res.AssetManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGLSurface
import android.os.SystemClock
import android.view.Surface
import com.viralstudio.ai.engine.gl.RenderTarget
import com.viralstudio.ai.engine.gl.RotatedBlit
import com.viralstudio.ai.engine.scene.Scene3D
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

class ExportException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class ExportStats(
    val file: File,
    /** Dimensiones de visualización leídas del MP4 (ya aplicada la rotación). */
    val width: Int,
    val height: Int,
    val fps: Int,
    val framesRendered: Int,
    /** Muestras de video realmente presentes en el MP4 (verificado leyendo el archivo). */
    val samplesInFile: Int,
    val durationUs: Long,
    val sizeBytes: Long,
    val encoderName: String,
    /** true si se codificó en horizontal con marca de rotación de 90° (ver [EncoderChoice]). */
    val rotated: Boolean,
    val elapsedMs: Long,
    /** Desglose de tiempos (ms) para localizar el cuello de botella. */
    val timings: ExportTimings = ExportTimings(),
)

/**
 * Tiempos acumulados por fase. evalMs = CPU evaluando la escena; renderMs = CPU emitiendo
 * comandos GL (la GPU trabaja en paralelo); swapMs = eglSwapBuffers, que bloquea cuando la GPU
 * o el codificador van por detrás; drainMs = copiar la salida del codificador al MP4;
 * thermalWaitMs = pausas voluntarias por temperatura.
 */
data class ExportTimings(
    val evalMs: Long = 0,
    val renderMs: Long = 0,
    val swapMs: Long = 0,
    val drainMs: Long = 0,
    val thermalWaitMs: Long = 0,
    val maxThermalStatus: Int = 0,
) {
    fun summary(frames: Int): String {
        val f = frames.coerceAtLeast(1).toFloat()
        return "eval %.1f · GL %.1f · swap %.1f · mux %.1f ms/frame · pausa térmica %d ms".format(
            evalMs / f, (renderMs - evalMs).coerceAtLeast(0) / f, swapMs / f, drainMs / f, thermalWaitMs,
        )
    }
}

/**
 * Codificador elegido. Si el codificador del dispositivo no admite video vertical nativo
 * (algunos sólo aceptan alto ≤ 1088), se codifica en horizontal (alto × ancho) y se escribe
 * una marca de orientación de 90° en el MP4: los reproductores y TikTok lo muestran vertical.
 */
data class EncoderChoice(val info: MediaCodecInfo, val rotated: Boolean) {
    val isHardware: Boolean get() = info.isHardwareAccelerated
}

/**
 * Exporta una escena a MP4 (H.264/AVC) renderizando cada frame con OpenGL ES directamente en
 * la Surface de entrada de MediaCodec y multiplexando con MediaMuxer. El render NO es en
 * tiempo real: cada frame se dibuja tan rápido como permite la GPU y lleva su marca de
 * tiempo exacta (frame / fps), por lo que el resultado es determinista.
 */
class VideoExporter(private val assets: AssetManager) {

    fun export(
        scene: Scene3D,
        output: File,
        bitrate: Int = defaultBitrate(scene.config.width, scene.config.height),
        isCancelled: () -> Boolean = { false },
        onProgress: (framesDone: Int, total: Int) -> Unit = { _, _ -> },
    ): ExportStats = export(Scene3DSource(scene), output, bitrate, isCancelled, { 0 }, onProgress)

    /**
     * Exporta cualquier [FrameSource]. [thermalStatus] devuelve el estado térmico del sistema
     * (PowerManager.THERMAL_STATUS_*): con calor severo se pausa entre frames hasta que baja,
     * priorizando estabilidad sobre velocidad (el resultado es idéntico, sólo tarda más).
     */
    fun export(
        source: FrameSource,
        output: File,
        bitrate: Int = defaultBitrate(source.config.width, source.config.height),
        isCancelled: () -> Boolean = { false },
        thermalStatus: () -> Int = { 0 },
        onProgress: (framesDone: Int, total: Int) -> Unit = { _, _ -> },
    ): ExportStats {
        val errors = source.validate()
        if (errors.isNotEmpty()) throw ExportException("La escena no es válida: ${errors.joinToString()}")
        val cfg = source.config
        val start = SystemClock.elapsedRealtime()

        val choice = findEncoder(cfg.width, cfg.height, cfg.fps)
        val encW = if (choice.rotated) cfg.height else cfg.width
        val encH = if (choice.rotated) cfg.width else cfg.height
        val format = MediaFormat.createVideoFormat(MIME, encW, encH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        applyBestProfile(choice.info, format)

        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()

        val codec = try {
            MediaCodec.createByCodecName(choice.info.name)
        } catch (e: Exception) {
            throw ExportException("No se pudo crear el codificador ${choice.info.name}", e)
        }
        var inputSurface: Surface? = null
        var egl: EglCore? = null
        var eglSurface: EGLSurface? = null
        var renderer: FrameRenderer? = null
        var evalNs = 0L
        var renderNs = 0L; var swapNs = 0L; var drainNs = 0L; var thermalMs = 0L; var maxThermal = 0
        var target: RenderTarget? = null
        var blit: RotatedBlit? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var track = -1
        var framesRendered = 0
        val total = cfg.durationInFrames
        try {
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                // Algunos codificadores rechazan el perfil High: reintento con el perfil por defecto.
                format.removeKey(MediaFormat.KEY_PROFILE)
                format.removeKey(MediaFormat.KEY_LEVEL)
                codec.reset()
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val surface = codec.createInputSurface()
            inputSurface = surface
            codec.start()

            val core = EglCore()
            egl = core
            val es = core.createWindowSurface(surface)
            eglSurface = es
            core.makeCurrent(es)
            val sceneRenderer = source.open(assets)
            renderer = sceneRenderer
            if (choice.rotated) {
                target = RenderTarget(cfg.width, cfg.height)
                blit = RotatedBlit(assets)
            }

            val mx = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mx
            if (choice.rotated) mx.setOrientationHint(90)
            val info = MediaCodec.BufferInfo()

            fun drain(endOfStream: Boolean) {
                if (endOfStream) codec.signalEndOfInputStream()
                val deadline = SystemClock.elapsedRealtime() + if (endOfStream) 15_000 else 0
                while (true) {
                    val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
                    when {
                        index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) return
                            if (SystemClock.elapsedRealtime() > deadline) {
                                throw ExportException("El codificador no terminó a tiempo")
                            }
                        }
                        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw ExportException("El formato de salida cambió dos veces")
                            track = mx.addTrack(codec.outputFormat)
                            mx.start()
                            muxerStarted = true
                        }
                        index >= 0 -> {
                            val buf = codec.getOutputBuffer(index)
                                ?: throw ExportException("Buffer de salida nulo del codificador")
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                            if (info.size > 0) {
                                if (!muxerStarted) throw ExportException("El codificador produjo datos antes del formato")
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                mx.writeSampleData(track, buf, info)
                            }
                            codec.releaseOutputBuffer(index, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                        }
                    }
                }
            }

            for (frame in 0 until total) {
                if (isCancelled()) throw CancellationException("Exportación cancelada")
                if (frame % THERMAL_CHECK_EVERY == 0) {
                    var status = thermalStatus()
                    maxThermal = maxOf(maxThermal, status)
                    // SEVERE (3) o peor: pausas de 2 s hasta volver a MODERATE, máximo 2 min por episodio.
                    var waited = 0L
                    while (status >= THERMAL_SEVERE && waited < MAX_THERMAL_WAIT_MS) {
                        if (isCancelled()) throw CancellationException("Exportación cancelada")
                        drain(false)
                        Thread.sleep(THERMAL_PAUSE_MS)
                        waited += THERMAL_PAUSE_MS
                        status = thermalStatus()
                    }
                    thermalMs += waited
                }
                val d0 = System.nanoTime()
                drain(false)
                val r0 = System.nanoTime()
                drainNs += r0 - d0
                val rt = target
                if (rt != null) {
                    rt.bind()
                    sceneRenderer.render(frame, cfg.width, cfg.height)
                    blit!!.draw(rt, encW, encH)
                } else {
                    sceneRenderer.render(frame, cfg.width, cfg.height)
                }
                val s0 = System.nanoTime()
                renderNs += s0 - r0
                core.setPresentationTime(es, cfg.presentationTimeUs(frame) * 1000L)
                if (!core.swapBuffers(es)) throw ExportException("eglSwapBuffers falló en el frame $frame")
                swapNs += System.nanoTime() - s0
                framesRendered++
                onProgress(framesRendered, total)
            }
            val d0 = System.nanoTime()
            drain(true)
            drainNs += System.nanoTime() - d0
            evalNs = sceneRenderer.evalNanos
        } catch (e: CancellationException) {
            output.delete()
            throw e
        } catch (e: ExportException) {
            output.delete()
            throw e
        } catch (e: Exception) {
            output.delete()
            throw ExportException("Error durante la exportación: ${e.message}", e)
        } finally {
            runCatching { blit?.release() }
            runCatching { target?.release() }
            runCatching { renderer?.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { eglSurface?.let { egl?.releaseSurface(it) } }
            runCatching { egl?.release() }
            runCatching { inputSurface?.release() }
        }

        val v = verify(output)
        if (v.samples == 0) {
            output.delete()
            throw ExportException("El archivo MP4 resultante no contiene frames de video")
        }
        return ExportStats(
            file = output,
            width = v.displayWidth,
            height = v.displayHeight,
            fps = cfg.fps,
            framesRendered = framesRendered,
            samplesInFile = v.samples,
            durationUs = v.durationUs,
            sizeBytes = output.length(),
            encoderName = choice.info.name,
            rotated = choice.rotated,
            elapsedMs = SystemClock.elapsedRealtime() - start,
            timings = ExportTimings(evalNs / 1_000_000, renderNs / 1_000_000, swapNs / 1_000_000, drainNs / 1_000_000, thermalMs, maxThermal),
        )
    }

    private data class Verification(val samples: Int, val durationUs: Long, val displayWidth: Int, val displayHeight: Int)

    /** Relee el MP4 con MediaExtractor: cuenta las muestras reales y lee tamaño, rotación y duración. */
    private fun verify(file: File): Verification {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") != true) continue
                val duration = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
                val w = f.getInteger(MediaFormat.KEY_WIDTH)
                val h = f.getInteger(MediaFormat.KEY_HEIGHT)
                val rot = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
                ex.selectTrack(i)
                var count = 0
                while (ex.sampleTime >= 0) {
                    count++
                    if (!ex.advance()) break
                }
                val swap = rot == 90 || rot == 270
                return Verification(count, duration, if (swap) h else w, if (swap) w else h)
            }
            return Verification(0, 0L, 0, 0)
        } finally {
            ex.release()
        }
    }

    companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val THERMAL_CHECK_EVERY = 15
        private const val THERMAL_SEVERE = 3 // PowerManager.THERMAL_STATUS_SEVERE
        private const val THERMAL_PAUSE_MS = 2_000L
        private const val MAX_THERMAL_WAIT_MS = 120_000L

        /** ~0.2 bits por píxel a 30 FPS: 1080×1920 ⇒ ≈ 12 Mbps (recomendado para subir a TikTok). */
        fun defaultBitrate(width: Int, height: Int): Int = (width * height * 30 * 0.2).toInt().coerceIn(2_000_000, 20_000_000)

        private fun supports(info: MediaCodecInfo, w: Int, h: Int, fps: Int): Boolean {
            val caps = info.getCapabilitiesForType(MIME)
            val vc = caps.videoCapabilities ?: return false
            return caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                vc.isSizeSupported(w, h) &&
                runCatching { vc.areSizeAndRateSupported(w, h, fps.toDouble()) }.getOrDefault(true)
        }

        /**
         * Busca un codificador AVC para [width]×[height]. Orden de preferencia: hardware
         * vertical, software vertical, hardware horizontal + rotación, software horizontal + rotación.
         */
        fun findEncoder(width: Int, height: Int, fps: Int): EncoderChoice {
            val candidates = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME, ignoreCase = true) } }
            if (candidates.isEmpty()) throw ExportException("Este dispositivo no tiene codificador H.264")
            val native = candidates.filter { supports(it, width, height, fps) }
            if (native.isNotEmpty()) return EncoderChoice(native.firstOrNull { it.isHardwareAccelerated } ?: native.first(), false)
            val rotated = candidates.filter { supports(it, height, width, fps) }
            if (rotated.isNotEmpty()) return EncoderChoice(rotated.firstOrNull { it.isHardwareAccelerated } ?: rotated.first(), true)
            val desc = candidates.joinToString { c ->
                val vc = c.getCapabilitiesForType(MIME).videoCapabilities
                "${c.name} (anchos ${vc?.supportedWidths}, altos ${vc?.supportedHeights})"
            }
            throw ExportException("Ningún codificador H.264 admite ${width}x$height a $fps FPS. Disponibles: $desc")
        }

        private fun applyBestProfile(info: MediaCodecInfo, format: MediaFormat) {
            val levels = info.getCapabilitiesForType(MIME).profileLevels
            val high = levels.filter { it.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh }
            if (high.isNotEmpty()) {
                format.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                format.setInteger(MediaFormat.KEY_LEVEL, high.maxOf { it.level }.coerceAtMost(MediaCodecInfo.CodecProfileLevel.AVCLevel42))
            }
        }
    }
}
