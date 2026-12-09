package com.viralstudio.ai.voice

import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import java.io.File
import java.security.MessageDigest

/**
 * Narraciones ya sintetizadas, guardadas en almacenamiento interno. Si el render falla o se
 * reanuda un lote, la misma frase con el mismo motor, voz y dirección NO se vuelve a
 * sintetizar (no se gasta cuota de Gemini ni minutos de CPU de Chatterbox).
 *
 * Puro (sin Android) para probarlo en la JVM.
 */
class VoiceCache(val dir: File, private val maxBytes: Long = 300L * 1024 * 1024) {
    init { dir.mkdirs() }

    fun key(vararg parts: Any?): String {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update((it?.toString() ?: "∅").toByteArray()); md.update(0) }
        return md.digest().take(16).joinToString("") { "%02x".format(it) }
    }

    fun get(key: String): SpokenScene? {
        val wav = File(dir, "$key.wav")
        if (!wav.isFile) return null
        return runCatching {
            val words = File(dir, "$key.words").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
                ?.split(',')?.map { it.toFloat() }
            wav.setLastModified(System.currentTimeMillis())
            SpokenScene(Pcm.readWav(wav), words)
        }.getOrNull()
    }

    fun put(key: String, sp: SpokenScene) {
        Pcm.writeWav(sp.pcm, File(dir, "$key.wav"))
        val w = File(dir, "$key.words")
        if (sp.wordStarts != null) w.writeText(sp.wordStarts.joinToString(",")) else w.delete()
        trim()
    }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L
    fun count(): Int = dir.listFiles { f -> f.extension == "wav" }?.size ?: 0
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    /** Borra las más antiguas si se supera [maxBytes]. */
    private fun trim() {
        var total = sizeBytes()
        if (total <= maxBytes) return
        dir.listFiles { f -> f.extension == "wav" }?.sortedBy { it.lastModified() }?.forEach { f ->
            if (total <= maxBytes) return
            total -= f.length(); f.delete()
            File(dir, f.nameWithoutExtension + ".words").let { total -= it.length(); it.delete() }
        }
    }
}
