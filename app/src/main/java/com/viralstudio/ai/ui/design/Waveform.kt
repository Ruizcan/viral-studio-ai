package com.viralstudio.ai.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.viralstudio.ai.ui.Vs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Picos de un WAV PCM de 16 bits leídos del propio archivo (no una forma decorativa).
 * Devuelve null si el archivo no es WAV PCM 16 (p. ej. un MP3 importado).
 */
object WavPeaks {
    fun read(file: File, bins: Int = 96): FloatArray? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val head = ByteArray(12); f.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
            var channels = 1; var bits = 16; var format = 1
            var dataStart = -1L; var dataLen = 0L
            val ch = ByteArray(8)
            while (f.filePointer + 8 <= f.length()) {
                f.readFully(ch)
                val id = String(ch, 0, 4, Charsets.US_ASCII)
                val len = ByteBuffer.wrap(ch, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (id == "fmt ") {
                    val b = ByteArray(16); f.readFully(b)
                    val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
                    format = bb.short.toInt(); channels = bb.short.toInt().coerceAtLeast(1); bb.int; bb.int; bb.short; bits = bb.short.toInt()
                    f.seek(f.filePointer + (len - 16) + (len and 1))
                } else if (id == "data") {
                    dataStart = f.filePointer; dataLen = min(len, f.length() - dataStart); break
                } else f.seek(f.filePointer + len + (len and 1))
            }
            if (dataStart < 0 || format != 1 || bits != 16 || dataLen <= 0) return null
            val frames = dataLen / (2 * channels)
            val perBin = max(1L, frames / bins)
            val out = FloatArray(bins)
            val binBytes = perBin * 2 * channels
            val buf = ByteArray(binBytes.coerceAtMost(1L shl 20).toInt())
            for (i in 0 until bins) {
                val start = dataStart + i * binBytes
                f.seek(start)
                val want = min(buf.size.toLong(), dataStart + dataLen - start).toInt()
                if (want <= 0) break
                f.readFully(buf, 0, want)
                val bb = ByteBuffer.wrap(buf, 0, want).order(ByteOrder.LITTLE_ENDIAN)
                var sum = 0.0; var n = 0; var peak = 0
                while (bb.remaining() >= 2) { val s = bb.short.toInt(); val a = abs(s); if (a > peak) peak = a; sum += s.toDouble() * s; n++ }
                // mezcla de pico y RMS: se parece a lo que muestran los editores de audio
                val rms = if (n > 0) sqrt(sum / n) else 0.0
                out[i] = ((0.6 * peak + 0.4 * rms * 1.8) / 32768.0).toFloat().coerceIn(0f, 1f)
            }
            out
        }
    }.getOrNull()
}

/** Forma de onda de un archivo de audio real; [active] la resalta (toma en reproducción). */
@Composable
fun Waveform(file: File, modifier: Modifier = Modifier, active: Boolean = false, height: Dp = 44.dp, bins: Int = 96) {
    var peaks by remember(file.path, file.lastModified()) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(file.path, file.lastModified()) { peaks = withContext(Dispatchers.IO) { WavPeaks.read(file, bins) } }
    val p = peaks
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = "Forma de onda" }) {
        val mid = size.height / 2
        if (p == null) {
            drawRect(Vs.Line, Offset(0f, mid - 0.5f), Size(size.width, 1f)); return@Canvas
        }
        val step = size.width / p.size
        val w = (step * 0.6f).coerceAtLeast(1f)
        p.forEachIndexed { i, v ->
            val h = (v * size.height).coerceAtLeast(2f)
            drawRoundRect(if (active) Vs.Fg else Vs.Muted, Offset(i * step, mid - h / 2), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}
