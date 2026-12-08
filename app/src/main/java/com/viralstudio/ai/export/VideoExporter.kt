package com.viralstudio.ai.export

import android.content.res.AssetManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import com.viralstudio.ai.engine.gl.SceneRenderer
import com.viralstudio.ai.engine.scene.Scene3D
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

class ExportException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class ExportStats(
    val file: File,
    val width: Int,
    val height: Int,
    val fps: Int,
    val framesRendered: Int,
    /** Muestras de video realmente presentes en el MP4 (verificado leyendo el archivo). */
    val samplesInFile: Int,
    val durationUs: Long,
    val sizeBytes: Long,
    val encoderName: String,
    val elapsedMs: Long,
)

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
    ): ExportStats {
        val errors = scene.validate()
        if (errors.isNotEmpty()) throw ExportException("La escena no es válida: ${errors.joinToString()}")
        val cfg = scene.config
        val start = SystemClock.elapsedRealtime()

        val format = MediaFormat.createVideoFormat(MIME, cfg.width, cfg.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codecInfo = findEncoder(cfg.width, cfg.height, cfg.fps)
        applyBestProfile(codecInfo, format)

        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()

        val codec = try {
            MediaCodec.createByCodecName(codecInfo.name)
        } catch (e: Exception) {
            throw ExportException("No se pudo crear el codificador ${codecInfo.name}", e)
        }
        var egl: EglCore? = null
        var eglSurface: android.opengl.EGLSurface? = null
        var renderer: SceneRenderer? = null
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
            val inputSurface = codec.createInputSurface()
            codec.start()

            egl = EglCore()
            eglSurface = egl.createWindowSurface(inputSurface)
            egl.makeCurrent(eglSurface)
            renderer = SceneRenderer(assets)
            renderer.setScene(scene)

            val mx = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mx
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
                drain(false)
                renderer.render(frame, cfg.width, cfg.height)
                egl.setPresentationTime(eglSurface, cfg.presentationTimeUs(frame) * 1000L)
                if (!egl.swapBuffers(eglSurface)) throw ExportException("eglSwapBuffers falló en el frame $frame")
                framesRendered++
                onProgress(framesRendered, total)
            }
            drain(true)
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
            runCatching { renderer?.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { eglSurface?.let { egl?.releaseSurface(it) } }
            runCatching { egl?.release() }
        }

        val (samples, durationUs) = verify(output)
        if (samples == 0) throw ExportException("El archivo MP4 resultante no contiene frames de video")
        return ExportStats(
            file = output,
            width = cfg.width,
            height = cfg.height,
            fps = cfg.fps,
            framesRendered = framesRendered,
            samplesInFile = samples,
            durationUs = durationUs,
            sizeBytes = output.length(),
            encoderName = codecInfo.name,
            elapsedMs = SystemClock.elapsedRealtime() - start,
        )
    }

    /** Relee el MP4 con MediaExtractor y cuenta las muestras de video reales. */
    private fun verify(file: File): Pair<Int, Long> {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            var trackIndex = -1
            var duration = 0L
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    trackIndex = i
                    if (f.containsKey(MediaFormat.KEY_DURATION)) duration = f.getLong(MediaFormat.KEY_DURATION)
                }
            }
            if (trackIndex < 0) return 0 to 0L
            ex.selectTrack(trackIndex)
            var count = 0
            while (ex.sampleTime >= 0) {
                count++
                if (!ex.advance()) break
            }
            return count to duration
        } finally {
            ex.release()
        }
    }

    companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC

        /** ~0.2 bits por píxel a 30 FPS: 1080×1920 ⇒ ≈ 12 Mbps (recomendado para subir a TikTok). */
        fun defaultBitrate(width: Int, height: Int): Int = (width * height * 30 * 0.2).toInt().coerceIn(2_000_000, 20_000_000)

        /** Busca un codificador AVC por hardware (o software) que admita el tamaño y FPS pedidos. */
        fun findEncoder(width: Int, height: Int, fps: Int): MediaCodecInfo {
            val candidates = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME, ignoreCase = true) } }
            if (candidates.isEmpty()) throw ExportException("Este dispositivo no tiene codificador H.264")
            val ok = candidates.filter {
                val caps = it.getCapabilitiesForType(MIME)
                val vc = caps.videoCapabilities ?: return@filter false
                caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                    vc.isSizeSupported(width, height) &&
                    runCatching { vc.areSizeAndRateSupported(width, height, fps.toDouble()) }.getOrDefault(true)
            }
            if (ok.isEmpty()) {
                val desc = candidates.joinToString { c ->
                    val vc = c.getCapabilitiesForType(MIME).videoCapabilities
                    "${c.name} (anchos ${vc?.supportedWidths}, altos ${vc?.supportedHeights})"
                }
                throw ExportException("Ningún codificador H.264 admite ${width}x$height a $fps FPS. Disponibles: $desc")
            }
            // Preferir aceleración por hardware.
            return ok.firstOrNull { it.isHardwareAccelerated } ?: ok.first()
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
