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
    // SEEDS=1,2,3 repite la frase con varias semillas (out-<semilla>.wav) para medir la variabilidad.
    val seeds = System.getenv("SEEDS")?.split(',')?.map { it.trim().toLong() } ?: listOf(1L)
    // PARAMS=etiqueta:exag:cfg,… sintetiza la misma frase con varios ajustes de interpretación (out-<etiqueta>.wav).
    val params = System.getenv("PARAMS")?.split(',')?.map { it.split(':') }?.map { Triple(it[0], it[1].toFloat(), it[2].toFloat()) }
    if (params != null) {
        for ((label, ex, cfg) in params) {
            val r = e.synthesize(text, voice, ChatterboxEngine.Params(exaggeration = ex, cfgWeight = cfg, flowSteps = steps, seed = seeds.first())) { }
            println("$label exag=$ex cfg=$cfg · voz ${r.speechTokens} tokens · audio %.2f s".format(r.samples.size.toDouble() / r.sampleRate))
            writeWav(File(out.path.removeSuffix(".wav") + "-$label.wav"), r.samples, r.sampleRate)
        }
        e.close(); return
    }
    for (seed in seeds) {
    val r = e.synthesize(text, voice, ChatterboxEngine.Params(flowSteps = steps, seed = seed)) { }
    val secs = r.samples.size.toDouble() / r.sampleRate
    print("semilla $seed · ")
    println("texto ${r.textTokens} tokens · voz ${r.speechTokens} tokens en %.1f s (%.1f tok/s) · decodificador %.1f s · audio %.1f s · límite ${r.hitLimit} · memoria JVM %d MB"
        .format(r.lmSeconds, r.speechTokens / r.lmSeconds, r.decoderSeconds, secs, (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) shr 20))
    writeWav(if (seeds.size == 1) out else File(out.path.removeSuffix(".wav") + "-$seed.wav"), r.samples, r.sampleRate)
    }
    e.close()
}

private fun writeWav(f: File, s: FloatArray, rate: Int) {
    val b = ByteBuffer.allocate(44 + s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + s.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(s.size * 2)
    for (v in s) b.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    RandomAccessFile(f, "rw").use { it.setLength(0); it.write(b.array()) }
}
