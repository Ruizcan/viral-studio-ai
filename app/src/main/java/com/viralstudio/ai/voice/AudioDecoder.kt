package com.viralstudio.ai.voice

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.viralstudio.ai.audio.Pcm
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

/** Decodifica WAV, MP3 o M4A (AAC) a audio mono con los códecs del propio teléfono. */
object AudioDecoder {
    const val MAX_SECONDS = 15 * 60

    fun decode(context: Context, uri: Uri): Pcm {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw VoiceException("El archivo no contiene audio (admitidos: WAV, MP3, M4A).")
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()
            val out = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var floatPcm = false
            try {
                while (true) {
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                            else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    } else if (o >= 0) {
                        val b = codec.getOutputBuffer(o)!!
                        val bytes = ByteArray(info.size); b.position(info.offset); b.get(bytes)
                        out.write(bytes)
                        codec.releaseOutputBuffer(o, false)
                        if (out.size() > MAX_SECONDS.toLong() * rate * channels * 4) throw VoiceException("La narración supera ${MAX_SECONDS / 60} minutos.")
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally { codec.stop(); codec.release() }
            val raw = java.nio.ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
            val bytesPer = if (floatPcm) 4 else 2
            val frames = raw.capacity() / (bytesPer * channels)
            val data = FloatArray(frames) { i ->
                var acc = 0f
                for (c in 0 until channels) {
                    val pos = (i * channels + c) * bytesPer
                    acc += if (floatPcm) raw.getFloat(pos) else raw.getShort(pos) / 32768f
                }
                acc / channels
            }
            if (data.size < rate / 5) throw VoiceException("El audio importado está vacío o es demasiado corto.")
            return Pcm(rate, data)
        } catch (e: VoiceException) { throw e
        } catch (e: Exception) { throw VoiceException("No se pudo leer el audio: ${e.message ?: e.javaClass.simpleName}. Formatos admitidos: WAV, MP3, M4A.", cause = e)
        } finally { ex.release() }
    }
}
