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
    /** Informe de la voz (motor, modelo, tiempos, memoria, formato) para el diagnóstico. */
    val voiceReport: String = "",
)

/**
 * Orquesta la parte "inteligente" de cada video del pedido antes del render.
 * Gestión de memoria: el motor de voz se crea para narrar las escenas y se cierra antes de
 * renderizar, de modo que nunca coinciden en memoria voz, IA y recursos gráficos.
 */
class Producer(private val context: Context, private val cacheDir: File) {
    private var ttsMs = 0L
    private var voiceReport = ""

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
        val spoken: List<SpokenScene?> = if (order.withVoice) narrate(project.scenes.map { it.narration }, "narrativo", project.genre, project.id, order.voice, phase, notes,
            project.scenes.map { it.voice }) else {
            notes += "Sin voz: duraciones estimadas por sílabas, subtítulos con tiempos aproximados."
            project.scenes.map { null }
        }
        val timings = if (order.withVoice) NarrativeAudio.timings(project, spoken) else null
        val timeline = NarrativeTimeline(project, timings)
        phase("Mezclando audio")
        val audio = if (order.withVoice || order.music) NarrativeAudio.mix(project, timeline, spoken, music = order.music) else null
        val id = project.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        return PreparedVideo(NarrativeSource(timeline), audio, "ViralStudio_${id}_${index + 1}", notes, ttsMs, speech(spoken), voiceReport)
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
        val spoken = if (order.withVoice) narrate(narrations, "medico", null, loaded.id, order.voice, phase, notes,
            com.viralstudio.ai.narrative.story.VoiceDirector.cues(narrations, null, "medico")) else {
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
        return PreparedVideo(source, audio, "ViralStudio_${id}_${index + 1}", notes, ttsMs, speech(spoken), voiceReport)
    }

    private fun speech(spoken: List<SpokenScene?>) = spoken.sumOf { (it?.pcm?.seconds ?: 0f).toDouble() }.toFloat()

    /**
     * Voz con el motor elegido ([com.viralstudio.ai.voice.Narrator]). Si el motor no está
     * disponible o falla, el error sube tal cual: nunca se cambia en silencio a otra voz.
     */
    private fun narrate(narrations: List<String>, kind: String, genre: String?, projectId: String, voice: VoiceSpec,
                        phase: (String) -> Unit, notes: MutableList<String>, cues: List<com.viralstudio.ai.narrative.VoiceCueSpec?>? = null): List<SpokenScene?> = runBlocking {
        val t0 = android.os.SystemClock.elapsedRealtime()
        try {
            val r = com.viralstudio.ai.voice.Narrator(context).narrate(narrations, kind, genre, voice, projectId, File(cacheDir, "tts"), phase, cues)
            voiceReport = r.report.text()
            notes += "Voz: ${r.report.engine} · ${r.report.model} · ${r.report.voice} · estilo ${r.report.style}"
            notes += r.report.notes
            r.spoken
        } finally {
            ttsMs = android.os.SystemClock.elapsedRealtime() - t0
        }
    }
}
