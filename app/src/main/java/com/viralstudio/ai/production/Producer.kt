package com.viralstudio.ai.production

import android.content.Context
import com.viralstudio.ai.audio.NarrativeAudio
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.audio.SpokenScene
import com.viralstudio.ai.export.ExportException
import com.viralstudio.ai.export.FrameSource
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.narrative.NarrativeProject
import com.viralstudio.ai.narrative.NarrativeTimeline
import com.viralstudio.ai.narrative.VoiceSpec
import com.viralstudio.ai.render2d.NarrativeSource
import com.viralstudio.ai.voice.SystemTts
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Pedido de producción: hasta 10 videos que el servicio fabrica de principio a fin. */
@Serializable
data class ProductionOrder(
    val items: List<OrderItem>,
    val voice: VoiceSpec = VoiceSpec(),
    /** false = sin narración (duraciones estimadas, sólo música y efectos). */
    val withVoice: Boolean = true,
    val music: Boolean = true,
    val quality: String = "medio",
) {
    companion object {
        const val MAX_ITEMS = 10
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

@Serializable
data class OrderItem(
    /** narrativo | medico */
    val kind: String,
    /** Proyecto ya compilado (JSON en almacenamiento interno). */
    val projectPath: String,
    val label: String = "",
)

/** Video listo para renderizar: frames + audio mezclado + notas para el usuario. */
class PreparedVideo(val source: FrameSource, val audio: Pcm?, val name: String, val notes: List<String>)

/**
 * Orquesta la parte "inteligente" de cada video del pedido antes del render.
 * Gestión de memoria: el motor de voz se crea para narrar las escenas y se cierra antes de
 * renderizar, de modo que nunca coinciden en memoria voz, IA y recursos gráficos.
 */
class Producer(private val context: Context, private val cacheDir: File) {

    fun prepare(order: ProductionOrder, item: OrderItem, index: Int, phase: (String) -> Unit): PreparedVideo = when (item.kind) {
        "narrativo" -> prepareNarrative(order, item, index, phase)
        else -> throw ExportException("Tipo de video no admitido: ${item.kind}")
    }

    private fun prepareNarrative(order: ProductionOrder, item: OrderItem, index: Int, phase: (String) -> Unit): PreparedVideo {
        val project0 = try {
            NarrativeCatalog.parse(File(item.projectPath).readText())
        } catch (e: Exception) {
            throw ExportException("El proyecto narrativo no se pudo leer: ${e.message}", e)
        }
        val project = project0.copy(voice = order.voice)
        val errors = NarrativeCatalog.validate(project)
        if (errors.isNotEmpty()) throw ExportException("Proyecto no válido: ${errors.take(5).joinToString("; ")}")
        val notes = ArrayList<String>()
        val spoken: List<SpokenScene?> = if (order.withVoice) narrate(project, index, phase, notes) else {
            notes += "Sin voz: duraciones estimadas por sílabas, subtítulos con tiempos aproximados."
            project.scenes.map { null }
        }
        val timings = if (order.withVoice) NarrativeAudio.timings(project, spoken) else null
        val timeline = NarrativeTimeline(project, timings)
        phase("Mezclando audio")
        val audio = if (order.withVoice || order.music) NarrativeAudio.mix(project, timeline, spoken, music = order.music) else null
        val id = project.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        return PreparedVideo(NarrativeSource(timeline), audio, "ViralStudio_${id}_${index + 1}", notes)
    }

    private fun narrate(project: NarrativeProject, index: Int, phase: (String) -> Unit, notes: MutableList<String>): List<SpokenScene?> = runBlocking {
        phase("Iniciando voz del sistema")
        val tts = SystemTts.create(context)
        try {
            val dir = File(cacheDir, "tts").apply { mkdirs() }
            var exact = 0
            val out = project.scenes.mapIndexed { i, s ->
                if (s.narration.isBlank()) null else {
                    phase("Narrando escena ${i + 1}/${project.scenes.size}")
                    tts.speak(s.narration, File(dir, "v${index}_$i.wav"), project.voice.name, project.voice.locale, project.voice.pitch, project.voice.rate)
                        .also { if (it.wordStarts != null) exact++ }
                }
            }
            val spokenCount = out.count { it != null }
            notes += "Voz: motor ${tts.engine}" + (project.voice.name?.let { " · $it" } ?: " · voz predeterminada en español")
            notes += if (exact == spokenCount) "Subtítulos: tiempos por palabra informados por el motor de voz."
            else "Subtítulos: duración real de cada frase; reparto por palabra aproximado en ${spokenCount - exact} de $spokenCount escenas (el motor no informó el tiempo de cada palabra)."
            out
        } finally {
            tts.shutdown()
            File(cacheDir, "tts").listFiles()?.forEach { it.delete() }
        }
    }
}
