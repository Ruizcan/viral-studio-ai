package com.viralstudio.ai.export

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.viralstudio.ai.engine.project.MotionQc
import com.viralstudio.ai.engine.project.PixelQc
import com.viralstudio.ai.engine.project.ProjectEvaluator
import java.io.File

/**
 * QC del video YA EXPORTADO: decodifica fotogramas reales del MP4 (cada 0,5 s) y mide los
 * cambios de imagen; si el video viene de un proyecto, añade el análisis del movimiento
 * (cámara / objetos / eventos) hecho con el evaluador. Devuelve líneas para el diagnóstico.
 */
object VideoQc {
    fun analyze(mp4: File, evaluator: ProjectEvaluator?, step: Float = 0.5f): List<String> {
        val out = ArrayList<String>()
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(mp4.absolutePath)
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return listOf("QC de fotogramas: no se pudo leer la duración")
            val frames = ArrayList<PixelQc.Frame>()
            var t = 0f
            while (t * 1000 < durMs - 50) {
                val bmp = r.getScaledFrameAtTime((t * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST, PixelQc.W, PixelQc.H)
                if (bmp != null) {
                    val b = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
                    val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
                    frames += PixelQc.Frame(t, PixelQc.luma(px, b.width, b.height))
                    if (b !== bmp) b.recycle(); bmp.recycle()
                }
                t += step
            }
            val cuts = evaluator?.let { ev -> (1 until ev.project.scenes.size).map { ev.timeline.sceneStartFrame(it) / ev.timeline.fps.toFloat() } }.orEmpty()
            val px = PixelQc.analyze(frames, cuts)
            out += "QC de fotogramas reales (${frames.size} decodificados del MP4): ${px.summary()}"
        } catch (e: Exception) {
            out += "QC de fotogramas: falló la decodificación (${e.message})"
        } finally {
            runCatching { r.release() }
        }
        evaluator?.let { ev ->
            val subjects = ev.project.meta["sujetos"]?.split(',')?.mapIndexedNotNull { i, s -> s.takeIf { it.isNotBlank() }?.let { i to it } }?.toMap().orEmpty()
            val tracked = ev.project.meta["entidades"]?.split(',')?.filter { it.isNotBlank() }?.toSet()
            val m = runCatching { MotionQc.analyze(ev, 0.25f, tracked, subjects) }.getOrNull()
            if (m != null) {
                out += "QC de movimiento: ${m.summary()}"
                m.issues.take(8).forEach { out += "  · %.1f s · %s".format(it.t, it.detail) }
            }
        }
        return out
    }
}
