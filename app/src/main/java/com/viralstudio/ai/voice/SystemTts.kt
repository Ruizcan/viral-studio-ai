package com.viralstudio.ai.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.narrative.Narration
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Voz disponible en el motor TTS del teléfono. */
data class VoiceInfo(val name: String, val locale: String, val offline: Boolean, val quality: Int) {
    val label: String get() = buildString {
        append(locale.replace('_', '-'))
        append(" · ").append(name.substringAfterLast('-').ifBlank { name })
        if (!offline) append(" · requiere conexión")
    }
}

class TtsException(msg: String, cause: Throwable? = null) : Exception(msg, cause)

/**
 * Narración con el motor de síntesis de voz del sistema (gratuito y local cuando la voz está
 * descargada en el teléfono). Escribe cada frase a un WAV con `synthesizeToFile` y registra
 * el instante de cada palabra con `onRangeStart` (si el motor lo informa).
 *
 * La app no tiene permiso INTERNET: si la voz elegida necesita red, el motor del sistema es
 * quien decide; se marca en la lista como "requiere conexión" y se prefieren voces locales.
 */
class SystemTts private constructor(private val tts: TextToSpeech, val engine: String) {

    companion object {
        /** Inicializa el motor (espera al callback onInit). */
        suspend fun create(context: Context): SystemTts {
            var ref: TextToSpeech? = null
            val status = withTimeout(15_000) {
                suspendCancellableCoroutine { cont ->
                    ref = TextToSpeech(context.applicationContext) { st -> if (cont.isActive) cont.resume(st) }
                    cont.invokeOnCancellation { ref?.shutdown() }
                }
            }
            val t = ref!!
            if (status != TextToSpeech.SUCCESS) { t.shutdown(); throw TtsException("El motor de voz del sistema no está disponible (código $status). Instala o activa un motor TTS en Ajustes › Accesibilidad › Salida de texto a voz.") }
            return SystemTts(t, t.defaultEngine ?: "desconocido")
        }

        private val LATAM = listOf("es-US", "es-MX", "es-419", "es-CO", "es-AR", "es-CL", "es-PE")
    }

    /** Voces en español, primero las latinoamericanas locales de mejor calidad. */
    fun spanishVoices(): List<VoiceInfo> {
        val vs: Set<Voice> = runCatching { tts.voices }.getOrNull() ?: emptySet()
        return vs.filter { it.locale.language == "es" }
            .map { VoiceInfo(it.name, it.locale.toLanguageTag(), !it.isNetworkConnectionRequired, it.quality) }
            .sortedWith(compareBy<VoiceInfo>({ !it.offline }, { l -> LATAM.indexOf(l.locale).let { if (it < 0) 99 else it } }, { -it.quality }))
    }

    private fun pick(name: String?, locale: String): Voice? {
        val vs = runCatching { tts.voices }.getOrNull() ?: return null
        name?.let { n -> vs.firstOrNull { it.name == n }?.let { return it } }
        val es = vs.filter { it.locale.language == "es" }
        return es.filter { !it.isNetworkConnectionRequired }.sortedWith(compareBy({ v -> (listOf(locale) + LATAM).indexOf(v.locale.toLanguageTag()).let { if (it < 0) 99 else it } }, { -it.quality })).firstOrNull()
            ?: es.firstOrNull()
    }

    /**
     * Sintetiza [text] a [out] (WAV) y devuelve el audio y el inicio de cada palabra.
     * [pitch] y [rate] = 1 son los valores normales del motor.
     */
    suspend fun speak(text: String, out: File, voiceName: String?, locale: String, pitch: Float, rate: Float): SpokenScene {
        val clean = Narration.speakable(text)
        val voice = pick(voiceName, locale)
        if (voice != null) tts.voice = voice else {
            val r = tts.setLanguage(Locale.forLanguageTag(locale))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                throw TtsException("No hay voz en español instalada. Descárgala en Ajustes › Accesibilidad › Salida de texto a voz › Idioma.")
        }
        tts.setPitch(pitch); tts.setSpeechRate(rate)
        out.parentFile?.mkdirs(); out.delete()
        val id = "u" + System.nanoTime()
        // Rango de caracteres → frame de audio en que empieza (onRangeStart, API 26)
        val ranges = ArrayList<Pair<Int, Int>>()
        var sampleRate = 0
        withTimeout(60_000) {
            suspendCancellableCoroutine { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onBeginSynthesis(utteranceId: String?, rate: Int, audioFormat: Int, channelCount: Int) { sampleRate = rate }
                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) { synchronized(ranges) { ranges += start to frame } }
                    override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
                    @Deprecated("API antigua") override fun onError(utteranceId: String?) { onError(utteranceId, -1) }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == id && cont.isActive) cont.resumeWithException(TtsException("Error del motor de voz ($errorCode) al narrar: \"${clean.take(40)}…\""))
                    }
                })
                val r = tts.synthesizeToFile(clean, Bundle(), out, id)
                if (r != TextToSpeech.SUCCESS && cont.isActive) cont.resumeWithException(TtsException("El motor de voz rechazó la frase (código $r)"))
                cont.invokeOnCancellation { tts.stop() }
            }
        }
        if (!out.exists() || out.length() < 100) throw TtsException("El motor de voz no generó audio para: \"${clean.take(40)}…\"")
        val pcm = Pcm.readWav(out)
        if (pcm.seconds < 0.1f) throw TtsException("El audio generado está vacío")
        // Recorte del silencio inicial: los tiempos de palabra se desplazan igual
        val lead = leadingSilence(pcm)
        var end = pcm.data.size - 1
        while (end > lead && kotlin.math.abs(pcm.data[end]) < 0.01f) end--
        val trimmed = Pcm(pcm.rate, pcm.data.copyOfRange(lead, minOf(pcm.data.size, end + pcm.rate / 25)))
        val rateHz = if (sampleRate > 0) sampleRate else pcm.rate
        val starts = wordStarts(clean, synchronized(ranges) { ranges.toList() }, rateHz, lead.toFloat() / pcm.rate)
        return SpokenScene(trimmed, starts)
    }

    private fun leadingSilence(p: Pcm): Int {
        var a = 0
        while (a < p.data.size && kotlin.math.abs(p.data[a]) < 0.01f) a++
        return (a - p.rate / 25).coerceAtLeast(0).coerceAtMost(p.data.size)
    }

    /** Asigna a cada palabra (separada por espacios, como Narration.words) su instante. */
    private fun wordStarts(clean: String, ranges: List<Pair<Int, Int>>, rate: Int, shift: Float): List<Float>? {
        if (ranges.isEmpty() || rate <= 0) return null
        val words = Narration.words(clean)
        // Posición de inicio de cada palabra en el texto
        val pos = ArrayList<Int>()
        var from = 0
        for ((w, _) in words) {
            val core = w.trim { !it.isLetterOrDigit() }.ifEmpty { w }
            val i = clean.indexOf(core, from)
            if (i < 0) return null
            pos += i; from = i + core.length
        }
        val sorted = ranges.sortedBy { it.first }
        val out = pos.map { p ->
            val r = sorted.lastOrNull { it.first <= p } ?: return null
            (r.second.toFloat() / rate - shift).coerceAtLeast(0f)
        }
        // Debe ser no decreciente y no todo igual
        for (i in 1 until out.size) if (out[i] < out[i - 1]) return null
        return if (out.distinct().size >= maxOf(1, out.size / 2)) out else null
    }

    fun shutdown() { runCatching { tts.stop() }; tts.shutdown() }
}
