package com.viralstudio.ai.voiceprobe

import com.viralstudio.ai.voice.chatterbox.ChatterboxEngine
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun main(args: Array<String>) {
    val dir = File(args[0]); val out = File(args[1]); val voice = args[2]; val steps = args[3].toInt(); val threads = args[4].toInt()
    // Texto en un archivo UTF-8 con @ruta: los argumentos de la JVM pierden los acentos con locale POSIX.
    val text = args.drop(5).joinToString(" ").let { if (it.startsWith("@")) File(it.drop(1)).readText(Charsets.UTF_8).trim() else it }
    val e = ChatterboxEngine.load(dir, threads)
    println("carga %.1f s".format(e.loadSeconds))
    val r = e.synthesize(text, voice, ChatterboxEngine.Params(flowSteps = steps, seed = 1)) { println(it) }
    val secs = r.samples.size.toDouble() / r.sampleRate
    println("texto ${r.textTokens} tokens · voz ${r.speechTokens} tokens en %.1f s (%.1f tok/s) · decodificador %.1f s · audio %.1f s · límite ${r.hitLimit} · memoria JVM %d MB"
        .format(r.lmSeconds, r.speechTokens / r.lmSeconds, r.decoderSeconds, secs, (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) shr 20))
    writeWav(out, r.samples, r.sampleRate)
    e.close()
}

private fun writeWav(f: File, s: FloatArray, rate: Int) {
    val b = ByteBuffer.allocate(44 + s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + s.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(s.size * 2)
    for (v in s) b.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    RandomAccessFile(f, "rw").use { it.setLength(0); it.write(b.array()) }
}
