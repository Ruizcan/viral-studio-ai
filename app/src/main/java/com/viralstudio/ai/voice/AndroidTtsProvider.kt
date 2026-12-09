package com.viralstudio.ai.voice

import android.content.Context
import android.os.SystemClock
import com.viralstudio.ai.audio.SpokenScene
import java.io.File

/**
 * Voz del sistema Android (gratis y local si la voz está descargada). Admite ritmo y tono;
 * no admite instrucciones de estilo. Suele informar el instante de cada palabra.
 */
class AndroidTtsProvider(private val context: Context) : VoiceProvider {
    override val id = "android"
    override val title = "Voz del sistema Android (local)"
    override val capabilities = Capabilities(
        offline = true, sendsTextOnline = false, styleInstructions = false, rate = true, pitch = true,
        expressiveness = false, wordTimings = true,
    )
    override val requirements = listOf("Un motor de voz instalado (Ajustes › Accesibilidad › Salida de texto a voz) con una voz en español descargada.")
    override val limitations = listOf(
        "Sonido más robótico y sin emociones: el motor no acepta indicaciones de interpretación.",
        "Sólo ritmo y tono, ajustados de forma moderada por el director de narración.",
    )

    override fun availability() = Availability(true, "Disponible (depende del motor TTS instalado en el teléfono)")

    override suspend fun voices(): List<VoiceOption> {
        val t = SystemTts.create(context)
        return try { t.spanishVoices().map { VoiceOption(it.name, it.label, "", it.locale, it.offline) } } finally { t.shutdown() }
    }

    override suspend fun open(): VoiceSession {
        val t0 = SystemClock.elapsedRealtime()
        val tts = SystemTts.create(context)
        val load = (SystemClock.elapsedRealtime() - t0) / 1000.0
        return object : VoiceSession {
            override val model = "Android TTS (${tts.engine})"
            override val loadSeconds = load
            override suspend fun speak(request: SpeechRequest, workDir: File): SpokenScene =
                tts.speak(request.text, File(workDir, "a${System.nanoTime()}.wav").also { workDir.mkdirs() }, request.voice, request.locale,
                    request.direction.pitch, request.direction.rate)
            override fun close() = tts.shutdown()
        }
    }
}
