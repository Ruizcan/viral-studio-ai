package com.viralstudio.ai.voice

import com.viralstudio.ai.audio.SpokenScene
import java.io.File

/**
 * Motor de voz intercambiable. El resto de la producción (escenas, subtítulos, mezcla,
 * render) sólo ve [SpokenScene]: cambiar de motor no cambia nada más.
 *
 * Cada proveedor declara lo que REALMENTE admite ([Capabilities]); la interfaz sólo muestra
 * los controles que tienen efecto en el motor elegido.
 */
interface VoiceProvider {
    val id: String
    val title: String
    val capabilities: Capabilities
    /** Requisitos, limitaciones y privacidad, en texto para el usuario. */
    val requirements: List<String>
    val limitations: List<String>

    /** Estado actual: si se puede usar ya y, si no, por qué. */
    fun availability(): Availability

    /** Voces que ofrece (puede necesitar cargar el motor). */
    suspend fun voices(): List<VoiceOption>

    /** Abre el motor (carga el modelo o prepara la conexión). Cerrar con [VoiceSession.close]. */
    suspend fun open(): VoiceSession
}

interface VoiceSession : AutoCloseable {
    /** Descripción del modelo realmente usado (para el diagnóstico). */
    val model: String
    /** Segundos que tardó en cargarse. */
    val loadSeconds: Double
    /** Sintetiza una frase. Lanza [VoiceException] con un mensaje claro si falla. */
    suspend fun speak(request: SpeechRequest, workDir: File): SpokenScene

    /**
     * Toda la narración en UNA solicitud, ya dividida en una escena por frase (mismo orden que
     * [requests]). null = el motor no lo admite o no es viable (se narra frase a frase).
     */
    suspend fun speakAll(requests: List<SpeechRequest>, workDir: File): BatchSpeech? = null
}

/** Resultado de narrar todo de una vez: una escena por frase y cómo se dividió. */
class BatchSpeech(val scenes: List<SpokenScene>, val notes: List<String>, val requests: Int = 1)

data class Capabilities(
    val offline: Boolean,
    /** Envía texto a un servicio externo (requiere autorización explícita). */
    val sendsTextOnline: Boolean,
    /** Acepta notas de interpretación en lenguaje natural (separadas del texto). */
    val styleInstructions: Boolean,
    val rate: Boolean,
    val pitch: Boolean,
    /** Intensidad emocional ajustable (p. ej. «exaggeration» en Chatterbox). */
    val expressiveness: Boolean,
    /** Informa del instante de cada palabra (subtítulos exactos). */
    val wordTimings: Boolean,
    /** Sintetiza texto (false = sólo importa audio ya grabado). */
    val synthesizes: Boolean = true,
    /** Acepta énfasis en palabras concretas (Gemini: palabras clave en MAYÚSCULAS). */
    val emphasis: Boolean = false,
) {
    /** Controles de interpretación que este motor aplica de verdad (para informes y la prueba del guion). */
    fun realControls(): List<String> = buildList {
        if (styleInstructions) add("estilo e intención en lenguaje natural")
        if (expressiveness) add("intensidad emocional")
        if (rate) add("velocidad")
        if (pitch) add("tono")
        if (emphasis) add("énfasis por palabra")
        if (synthesizes) add("pausas antes/después (silencio real en la mezcla)")
    }
    fun missingControls(): List<String> = buildList {
        if (!styleInstructions) add("instrucciones de estilo")
        if (!expressiveness) add("intensidad emocional")
        if (!rate) add("velocidad")
        if (!pitch) add("tono")
        if (!emphasis) add("énfasis por palabra")
    }
}

data class Availability(val ready: Boolean, val status: String, val action: String? = null)

data class VoiceOption(
    val id: String,
    val label: String,
    val description: String = "",
    val locale: String = "es-US",
    val offline: Boolean = true,
)

data class SpeechRequest(
    /** Texto que se pronuncia (sin marcas ni instrucciones). */
    val text: String,
    val voice: String?,
    val locale: String,
    /** Dirección de la escena (sólo se aplica lo que el motor admita). */
    val direction: NarrationDirector.SceneDirection,
    /** Clave para guardar y reutilizar la frase ya sintetizada. */
    val cacheTag: String = "",
)

class VoiceException(message: String, val kind: Kind = Kind.ERROR, cause: Throwable? = null,
                     /** Cuota concreta alcanzada (si el error fue de cuota). */
                     val quota: com.viralstudio.ai.generator.QuotaInfo? = null,
                     /** Modelo que falló (p. ej. gemini-3.8-flash-tts). */
                     val model: String? = null,
                     /** Código HTTP de la respuesta, si la hubo. */
                     val http: Int? = null,
                     /** Diagnóstico completo de la respuesta (sin clave), para copiarlo. */
                     val diagnostic: String? = null) : Exception(message, cause) {
    enum class Kind {
        ERROR,
        /** Sin conexión o tiempo agotado: se puede reintentar más tarde. */
        NETWORK,
        /** Cuota gratuita agotada: esperar (no se cambia a pago). */
        QUOTA,
        /** Clave o configuración no válida. */
        AUTH,
        /** El usuario no autorizó enviar el texto al servicio. */
        CONSENT,
        CANCELLED,
    }
}
