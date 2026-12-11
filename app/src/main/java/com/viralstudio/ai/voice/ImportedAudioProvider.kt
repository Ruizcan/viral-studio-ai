package com.viralstudio.ai.voice

import android.content.Context
import android.net.Uri
import com.viralstudio.ai.audio.Pcm
import java.io.File

/**
 * Narración grabada fuera de la app (WAV, MP3 o M4A) para un video concreto. No sintetiza:
 * la producción divide el archivo en las frases de cada escena ([com.viralstudio.ai.audio.NarrationSplitter])
 * y las escenas se adaptan a su duración real.
 *
 * Si se usa una voz clonada o de otra persona, debe ser propia o contar con su autorización.
 */
class ImportedAudioProvider(private val context: Context) : VoiceProvider {
    val dir: File = File(context.filesDir, "voice-import").apply { mkdirs() }

    override val id = "importado"
    override val title = "Narración importada (WAV, MP3, M4A)"
    override val capabilities = Capabilities(
        offline = true, sendsTextOnline = false, styleInstructions = false, rate = false, pitch = false,
        expressiveness = false, wordTimings = false, synthesizes = false,
    )
    override val requirements = listOf("Un archivo de audio con la narración completa del guion, en el mismo orden de las escenas.")
    override val limitations = listOf(
        "La división en escenas se ajusta a las pausas reales, pero es aproximada: revisa el resultado.",
        "Los subtítulos se reparten dentro de la duración real de cada frase (no hay tiempos por palabra).",
        "Usa sólo tu propia voz o voces con autorización expresa.",
    )

    override fun availability() = Availability(true, "Disponible: importa la narración de cada video en «Probar solo el guion» o en la pestaña Voz.")
    override suspend fun voices(): List<VoiceOption> = emptyList()
    override suspend fun open(): VoiceSession = throw VoiceException("La narración importada no sintetiza voz: importa el audio del video.")

    fun fileFor(projectId: String) = File(dir, projectId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".wav")
    fun has(projectId: String) = fileFor(projectId).isFile

    /** Decodifica y guarda la narración del proyecto; devuelve su duración (s). */
    fun import(projectId: String, uri: Uri): Float {
        val pcm = AudioDecoder.decode(context, uri)
        Pcm.writeWav(pcm, fileFor(projectId))
        return pcm.seconds
    }

    fun load(projectId: String): Pcm = fileFor(projectId).takeIf { it.isFile }?.let { Pcm.readWav(it) }
        ?: throw VoiceException("No hay narración importada para este video. Impórtala o elige otro motor de voz.")
}
