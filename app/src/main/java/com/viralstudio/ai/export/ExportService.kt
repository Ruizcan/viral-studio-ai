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
import com.viralstudio.ai.engine.project.ProjectEvaluator
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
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
        if (projectPath == null && (skillId == null || paramsJson == null)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent.getIntExtra(EXTRA_COUNT, 1).coerceIn(1, MAX_BATCH)

        ExportController.resetCancel()
        ExportController.update(ExportState.Running(1, count, 0, 0, 0f))
        val quality = intent.getStringExtra(EXTRA_QUALITY)
        worker = Thread({
            if (projectPath != null) runExport(count) { i -> projectJob(File(projectPath), quality, i) }
            else runExport(count) { i -> skillJob(skillId!!, paramsJson!!, i) }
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
    private class Job(val source: FrameSource, val name: String)

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun skillJob(skillId: String, paramsJson: String, i: Int): Job {
        val skill = SkillRegistry.byId(skillId) ?: throw ExportException("Skill desconocida: $skillId")
        val base = Json.decodeFromString(SkillParams.serializer(), paramsJson)
        // Automatización por lotes: cada video usa una semilla distinta ⇒ variación determinista.
        val params = base.copy(seed = base.seed + i)
        return Job(Scene3DSource(skill.build(params)), "ViralStudio_${skill.id}_${stamp()}_s${params.seed}.mp4")
    }

    private fun projectJob(file: File, quality: String?, i: Int): Job {
        val pa = ProjectAssets(this)
        val loaded = ProjectJson.decodeFromString(VideoProject.serializer(), file.readText())
        val project = loaded.copy(seed = loaded.seed + i, quality = quality ?: loaded.quality)
        val evaluator = try {
            ProjectEvaluator(project, pa.library, pa.models)
        } catch (e: IllegalArgumentException) {
            throw ExportException(e.message ?: "Proyecto inválido", e)
        }
        val id = project.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        return Job(ProjectSource(evaluator, pa), "ViralStudio_${id}_${stamp()}_s${project.seed}.mp4")
    }

    private fun runExport(count: Int, job: (Int) -> Job) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViralStudio:export")
        wakeLock.acquire(2 * 60 * 60 * 1000L)
        val done = mutableListOf<ExportedVideo>()
        try {
            val exporter = VideoExporter(assets)
            for (i in 0 until count) {
                val j = job(i)
                val tmp = File(cacheDir, "export/render_${System.currentTimeMillis()}.mp4")
                var lastUi = 0L
                val t0 = SystemClock.elapsedRealtime()
                val stats = exporter.export(
                    source = j.source,
                    output = tmp,
                    isCancelled = { ExportController.cancelRequested },
                    thermalStatus = { pm.currentThermalStatus },
                ) { f, total ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUi > 250 || f == total) {
                        lastUi = now
                        val fps = f * 1000f / (now - t0).coerceAtLeast(1)
                        ExportController.update(ExportState.Running(i + 1, count, f, total, fps))
                        notify(
                            getString(R.string.export_progress, i + 1, count, f, total),
                            f, total,
                        )
                    }
                }
                val name = j.name
                val uri = GallerySaver.saveVideo(this, stats.file, name)
                tmp.delete()
                done += ExportedVideo(uri, name, stats)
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
        const val EXTRA_QUALITY = "quality"

        /** Exporta un proyecto JSON v2 guardado en [projectFile] (almacenamiento interno). */
        fun startProject(context: Context, projectFile: File, quality: String?, count: Int) {
            val i = Intent(context, ExportService::class.java)
                .putExtra(EXTRA_PROJECT_FILE, projectFile.absolutePath)
                .putExtra(EXTRA_COUNT, count)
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
