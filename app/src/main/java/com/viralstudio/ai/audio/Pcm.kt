package com.viralstudio.ai.audio

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Audio mono en coma flotante (-1..1). Independiente de Android: se prueba en la JVM. */
class Pcm(val rate: Int, val data: FloatArray) {
    val seconds: Float get() = data.size.toFloat() / rate

    fun resample(to: Int): Pcm {
        if (to == rate) return this
        val n = (data.size.toLong() * to / rate).toInt()
        val out = FloatArray(n)
        val k = rate.toDouble() / to
        for (i in 0 until n) {
            val x = i * k
            val i0 = x.toInt().coerceAtMost(data.size - 1)
            val i1 = min(i0 + 1, data.size - 1)
            val f = (x - i0).toFloat()
            out[i] = data[i0] * (1 - f) + data[i1] * f
        }
        return Pcm(to, out)
    }

    /** Recorta silencio inicial/final por debajo de [threshold] (deja 40 ms de margen). */
    fun trim(threshold: Float = 0.01f): Pcm {
        var a = 0; var b = data.size - 1
        while (a < data.size && abs(data[a]) < threshold) a++
        while (b > a && abs(data[b]) < threshold) b--
        if (a >= b) return Pcm(rate, FloatArray(0))
        val pad = rate / 25
        return Pcm(rate, data.copyOfRange(max(0, a - pad), min(data.size, b + pad)))
    }

    /** Energía (RMS normalizada 0–1) por cada frame de video: mueve la boca de los personajes. */
    fun envelope(fps: Int, offsetSeconds: Float, frames: Int): FloatArray {
        val out = FloatArray(frames)
        val win = rate / fps
        var peak = 1e-4f
        val raw = FloatArray(frames)
        for (f in 0 until frames) {
            val s0 = ((f.toFloat() / fps - offsetSeconds) * rate).toInt()
            if (s0 + win <= 0 || s0 >= data.size) continue
            var acc = 0.0; var n = 0
            for (i in max(0, s0) until min(data.size, s0 + win)) { acc += data[i] * data[i]; n++ }
            if (n > 0) { raw[f] = sqrt(acc / n).toFloat(); peak = max(peak, raw[f]) }
        }
        for (f in 0 until frames) {
            val v = (raw[f] / (peak * 0.7f)).coerceIn(0f, 1f)
            out[f] = if (v < 0.08f) 0f else v
        }
        return out
    }

    companion object {
        /** Lee un WAV PCM de 16 bits (mono o estéreo → mono). */
        fun readWav(file: File): Pcm = readWav(file.readBytes())

        fun readWav(bytes: ByteArray): Pcm {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") { "No es un WAV" }
            var pos = 12
            var channels = 1; var rate = 0; var bits = 16
            var dataStart = -1; var dataLen = 0
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4)
                val len = bb.getInt(pos + 4)
                if (id == "fmt ") {
                    val fmt = bb.getShort(pos + 8).toInt()
                    require(fmt == 1) { "WAV no PCM (formato $fmt)" }
                    channels = bb.getShort(pos + 10).toInt(); rate = bb.getInt(pos + 12); bits = bb.getShort(pos + 22).toInt()
                } else if (id == "data") {
                    dataStart = pos + 8
                    // Algunos motores escriben 0 o -1 como longitud si el archivo se cerró en streaming
                    dataLen = if (len <= 0 || dataStart + len > bytes.size) bytes.size - dataStart else len
                    break
                }
                pos += 8 + len + (len and 1)
            }
            require(rate > 0 && dataStart > 0) { "WAV incompleto" }
            require(bits == 16) { "WAV de $bits bits no admitido" }
            val frames = dataLen / (2 * channels)
            val out = FloatArray(frames)
            for (i in 0 until frames) {
                var acc = 0f
                for (c in 0 until channels) acc += bb.getShort(dataStart + (i * channels + c) * 2) / 32768f
                out[i] = acc / channels
            }
            return Pcm(rate, out)
        }

        fun writeWav(p: Pcm, file: File) {
            val bos = ByteArrayOutputStream()
            val pcm = toPcm16(p.data)
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(p.rate).putInt(p.rate * 2).putShort(2).putShort(16)
            h.put("data".toByteArray()).putInt(pcm.size)
            bos.write(h.array()); bos.write(pcm)
            file.writeBytes(bos.toByteArray())
        }

        fun toPcm16(d: FloatArray): ByteArray {
            val bb = ByteBuffer.allocate(d.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (v in d) bb.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            return bb.array()
        }
    }
}
