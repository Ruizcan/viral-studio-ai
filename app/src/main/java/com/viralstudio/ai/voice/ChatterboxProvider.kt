package com.viralstudio.ai.voice

import android.content.Context
import java.io.File

/**
 * Chatterbox Multilingual es-MX/LATAM (Resemble AI, MIT), local en el teléfono.
 *
 * Estado: en investigación (etapa C). Los pesos oficiales (`ResembleAI/Chatterbox-Multilingual-es-mx-latam`)
 * se publican en PyTorch (≈ 3,2 GB en float32) y no existe aún una conversión para móvil de
 * esta versión latinoamericana. Mientras no haya un paquete de voz instalado y probado, este
 * motor aparece como NO disponible: nunca se sustituye por otra voz sin avisar.
 */
class ChatterboxProvider(private val context: Context) : VoiceProvider {
    val dir: File = File(context.filesDir, "voices/chatterbox")

    override val id = "chatterbox"
    override val title = "Chatterbox LATAM (local, sin Internet)"
    override val capabilities = Capabilities(
        offline = true, sendsTextOnline = false, styleInstructions = false, rate = false, pitch = false,
        expressiveness = true, wordTimings = false,
    )
    override val requirements = listOf(
        "Un paquete de voz Chatterbox LATAM convertido para Android (descarga o importación aparte; no va dentro de la APK).",
        "Mucha memoria y CPU: se descarga Qwen y no se carga el render mientras narra.",
    )
    override val limitations = listOf(
        "Todavía no hay una conversión para Android del modelo latinoamericano verificada en tu teléfono (etapa C).",
        "Sin tiempos por palabra: subtítulos repartidos dentro de la duración real de cada frase.",
        "El audio generado lleva la marca de agua inaudible de Resemble AI (Perth) si el paquete la incluye.",
    )

    override fun availability() = Availability(false, "No instalado: la conversión del modelo LATAM para Android está en investigación (etapa C).")
    override suspend fun voices(): List<VoiceOption> = emptyList()
    override suspend fun open(): VoiceSession = throw VoiceException("Chatterbox LATAM no está instalado en este teléfono.")
}
