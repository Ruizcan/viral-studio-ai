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
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.export.ProjectSource
import com.viralstudio.ai.render.ProjectAssets
import com.viralstudio.ai.render2d.CaptionedSource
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
    /** narrativo | medico | ninguno; null = el predeterminado de cada tipo de video. */
    val subtitleStyle: String? = null,
    /** Posición vertical del subtítulo (fracción de la altura); null = predeterminada. */
    val subtitleY: Float? = null,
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
class PreparedVideo(
    val source: FrameSource, val audio: Pcm?, val name: String, val notes: List<String>,
    /** Tiempo real de síntesis de voz (ms) y segundos de audio narrado: para el diagnóstico. */
    val ttsMs: Long = 0, val speechSeconds: Float = 0f,
)

/**
 * Orquesta la parte "inteligente" de cada video del pedido antes del render.
 * Gestión de memoria: el motor de voz se crea para narrar las escenas y se cierra antes de
 * renderizar, de modo que nunca coinciden en memoria voz, IA y recursos gráficos.
 */
class Producer(private val context: Context, private val cacheDir: File) {
    private var ttsMs = 0L

    fun prepare(order: ProductionOrder, item: OrderItem, index: Int, phase: (String) -> Unit): PreparedVideo = when (item.kind) {
        "narrativo" -> prepareNarrative(order, item, index, phase)
        "medico" -> prepareMedical(order, item, index, phase)
        else -> throw ExportException("Tipo de video no admitido: ${item.kind}")
    }

    private fun prepareNarrative(order: ProductionOrder, item: OrderItem, index: Int, phase: (String) -> Unit): PreparedVideo {
        val project0 = try {
            NarrativeCatalog.parse(File(item.projectPath).readText())
        } catch (e: Exception) {
            throw ExportException("El proyecto narrativo no se pudo leer: ${e.message}", e)
        }
        val project = project0.copy(
            voice = order.voice,
            subtitles = project0.subtitles.copy(style = order.subtitleStyle ?: project0.subtitles.style, y = order.subtitleY ?: project0.subtitles.y),
        )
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
        return PreparedVideo(NarrativeSource(timeline), audio, "ViralStudio_${id}_${index + 1}", notes, ttsMs, speech(spoken))
    }

    /** Proyecto 3D (anatomía): voz → duraciones → evaluador v2 + subtítulos médicos + audio. */
    private fun prepareMedical(order: ProductionOrder, item: OrderItem, index: Int, phase: (String) -> Unit): PreparedVideo {
        val loaded = try {
            ProjectJson.decodeFromString(VideoProject.serializer(), File(item.projectPath).readText())
        } catch (e: Exception) {
            throw ExportException("El proyecto 3D no se pudo leer: ${e.message}", e)
        }
        val notes = ArrayList<String>()
        val narrations = loaded.scenes.map { it.narration }
        val spoken = if (order.withVoice) narrate(narrations, order.voice, index, phase, notes) else {
            notes += "Sin voz: duraciones del proyecto y subtítulos con tiempos estimados."
            narrations.map { null }
        }
        val plan = MedicalPlan.plan(loaded.copy(quality = order.quality), spoken,
            order.subtitleStyle ?: MedicalPlan.SUBTITLE_STYLE, order.subtitleY ?: MedicalPlan.SUBTITLE_Y)
        val pa = ProjectAssets(context)
        val evaluator = try {
            ProjectEvaluator(plan.project, pa.library, pa.models)
        } catch (e: IllegalArgumentException) {
            throw ExportException(e.message ?: "Proyecto inválido", e)
        }
        phase("Mezclando audio")
        val audio = if (order.withVoice || order.music) MedicalPlan.mix(plan, spoken, order.music) else null
        val id = loaded.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val source = CaptionedSource(ProjectSource(evaluator, pa), plan.captions)
        return PreparedVideo(source, audio, "ViralStudio_${id}_${index + 1}", notes, ttsMs, speech(spoken))
    }

    private fun speech(spoken: List<SpokenScene?>) = spoken.sumOf { (it?.pcm?.seconds ?: 0f).toDouble() }.toFloat()

    private fun narrate(project: NarrativeProject, index: Int, phase: (String) -> Unit, notes: MutableList<String>): List<SpokenScene?> =
        narrate(project.scenes.map { it.narration }, project.voice, index, phase, notes)

    private fun narrate(narrations: List<String>, voice: VoiceSpec, index: Int, phase: (String) -> Unit, notes: MutableList<String>): List<SpokenScene?> = runBlocking {
        phase("Iniciando voz del sistema")
        val t0 = android.os.SystemClock.elapsedRealtime()
        val tts = SystemTts.create(context)
        try {
            val dir = File(cacheDir, "tts").apply { mkdirs() }
            var exact = 0
            val out = narrations.mapIndexed { i, text ->
                if (text.isBlank()) null else {
                    phase("Narrando escena ${i + 1}/${narrations.size}")
                    tts.speak(text, File(dir, "v${index}_$i.wav"), voice.name, voice.locale, voice.pitch, voice.rate)
                        .also { if (it.wordStarts != null) exact++ }
                }
            }
            val spokenCount = out.count { it != null }
            notes += "Voz: motor ${tts.engine}" + (voice.name?.let { " · $it" } ?: " · voz predeterminada en español")
            notes += if (exact == spokenCount) "Subtítulos: tiempos por palabra informados por el motor de voz."
            else "Subtítulos: duración real de cada frase; reparto por palabra aproximado en ${spokenCount - exact} de $spokenCount escenas (el motor no informó el tiempo de cada palabra)."
            out
        } finally {
            tts.shutdown()
            ttsMs = android.os.SystemClock.elapsedRealtime() - t0
            File(cacheDir, "tts").listFiles()?.forEach { it.delete() }
        }
    }
}
