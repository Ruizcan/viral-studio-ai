package com.viralstudio.ai.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.viralstudio.ai.audio.Pcm
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Resultado de añadir la pista de audio, leído del archivo final. */
data class AudioCheck(val audioSeconds: Float, val videoSeconds: Float, val sampleRate: Int)

/**
 * Codifica la mezcla en AAC-LC (MediaCodec) y la multiplexa con el video ya exportado en un
 * MP4 nuevo, intercalando muestras por marca de tiempo. Luego relee el archivo para comprobar
 * que contiene video y audio de la duración esperada.
 */
object AudioMux {
    private const val AAC = MediaFormat.MIMETYPE_AUDIO_AAC

    private class Sample(val data: ByteArray, val timeUs: Long, val flags: Int)

    private fun encodeAac(pcm: Pcm, bitrate: Int = 128_000): Pair<MediaFormat, List<Sample>> {
        val fmt = MediaFormat.createAudioFormat(AAC, pcm.rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(AAC)
        val out = ArrayList<Sample>()
        var outFormat: MediaFormat? = null
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val bytes = Pcm.toPcm16(pcm.data)
            var pos = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        buf.clear()
                        val n = minOf(buf.remaining(), bytes.size - pos) and 1.inv()
                        val tUs = (pos / 2).toLong() * 1_000_000L / pcm.rate
                        if (n <= 0) {
                            codec.queueInputBuffer(ii, 0, 0, tUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                        } else {
                            buf.put(bytes, pos, n); pos += n
                            codec.queueInputBuffer(ii, 0, n, tUs, 0)
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outFormat = codec.outputFormat
                    oi >= 0 -> {
                        val buf = codec.getOutputBuffer(oi)!!
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val b = ByteArray(info.size); buf.position(info.offset); buf.get(b)
                            out += Sample(b, info.presentationTimeUs, info.flags)
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }; codec.release()
        }
        return (outFormat ?: throw ExportException("El codificador AAC no informó su formato")) to out
    }

    /** Crea [output] con el video de [video] y el audio [pcm]. */
    fun mux(video: File, pcm: Pcm, output: File): AudioCheck {
        val (afmt, samples) = encodeAac(pcm)
        if (samples.isEmpty()) throw ExportException("El codificador AAC no produjo audio")
        val ex = MediaExtractor()
        ex.setDataSource(video.absolutePath)
        var vTrack = -1
        for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) { vTrack = i; break }
        if (vTrack < 0) { ex.release(); throw ExportException("El video exportado no tiene pista de video") }
        ex.selectTrack(vTrack)
        val vfmt = ex.getTrackFormat(vTrack)
        val rotation = runCatching {
            MediaMetadataRetriever().use { it.setDataSource(video.absolutePath); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0 }
        }.getOrDefault(0)
        output.delete()
        val mx = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            if (rotation != 0) mx.setOrientationHint(rotation)
            val vt = mx.addTrack(vfmt)
            val at = mx.addTrack(afmt)
            mx.start()
            val buf = ByteBuffer.allocateDirect(maxOf(1 shl 20, if (vfmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) vfmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0)).order(ByteOrder.nativeOrder())
            val info = MediaCodec.BufferInfo()
            var ai = 0
            while (true) {
                buf.clear()
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val t = ex.sampleTime
                while (ai < samples.size && samples[ai].timeUs <= t) { writeAudio(mx, at, samples[ai], info); ai++ }
                info.set(0, n, t, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mx.writeSampleData(vt, buf, info)
                ex.advance()
            }
            while (ai < samples.size) { writeAudio(mx, at, samples[ai], info); ai++ }
            mx.stop()
        } finally {
            mx.release(); ex.release()
        }
        return verify(output)
    }

    private fun writeAudio(mx: MediaMuxer, track: Int, s: Sample, info: MediaCodec.BufferInfo) {
        val b = ByteBuffer.wrap(s.data)
        info.set(0, s.data.size, s.timeUs, 0)
        mx.writeSampleData(track, b, info)
    }

    fun verify(file: File): AudioCheck {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            var a = -1f; var v = -1f; var rate = 0
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1e6f else 0f
                if (mime.startsWith("audio/")) { a = d; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE) }
                if (mime.startsWith("video/")) v = d
            }
            if (a <= 0f) throw ExportException("El MP4 final no contiene audio")
            if (v <= 0f) throw ExportException("El MP4 final no contiene video")
            return AudioCheck(a, v, rate)
        } finally { ex.release() }
    }
}
