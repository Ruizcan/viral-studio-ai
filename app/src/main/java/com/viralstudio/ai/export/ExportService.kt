package com.viralstudio.ai.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.viralstudio.ai.MainActivity
import com.viralstudio.ai.R
import com.viralstudio.ai.audio.Pcm
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import com.viralstudio.ai.production.Producer
import com.viralstudio.ai.production.ProductionOrder
import com.viralstudio.ai.render.ProjectAssets
import com.viralstudio.ai.skills.SkillParams
import com.viralstudio.ai.skills.SkillRegistry
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Servicio en primer plano que genera y exporta los videos. Funciona con la pantalla
 * apagada (wake lock parcial) y sin conexión: todo el proceso ocurre en el teléfono.
 * En Android 15 usa el tipo `mediaProcessing`, creado para transcodificación/render.
 */
class ExportService : Service() {

    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            ExportController.requestCancel()
            return START_NOT_STICKY
        }
        // Toda llamada a startForegroundService() exige startForeground() en < 5 s, incluso si
        // la petición se descarta; si no, Android lanza ForegroundServiceDidNotStartInTimeException.
        createChannel()
        enterForeground(buildNotification(getString(R.string.export_preparing), 0, 0))

        if (worker?.isAlive == true) return START_NOT_STICKY // ya hay una exportación en curso
        val skillId = intent?.getStringExtra(EXTRA_SKILL)
        val paramsJson = intent?.getStringExtra(EXTRA_PARAMS)
        val projectPath = intent?.getStringExtra(EXTRA_PROJECT_FILE)
        val orderPath = intent?.getStringExtra(EXTRA_ORDER_FILE)
        val factoryPath = intent?.getStringExtra(EXTRA_FACTORY_FILE)
        if (factoryPath != null) {
            ExportController.resetCancel()
            worker = Thread({ runFactory(File(factoryPath)) }, "viral-factory").also { it.start() }
            return START_NOT_STICKY
        }
        if (orderPath == null && projectPath == null && (skillId == null || paramsJson == null)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent.getIntExtra(EXTRA_COUNT, 1).coerceIn(1, MAX_BATCH)

        ExportController.resetCancel()
        ExportController.update(ExportState.Running(1, count, 0, 0, 0f))
        val quality = intent.getStringExtra(EXTRA_QUALITY)
        val order = orderPath?.let {
            runCatching { ProductionOrder.json.decodeFromString(ProductionOrder.serializer(), File(it).readText()) }
                .getOrElse { e ->
                    ExportController.update(ExportState.Failed("Pedido de producción ilegible: ${e.message}", emptyList()))
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
                    return START_NOT_STICKY
                }
        }
        worker = Thread({
            if (order != null) runExport(order.items.size.coerceAtMost(ProductionOrder.MAX_ITEMS)) { i, phase -> orderJob(order, i, phase) }
            else if (projectPath != null) runExport(count) { i, _ -> projectJob(File(projectPath), quality, i, intent.getStringExtra(EXTRA_AUDIO_FILE)) }
            else runExport(count) { i, _ -> skillJob(skillId!!, paramsJson!!, i) }
        }, "viral-export").also { it.start() }
        return START_NOT_STICKY
    }

    private fun enterForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 35) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(NOTIFICATION_ID, notification, type)
    }

    /**
     * Android 15 limita los servicios `mediaProcessing`/`dataSync` a 6 h por día. Si se agota,
     * el sistema llama aquí y el servicio debe detenerse en segundos: se cancela el render.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Tiempo máximo de servicio en primer plano agotado; cancelando exportación")
        ExportController.requestCancel()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    /** Un video del lote: qué renderizar y con qué nombre guardarlo. */
    private class Job(val source: FrameSource, val name: String, val audio: Pcm? = null, val notes: List<String> = emptyList())

    /** Un video del pedido de producción: narración + tiempos + audio antes del render. */
    private fun orderJob(order: ProductionOrder, i: Int, phase: (String) -> Unit): Job {
        val p = Producer(this, File(cacheDir, "produce")).prepare(order, order.items[i], i, phase)
        return Job(p.source, "${p.name}_${stamp()}.mp4", p.audio, p.notes)
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun skillJob(skillId: String, paramsJson: String, i: Int): Job {
        val skill = SkillRegistry.byId(skillId) ?: throw ExportException("Skill desconocida: $skillId")
        val base = Json.decodeFromString(SkillParams.serializer(), paramsJson)
        // Automatización por lotes: cada video usa una semilla distinta ⇒ variación determinista.
        val params = base.copy(seed = base.seed + i)
        return Job(Scene3DSource(skill.build(params)), "ViralStudio_${skill.id}_${stamp()}_s${params.seed}.mp4")
    }

    private fun projectJob(file: File, quality: String?, i: Int, audioPath: String? = null): Job {
        val pa = ProjectAssets(this)
        val loaded = ProjectJson.decodeFromString(VideoProject.serializer(), file.readText())
        val project = loaded.copy(seed = loaded.seed + i, quality = quality ?: loaded.quality)
        val evaluator = try {
            ProjectEvaluator(project, pa.library, pa.models)
        } catch (e: IllegalArgumentException) {
            throw ExportException(e.message ?: "Proyecto inválido", e)
        }
        val id = project.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        // Narración de una composición: se mezcla tal cual (el video ya está sincronizado con ella).
        val narration = audioPath?.let { path ->
            runCatching { Pcm.readWav(File(path)) }.getOrElse { throw ExportException("No se pudo leer la narración: ${it.message}", it) }
        }
        // Diseño sonoro de la composición (música, ambiente y efectos sintetizados) mezclado con la voz.
        val soundPlan = project.meta["sonido"]?.let { runCatching { ProjectJson.decodeFromString(com.viralstudio.ai.engine.compose.SoundPlan.serializer(), it) }.getOrNull() }
        val audio = if (soundPlan != null) com.viralstudio.ai.engine.compose.CompositionMixer.mix(soundPlan, narration) else narration
        val notes = buildList {
            if (narration != null) {
                val v = evaluator.timeline.durationInFrames / evaluator.timeline.fps.toFloat()
                add("Narración: %s (%.2f s; video %.2f s)".format(File(audioPath).name, narration.seconds, v))
                if (kotlin.math.abs(narration.seconds - v) > 0.5f) add("Aviso: la narración y el video difieren en %.1f s".format(narration.seconds - v))
            }
            soundPlan?.let { sp ->
                add("Sonido: música ${sp.music}" + (sp.ambience?.let { ", ambiente $it" } ?: "") + ", ${sp.cues.size} efectos sincronizados con la acción")
            }
            project.meta["tiempos"]?.let { add("Tiempos de frase: $it") }
            project.meta["subtitulos"]?.let { add("Subtítulos: $it") }
        }
        return Job(ProjectSource(evaluator, pa), "ViralStudio_${id}_${stamp()}_s${project.seed}.mp4", audio, notes)
    }

    private fun runExport(count: Int, job: (Int, (String) -> Unit) -> Job) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:export")
        wakeLock.acquire(2 * 60 * 60 * 1000L)
        val done = mutableListOf<ExportedVideo>()
        try {
            val exporter = VideoExporter(assets)
            for (i in 0 until count) {
                if (ExportController.cancelRequested) throw CancellationException()
                checkStorage()
                val j = job(i) { ph ->
                    ExportController.update(ExportState.Running(i + 1, count, 0, 0, 0f, ph))
                    notify("${i + 1}/$count · $ph", 0, 0)
                }
                val video = renderOne(exporter, pm, j, { ExportController.cancelRequested }) { f, total, fps ->
                    ExportController.update(ExportState.Running(i + 1, count, f, total, fps, if (f < total) "Renderizando" else "Añadiendo audio AAC"))
                    val videoNo: Int = i + 1; val videoCount: Int = count; val frameNo: Int = f; val frameTotal: Int = total
                    notify(getString(R.string.export_progress, videoNo, videoCount, frameNo, frameTotal), f, total)
                }
                done += video
                val name = video.displayName; val stats = video.stats
                Log.i(TAG, "Exportado $name: $stats · ${stats.timings.summary(stats.framesRendered)}")
            }
            ExportController.update(ExportState.Finished(done.toList()))
            notifyFinal(getString(R.string.export_done, done.size))
        } catch (e: CancellationException) {
            ExportController.update(ExportState.Cancelled(done.toList()))
            notifyFinal(getString(R.string.export_cancelled))
        } catch (e: Throwable) {
            Log.e(TAG, "Fallo en exportación", e)
            val msg = e.message ?: e.javaClass.simpleName
            ExportController.update(ExportState.Failed(msg, done.toList()))
            notifyFinal(getString(R.string.export_failed, msg))
        } finally {
            File(cacheDir, "export").listFiles()?.forEach { it.delete() }
            if (wakeLock.isHeld) wakeLock.release()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun total(s: ExportStats) = s.framesRendered

    /** Tiempos de un video renderizado (para el diagnóstico). */
    class RenderTimes(var renderMs: Long = 0, var audioMs: Long = 0, var saveMs: Long = 0)

    /** Render + audio AAC + copia a la galería de un video. [onFrame] recibe (frame, total, fps). */
    private fun renderOne(
        exporter: VideoExporter, pm: PowerManager, j: Job, cancelled: () -> Boolean,
        times: RenderTimes = RenderTimes(), stage: (Int) -> Unit = {}, onFrame: (Int, Int, Float) -> Unit,
    ): ExportedVideo {
        val tmp = File(cacheDir, "export/render_${System.currentTimeMillis()}.mp4").apply { parentFile?.mkdirs() }
        var lastUi = 0L
        val metrics = RenderMetrics(this)
        val t0 = SystemClock.elapsedRealtime()
        stage(8)
        val stats = exporter.export(source = j.source, output = tmp, isCancelled = cancelled, thermalStatus = { pm.currentThermalStatus }) { f, total ->
            metrics.sample()
            val now = SystemClock.elapsedRealtime()
            if (now - lastUi > 250 || f == total) {
                lastUi = now
                onFrame(f, total, f * 1000f / (now - t0).coerceAtLeast(1))
            }
        }
        times.renderMs = SystemClock.elapsedRealtime() - t0
        var finalFile = stats.file
        var audioCheck: AudioCheck? = null
        if (j.audio != null) {
            stage(9)
            val ta = SystemClock.elapsedRealtime()
            val withAudio = File(cacheDir, "export/av_${System.currentTimeMillis()}.mp4")
            audioCheck = AudioMux.mux(stats.file, j.audio, withAudio)
            finalFile = withAudio
            times.audioMs = SystemClock.elapsedRealtime() - ta
        }
        // QC sobre el archivo real antes de copiarlo a la galería.
        val qc = runCatching { VideoQc.analyze(finalFile, (j.source as? ProjectSource)?.evaluator) }.getOrElse { listOf("QC no disponible: ${it.message}") }
        qc.forEach { Log.i(TAG, it) }
        stage(10)
        val ts = SystemClock.elapsedRealtime()
        val uri = GallerySaver.saveVideo(this, finalFile, j.name)
        times.saveMs = SystemClock.elapsedRealtime() - ts
        tmp.delete(); if (finalFile != stats.file) finalFile.delete()
        val measured = metrics.report(stats.framesRendered, times.renderMs, stats.framesRendered / 30f, stats.timings.maxThermalStatus)
        measured.forEach { Log.i(TAG, it) }
        return ExportedVideo(uri, j.name, stats, audioCheck, j.notes + measured + qc)
    }

    // ------------------------------------------------------------------ Fábrica

    /**
     * Lote de la Fábrica: (1) guiones con la IA local, que se descarga al terminar; (2) por cada
     * video: voz → subtítulos → render → audio → MP4. El lote se guarda tras cada paso; un video
     * que falla queda marcado con su error y el lote sigue con el siguiente.
     */
    private fun runFactory(file: File) {
        val batch = com.viralstudio.ai.factory.FactoryBatch.load(file)
        if (batch == null) {
            ExportController.update(ExportState.Failed("No se pudo leer el lote de la Fábrica", emptyList()))
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:factory")
        wakeLock.acquire(6 * 60 * 60 * 1000L)
        val started = SystemClock.elapsedRealtime()
        val doneVideos = mutableListOf<ExportedVideo>()
        val videoMs = ArrayList<Long>()
        var scriptMs: Long? = null
        val count = batch.items.size
        var modelStatus = if (batch.items.any { it.status == com.viralstudio.ai.factory.BatchItem.PENDING }) "pendiente de cargar" else "no necesario (guiones ya escritos)"
        var lastMem = ""; var lastMemAt = 0L
        var stage = 0; var item = 0; var detail = "Preparando"; var frame = 0; var total = 0; var fps = 0f
        fun save() = batch.save(file)
        fun publish(running: Boolean = true, finished: String? = null) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastMemAt > 2000 || !running) { lastMem = com.viralstudio.ai.factory.Diagnostics.memory(this); lastMemAt = now }
            val scriptsLeft = batch.items.count { it.status == com.viralstudio.ai.factory.BatchItem.PENDING }
            val toRender = batch.items.count { it.status == com.viralstudio.ai.factory.BatchItem.SCRIPTED }
            // Peso: guion 15 %, voz 15 %, render+audio+MP4 70 %.
            val finishedWork = batch.items.sumOf { when (it.status) {
                com.viralstudio.ai.factory.BatchItem.DONE, com.viralstudio.ai.factory.BatchItem.ERROR -> 1.0
                com.viralstudio.ai.factory.BatchItem.SCRIPTED -> 0.15
                else -> 0.0 } }
            val currentExtra = if (stage >= 8 && total > 0) 0.15 + 0.7 * frame / total else if (stage in 6..7) 0.15 else 0.0
            val overall = ((finishedWork + currentExtra) / count).toFloat().coerceIn(0f, 1f)
            val eta = com.viralstudio.ai.factory.FactoryController.eta(videoMs, toRender, total - frame, fps, scriptsLeft, scriptMs)
            com.viralstudio.ai.factory.FactoryController.update(com.viralstudio.ai.factory.FactoryProgress(
                batch.id, running, item + 1, count, stage, detail, overall, now - started, if (running) eta else 0L, modelStatus, lastMem,
                com.viralstudio.ai.factory.Diagnostics.thermalName(pm.currentThermalStatus), fps, frame, total,
                batch.done, batch.failed, batch.items.filter { it.error != null }.map { "Video ${it.index + 1} (${it.failedStage}): ${it.error}" }, finished,
            ))
            ExportController.update(if (running) ExportState.Running(item + 1, count, frame, total, fps, detail) else ExportState.Finished(doneVideos.toList()))
            if (running) notify("${item + 1}/$count · ${com.viralstudio.ai.factory.FactoryStages.ALL.getOrNull(stage - 1) ?: detail}", frame, total)
        }
        try {
            batch.addLog("Inicio del lote (${batch.done}/$count ya hechos)")
            save(); publish()
            // 1) Guiones (IA local en memoria sólo durante esta fase)
            val t0 = SystemClock.elapsedRealtime()
            val scripts = com.viralstudio.ai.factory.FactoryScripts(this, batch, ::save, { st, i, d ->
                stage = st; item = i; detail = d
                if (st == 1 && d.startsWith("Cargando")) modelStatus = "cargando…"
                else if (st >= 1) modelStatus = "en uso: ${batch.model ?: "cargando"}"
                publish()
            }, { ExportController.cancelRequested })
            val pendingScripts = batch.items.count { it.status == com.viralstudio.ai.factory.BatchItem.PENDING }
            scripts.run()
            if (pendingScripts > 0) {
                scriptMs = (SystemClock.elapsedRealtime() - t0) / pendingScripts
                modelStatus = "descargado de la memoria" + (batch.modelLoadMs?.let { " (carga ${it / 1000} s)" } ?: "")
            }
            if (ExportController.cancelRequested) throw CancellationException()
            // 2) Voz, subtítulos, render, audio y MP4: un video cada vez
            val r = batch.request
            val order = ProductionOrder(
                items = batch.items.map { com.viralstudio.ai.production.OrderItem(r.kind, it.projectPath ?: "", it.title) },
                voice = r.voice, withVoice = true, music = r.music, quality = r.quality,
                subtitleStyle = r.subtitleStyle, subtitleY = r.subtitleY,
            )
            val exporter = VideoExporter(assets)
            var voicePaused: String? = null
            for (it in batch.items) {
                if (it.status != com.viralstudio.ai.factory.BatchItem.SCRIPTED) continue
                if (ExportController.cancelRequested) throw CancellationException()
                item = it.index; frame = 0; total = 0; fps = 0f
                val tv = SystemClock.elapsedRealtime()
                var failedStage = "Generación de narración"
                try {
                    coolDown(pm) { d -> stage = 0; detail = d; publish() }
                    checkStorage()
                    stage = 6; detail = "Narrando"; publish()
                    com.viralstudio.ai.generator.UsageScope.video = it.projectPath?.let { p -> File(p).nameWithoutExtension } ?: "video ${it.index + 1}"
                    com.viralstudio.ai.generator.UsageScope.stage = "Voz"
                    val prepared = Producer(this, File(cacheDir, "produce")).prepare(order, order.items[it.index], it.index) { ph -> detail = ph; publish() }
                    failedStage = "Sincronización de subtítulos"
                    stage = 7; detail = "Subtítulos sincronizados con la voz"; publish()
                    val times = RenderTimes()
                    val safe = it.title.ifBlank { "video" }.replace(Regex("[^A-Za-z0-9áéíóúñÁÉÍÓÚÑ ]"), "").trim().replace(' ', '_').take(40)
                    val job = Job(prepared.source, "ViralStudio_${safe}_${stamp()}.mp4", prepared.audio, prepared.notes)
                    failedStage = "Renderizado"
                    val video = renderOne(exporter, pm, job, { ExportController.cancelRequested }, times, { st ->
                        stage = st; failedStage = com.viralstudio.ai.factory.FactoryStages.ALL[st - 1]
                        detail = failedStage; publish()
                    }) { f, tot, v -> frame = f; total = tot; fps = v; detail = "Frame $f de $tot"; publish() }
                    doneVideos += video
                    it.status = com.viralstudio.ai.factory.BatchItem.DONE
                    it.error = null; it.failedStage = null
                    it.outputUri = video.uri.toString(); it.outputName = video.displayName
                    it.voiceReport = prepared.voiceReport
                    it.notes = prepared.notes + listOfNotNull(video.audio?.let { a -> "Audio AAC verificado: %.1f s (video %.1f s)".format(a.audioSeconds, a.videoSeconds) })
                    it.timings = it.timings + mapOf("voz" to prepared.ttsMs, "render" to times.renderMs, "audio" to times.audioMs, "guardado" to times.saveMs,
                        "total_video" to SystemClock.elapsedRealtime() - tv)
                    it.notes = it.notes + "Render: ${video.stats.framesRendered} frames · %.1f fps · %s · %d MB · %s".format(
                        video.stats.framesRendered * 1000f / times.renderMs.coerceAtLeast(1), video.stats.encoderName, video.stats.sizeBytes / (1024 * 1024),
                        video.stats.timings.summary(video.stats.framesRendered)) + " · voz %.1f s de audio".format(prepared.speechSeconds)
                    videoMs += SystemClock.elapsedRealtime() - tv
                    batch.addLog("Video ${it.index + 1}: listo ${video.displayName}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: com.viralstudio.ai.voice.VoiceException) {
                    // Cuota agotada, sin conexión o sin autorización: el guion y las escenas se
                    // conservan y el video queda pendiente de voz; el lote se pausa (no se cambia
                    // a otra voz ni a un servicio de pago). Lo ya narrado queda en la caché.
                    val pause = e.kind in setOf(com.viralstudio.ai.voice.VoiceException.Kind.QUOTA,
                        com.viralstudio.ai.voice.VoiceException.Kind.NETWORK, com.viralstudio.ai.voice.VoiceException.Kind.CONSENT)
                    it.failedStage = failedStage
                    it.error = e.message ?: "Error de voz"
                    if (pause) {
                        batch.addLog("Video ${it.index + 1}: voz en pausa: ${it.error}")
                        voicePaused = it.error
                        save()
                        break
                    }
                    it.status = com.viralstudio.ai.factory.BatchItem.ERROR
                    batch.addLog("Video ${it.index + 1}: error en $failedStage: ${it.error}")
                } catch (e: Throwable) {
                    Log.e(TAG, "Fallo en el video ${it.index + 1}", e)
                    it.status = com.viralstudio.ai.factory.BatchItem.ERROR
                    it.failedStage = failedStage
                    it.error = e.message ?: e.javaClass.simpleName
                    batch.addLog("Video ${it.index + 1}: error en $failedStage: ${it.error}")
                } finally {
                    File(cacheDir, "export").listFiles()?.forEach { f -> f.delete() }
                    save()
                }
            }
            val scriptPaused = batch.scriptPause?.takeIf { batch.items.any { b -> b.status == com.viralstudio.ai.factory.BatchItem.PENDING } }
            batch.finished = voicePaused == null && scriptPaused == null
            save()
            stage = 0; detail = if (batch.finished) "Terminado" else "En pausa"
            val msg = if (voicePaused != null) "Lote en pausa: ${batch.done} video(s) listos. Voz: $voicePaused Los guiones, escenas y narraciones ya generadas se conservan: pulsa «Continuar» más tarde o elige otro modelo de voz."
            else if (scriptPaused != null) "Lote en pausa: ${batch.done} video(s) listos. Guion: $scriptPaused"
            else "Lote terminado: ${batch.done} video(s) listos" + if (batch.failed > 0) ", ${batch.failed} con error" else ""
            publish(running = false, finished = msg)
            notifyFinal(msg)
        } catch (e: CancellationException) {
            batch.addLog("Lote detenido por el usuario"); save()
            publish(running = false, finished = "Lote detenido. Puedes continuarlo: los videos terminados se conservan.")
            ExportController.update(ExportState.Cancelled(doneVideos.toList()))
            notifyFinal(getString(R.string.export_cancelled))
        } catch (e: Throwable) {
            Log.e(TAG, "Fallo en el lote", e)
            batch.addLog("Fallo del lote: ${e.message}"); runCatching { save() }
            publish(running = false, finished = "El lote se detuvo: ${e.message ?: e.javaClass.simpleName}. Puedes continuarlo.")
            ExportController.update(ExportState.Failed(e.message ?: e.javaClass.simpleName, doneVideos.toList()))
            notifyFinal(getString(R.string.export_failed, e.message ?: ""))
        } finally {
            File(cacheDir, "export").listFiles()?.forEach { it.delete() }
            if (wakeLock.isHeld) wakeLock.release()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    /** Entre videos: si el teléfono está muy caliente, espera (máx. 5 min) a que se enfríe. */
    private fun coolDown(pm: PowerManager, report: (String) -> Unit) {
        var waited = 0
        while (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE && waited < 300) {
            if (ExportController.cancelRequested) throw CancellationException()
            report("Enfriando el teléfono antes del siguiente video (${waited} s)")
            Thread.sleep(5000); waited += 5
        }
    }

    /** Comprueba espacio libre antes de cada video (render temporal + copia final). */
    private fun checkStorage() {
        val free = cacheDir.usableSpace
        if (free < MIN_FREE_BYTES) throw ExportException("Espacio insuficiente: quedan ${free / (1024 * 1024)} MB libres; se necesitan al menos ${MIN_FREE_BYTES / (1024 * 1024)} MB.")
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_export), NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun buildNotification(text: String, progress: Int, max: Int, ongoing: Boolean = true): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
        if (ongoing) {
            val cancel = PendingIntent.getService(
                this, 1, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE,
            )
            b.setProgress(max, progress, max == 0)
            b.addAction(0, getString(R.string.cancel), cancel)
        }
        return b.build()
    }

    private fun notify(text: String, progress: Int, max: Int) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text, progress, max))
    }

    private fun notifyFinal(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text, 0, 0, ongoing = false))
    }

    companion object {
        private const val TAG = "ExportService"
        const val CHANNEL_ID = "export"
        const val NOTIFICATION_ID = 42
        const val MAX_BATCH = 5
        const val ACTION_CANCEL = "com.viralstudio.ai.CANCEL_EXPORT"
        const val EXTRA_SKILL = "skill"
        const val EXTRA_PARAMS = "params"
        const val EXTRA_COUNT = "count"
        const val EXTRA_PROJECT_FILE = "project_file"
        const val EXTRA_ORDER_FILE = "order_file"
        const val EXTRA_FACTORY_FILE = "factory_file"
        private const val MIN_FREE_BYTES = 400L * 1024 * 1024
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_AUDIO_FILE = "audio_file"

        /** Inicia (o continúa) un lote de la Fábrica guardado en [batchFile]. */
        fun startFactory(context: Context, batchFile: File) {
            ContextCompat.startForegroundService(context, Intent(context, ExportService::class.java).putExtra(EXTRA_FACTORY_FILE, batchFile.absolutePath))
        }

        /** Inicia un pedido de producción (lote de hasta 10 videos). */
        fun startOrder(context: Context, orderFile: File) {
            val i = Intent(context, ExportService::class.java).putExtra(EXTRA_ORDER_FILE, orderFile.absolutePath)
            context.startForegroundService(i)
        }

        fun startProject(context: Context, projectFile: File, quality: String?, count: Int, audioFile: File? = null) {
            val i = Intent(context, ExportService::class.java)
                .putExtra(EXTRA_PROJECT_FILE, projectFile.absolutePath)
                .putExtra(EXTRA_COUNT, count)
            if (audioFile != null) i.putExtra(EXTRA_AUDIO_FILE, audioFile.absolutePath)
            if (quality != null) i.putExtra(EXTRA_QUALITY, quality)
            ContextCompat.startForegroundService(context, i)
        }

        fun start(context: Context, skillId: String, params: SkillParams, count: Int) {
            val i = Intent(context, ExportService::class.java)
                .putExtra(EXTRA_SKILL, skillId)
                .putExtra(EXTRA_PARAMS, Json.encodeToString(SkillParams.serializer(), params))
                .putExtra(EXTRA_COUNT, count)
            ContextCompat.startForegroundService(context, i)
        }
    }
}
