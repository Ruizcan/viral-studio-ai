package com.viralstudio.ai.factory

import android.content.Context
import android.os.SystemClock
import com.viralstudio.ai.ai.LocalLlm
import com.viralstudio.ai.ai.ModelStore
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.generator.MedicalKnowledge
import com.viralstudio.ai.generator.ScriptGenerator
import com.viralstudio.ai.generator.ScriptPrompts
import com.viralstudio.ai.generator.TextModel
import com.viralstudio.ai.generator.ScriptProvider
import com.viralstudio.ai.generator.QwenLocalScriptProvider
import com.viralstudio.ai.generator.RemoteModelException
import com.viralstudio.ai.narrative.NarrativeCatalog
import com.viralstudio.ai.render.ProjectAssets
import java.io.File

/**
 * Fase de guiones de un lote: carga la IA local UNA vez, escribe (o propone) las ideas y todos
 * los guiones, guarda cada proyecto compilado en disco y descarga el modelo. Después no queda
 * nada de la IA en memoria para la voz y el render.
 */
class FactoryScripts(
    private val context: Context,
    private val batch: FactoryBatch,
    private val save: () -> Unit,
    private val progress: (stage: Int, item: Int, detail: String) -> Unit,
    private val cancelled: () -> Boolean,
) {
    private val dir = File(context.filesDir, "factory/projects").apply { mkdirs() }
    private val auditDir = File(context.filesDir, "factory/audit").apply { mkdirs() }

    fun knowledge(): MedicalKnowledge = MedicalKnowledge.parse(context.assets.open("knowledge/medico.json").bufferedReader().use { it.readText() })

    private val library by lazy { ScriptEngines.library(context) }

    fun run() {
        batch.scriptPause = null
        val pending = batch.items.filter { it.status == BatchItem.PENDING }
        if (pending.isEmpty()) return
        if (batch.request.scriptProvider == ScriptProvider.GEMINI) { runRemote(pending); return }
        val modelFile = ModelStore(context).selected()
        if (modelFile == null) {
            pending.forEach { fail(it, "Interpretación de la idea", "No hay modelo de IA instalado. Instálalo en «Modelo de IA» (botón de la Fábrica).") }
            return
        }
        progress(1, pending.first().index, "Cargando la IA local (${modelFile.name})")
        val t0 = SystemClock.elapsedRealtime()
        // La memoria se mide durante la carga y la generación, no después de liberar el modelo.
        val mem = MemoryPeak(context)
        val llm = try {
            LocalLlm.load(modelFile.file, File(context.cacheDir, "llm").apply { mkdirs() },
                threads = ModelStore(context).threads(), conditions = { com.viralstudio.ai.ai.DeviceState.snapshot(context) })
        } catch (e: Throwable) {
            mem.close()
            pending.forEach { fail(it, "Interpretación de la idea", e.message ?: "No se pudo cargar el modelo") }
            return
        }
        batch.model = "${modelFile.name} (${modelFile.sizeMb} MB)"
        batch.modelLoadMs = SystemClock.elapsedRealtime() - t0
        batch.addLog("IA cargada en ${batch.modelLoadMs} ms · ${com.viralstudio.ai.ai.DeviceState.cpu()} · hilos: ${llm.threads ?: "los del motor"}")
        save()
        try {
            if (batch.request.autoIdeas) proposeIdeas(llm, pending)
            val provider = QwenLocalScriptProvider(llm, library)
            for (item in pending) {
                if (cancelled()) return
                if (item.status != BatchItem.PENDING) continue
                writeScript(provider, item)
                save()
            }
        } finally {
            // Todo lo generado ya está guardado en disco (save() tras cada guion) antes de liberar.
            llm.close()
            mem.close()
            batch.llmMemory = mem.summary()
            System.gc()
            batch.addLog("IA descargada de la memoria · memoria durante la IA: ${mem.summary()}")
            save()
        }
    }

    /**
     * Guiones con Gemini (en línea). No se carga la IA local. Si falta la autorización, la
     * conexión o se agota la cuota, el lote se PAUSA: los guiones ya escritos se conservan y los
     * que faltan quedan pendientes para continuar más tarde o con otro modelo que elijas.
     * NUNCA se cambia de modelo ni de proveedor solo.
     */
    private fun runRemote(pending: List<BatchItem>) {
        val provider = try { ScriptEngines.gemini(context) } catch (e: Exception) {
            pauseScripts(pending, e.message ?: "Gemini no está disponible")
            return
        }
        batch.model = provider.label
        batch.addLog("Guionista: ${provider.label} · cuota local usada hoy ${GeminiScriptSettings(context).used()}/${GeminiScriptSettings(context).dailyLimit}")
        save()
        try {
            // Narrativo con Gemini: cada guion propone su idea en su propia solicitud (sin solicitud aparte de ideas).
            if (batch.request.autoIdeas && batch.request.kind != "narrativo") com.viralstudio.ai.generator.UsageScope.with("lote ${batch.id}", "Ideas") { proposeIdeas(provider.model, pending) }
            else if (batch.request.autoIdeas) batch.ideasSource = "propuestas por ${provider.label} dentro de la solicitud de cada guion (sin solicitud aparte)"
            for (item in pending) {
                if (cancelled()) return
                if (item.status != BatchItem.PENDING) continue
                writeScript(provider, item)
                save()
            }
        } catch (e: RemoteModelException) {
            // Cuota, credencial o autorización: se conserva lo hecho y se pausa el resto.
            pauseScripts(pending.filter { it.status == BatchItem.PENDING }, e.message ?: "Error de Gemini")
        }
    }

    /** Los guiones que faltan quedan PENDIENTES (no en error): el lote se puede continuar. */
    private fun pauseScripts(items: List<BatchItem>, msg: String) {
        // Mensaje corto: la tarjeta de pausa ya explica que lo hecho se conserva y ofrece las alternativas.
        val text = msg
        items.forEach { it.error = text; it.failedStage = "Generación del guion" }
        batch.scriptPause = text
        batch.addLog("Guiones en pausa (${items.size} pendientes): $msg")
        save()
    }

    private fun proposeIdeas(model: TextModel, pending: List<BatchItem>) {
        val blank = pending.filter { it.idea.isBlank() }
        if (blank.isEmpty()) return
        val r = batch.request
        if (r.kind == "medico") {
            // En médico las ideas salen SOLO de temas con datos verificados (no se inventan).
            val temas = knowledge().temas
            blank.forEachIndexed { k, it -> it.idea = temas[(k + r.seed).mod(temas.size)].titulo }
            batch.ideasSource = "temas médicos verificados de la base de conocimiento"
            return
        }
        progress(1, blank.first().index, "La IA está proponiendo ${blank.size} ideas")
        val t0 = SystemClock.elapsedRealtime()
        var ideas = runCatching { ScriptGenerator.ideas(model, r.genre, blank.size, r.seed) }.getOrDefault(emptyList())
        if (ideas.size < blank.size) {
            ideas = ideas + runCatching { ScriptGenerator.ideas(model, r.genre, blank.size - ideas.size, r.seed + 101, avoid = ideas) }.getOrDefault(emptyList())
        }
        batch.ideasSource = "propuestas por ${model.label} en ${SystemClock.elapsedRealtime() - t0} ms" + (model.lastStats?.let { " · ${it.summary()}" } ?: "")
        batch.addLog("Ideas: ${ideas.joinToString(" | ")}")
        blank.forEachIndexed { k, it ->
            val idea = ideas.getOrNull(k)
            if (idea != null) it.idea = idea
            else fail(it, "Interpretación de la idea", "La IA no propuso suficientes ideas distintas; escribe una idea o reintenta.")
        }
    }

    private fun writeScript(provider: ScriptProvider, item: BatchItem) {
        val model = provider.model
        val r = batch.request
        val avoid = batch.items.filter { it.index != item.index && it.title.isNotBlank() }.map { it.title }
        val angle = ScriptPrompts.ANGLES[(item.index + r.seed).mod(ScriptPrompts.ANGLES.size)]
        val seed = r.seed * 7919 + item.index * 104729
        val id = "f${batch.id}-${item.index + 1}"
        progress(2, item.index, "Escribiendo el guion: ${item.idea.take(60)}")
        val t0 = SystemClock.elapsedRealtime()
        item.attempts++
        com.viralstudio.ai.generator.UsageScope.video = id
        com.viralstudio.ai.generator.UsageScope.stage = "Guion"
        item.error = null; item.failedStage = null
        try {
            val outcome = if (r.kind == "narrativo") {
                val others = batch.items.filter { it.index != item.index }
                ScriptGenerator.narrative(provider, item.idea, r.genre, r.seconds, id, r.voice, seed, avoid,
                    recent = others.mapNotNull { com.viralstudio.ai.narrative.story.StoryFormat.of(it.format) },
                    recentHooks = others.mapNotNull { com.viralstudio.ai.narrative.story.HookType.of(it.hook) },
                    recentStructures = others.map { it.structure }.filter { it.isNotBlank() })
            } else {
                ScriptGenerator.medical(model, item.idea, knowledge(), ProjectAssets(context).library, r.seconds, id, seed, avoid, angle, library)
            }
            item.provider = provider.label
            outcome.audit.inventedIdea?.let { if (item.idea.isBlank()) item.idea = it }
            item.timings = item.timings + ("guion" to SystemClock.elapsedRealtime() - t0)
            val calls = outcome.audit.calls
            item.llm = "${calls.size} llamadas · entrada ${calls.sumOf { it.stats?.prefillTokens ?: 0 }} tokens · generados ${calls.sumOf { it.stats?.decodeTokens ?: 0 }} tokens · " +
                (calls.mapNotNull { it.stats?.decodeTokensPerSecond }.takeIf { it.isNotEmpty() }?.let { "%.1f tok/s de media".format(it.average()) } ?: "sin métricas del motor")
            item.auditPath = File(auditDir, "$id.txt").apply { writeText(outcome.audit.text()) }.absolutePath
            item.script = outcome.script.take(6000)
            item.warnings = outcome.warnings
            progress(3, item.index, "Dividiendo en escenas y eligiendo recursos")
            val file = File(dir, "$id.json")
            when (outcome) {
                is ScriptGenerator.Narrative -> outcome.project?.let { p ->
                    file.writeText(NarrativeCatalog.encode(p)); item.title = p.title
                    item.format = p.story?.format ?: ""; item.hook = p.story?.hook ?: ""
                    progress(5, item.index, "${p.scenes.size} escenas, ${p.cast.size} personajes")
                }
                is ScriptGenerator.Medical -> outcome.project?.let { p ->
                    file.writeText(ProjectJson.encodeToString(VideoProject.serializer(), p)); item.title = p.title
                    progress(5, item.index, "${p.scenes.size} escenas 3D")
                }
            }
            item.structure = outcome.audit.skill.firstOrNull()?.substringAfter("estructura «", "")?.substringBefore("»").orEmpty()
            val claims = outcome.audit.claims
            if (file.isFile && claims?.blocked == true) {
                // Un aviso no basta: con afirmaciones sin respaldo NO se exporta automáticamente.
                item.projectPath = file.absolutePath
                item.status = BatchItem.REVIEW
                item.claims = claims.lines().filter { "SIN RESPALDO" in it }
                item.failedStage = "Verificación de datos"
                item.error = "${claims.unsupported.size} afirmaciones sin respaldo verificado: no se exporta automáticamente. Revísalas y apruébalo manualmente o descártalo."
                batch.addLog("Video ${item.index + 1}: guion «${item.title}» en revisión (${claims.unsupported.size} afirmaciones sin respaldo)")
            } else if (file.isFile) {
                item.projectPath = file.absolutePath
                item.status = BatchItem.SCRIPTED
                batch.addLog("Video ${item.index + 1}: guion listo «${item.title}» (${item.warnings.size} avisos)")
            } else {
                fail(item, "Generación del guion", "No se obtuvo un guion válido: ${outcome.errors.take(4).joinToString("; ")}. " +
                    "La auditoría completa (prompts y respuestas del modelo) está en «Copiar diagnóstico completo».")
            }
        } catch (e: RemoteModelException) {
            // Cuota, red, credencial o autorización → pausa del lote (se reanuda sin perder nada);
            // un error del propio guion → este video falla y el lote sigue.
            if (e.kind == RemoteModelException.Kind.ERROR) fail(item, "Generación del guion", e.message ?: "Error de Gemini")
            else throw e
        } catch (e: Throwable) {
            fail(item, "Generación del guion", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(item: BatchItem, stage: String, msg: String) {
        item.status = BatchItem.ERROR
        item.failedStage = stage
        item.error = msg
        batch.addLog("Video ${item.index + 1}: error en $stage: $msg")
    }
}
