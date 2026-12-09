package com.viralstudio.ai.factory

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import com.viralstudio.ai.BuildConfig
import com.viralstudio.ai.ai.ModelStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mediciones del sistema y texto de diagnóstico para copiar y enviar tras las pruebas físicas. */
object Diagnostics {

    fun memory(context: Context): String {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val native = Debug.getNativeHeapAllocatedSize() / (1024 * 1024)
        val rt = Runtime.getRuntime()
        val java = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        return "app: Java $java MB + nativa $native MB · sistema libre ${mi.availMem / (1024 * 1024)} de ${mi.totalMem / (1024 * 1024)} MB" +
            if (mi.lowMemory) " · ¡memoria baja!" else ""
    }

    fun thermal(context: Context): String {
        val pm = context.getSystemService(PowerManager::class.java)
        return thermalName(pm.currentThermalStatus)
    }

    fun thermalName(s: Int) = when (s) {
        PowerManager.THERMAL_STATUS_NONE -> "normal"
        PowerManager.THERMAL_STATUS_LIGHT -> "templado"
        PowerManager.THERMAL_STATUS_MODERATE -> "caliente (moderado)"
        PowerManager.THERMAL_STATUS_SEVERE -> "muy caliente (severo)"
        PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "emergencia"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "apagado inminente"
        else -> "desconocido ($s)"
    }

    private fun ms(v: Long?) = v?.let { "%.1f s".format(it / 1000.0) } ?: "—"

    fun report(context: Context, batch: FactoryBatch?, extra: List<String> = emptyList()): String = buildString {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        appendLine("=== Diagnóstico Viral Studio AI ===")
        appendLine("Fecha: ${fmt.format(Date())}")
        appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
        appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
        if (Build.VERSION.SDK_INT >= 31) appendLine("SoC: ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("Memoria: ${memory(context)}")
        appendLine("Estado térmico: ${thermal(context)}")
        appendLine("Almacenamiento libre (interno): ${context.filesDir.usableSpace / (1024 * 1024)} MB")
        val store = ModelStore(context)
        val sel = store.selected()
        appendLine("Modelo IA: ${sel?.let { "${it.name} (${it.sizeMb} MB)" } ?: "no instalado"} · modelos importados: ${store.list().size}")
        store.lastBenchmark()?.let { appendLine("Última prueba del modelo: $it") }
        extra.forEach { appendLine(it) }
        if (batch == null) { appendLine("Sin lotes registrados."); return@buildString }
        appendLine()
        appendLine("--- Lote ${batch.id} (${fmt.format(Date(batch.createdAt))}) ---")
        val r = batch.request
        appendLine("Tipo ${r.kind} · ${r.count} video(s) · ${r.seconds} s · género ${r.genre} · calidad ${r.quality} · subtítulos ${r.subtitleStyle} y=${r.subtitleY}")
        appendLine("Voz: motor ${r.voice.engine} · ${r.voice.name ?: "predeterminada"} · estilo ${r.voice.style ?: "automático"} · ${r.voice.locale} · tono ${r.voice.pitch} · ritmo ${r.voice.rate} · expresividad ${r.voice.expressiveness} · música ${r.music}")
        appendLine("Ideas: ${if (r.autoIdeas) "automáticas (${batch.ideasSource})" else "escritas por el usuario"}")
        appendLine("Modelo usado: ${batch.model ?: "—"} · carga ${ms(batch.modelLoadMs)}")
        batch.llmMemory?.let { appendLine("Memoria durante la IA: $it") }
        appendLine("Resultado: ${batch.done} hechos · ${batch.failed} con error · ${batch.items.size - batch.done - batch.failed} pendientes · terminado=${batch.finished}")
        for (it in batch.items) {
            appendLine()
            appendLine("[Video ${it.index + 1}] ${it.status} · «${it.title.ifBlank { it.idea }}»")
            if (it.idea.isNotBlank()) appendLine("  Idea: ${it.idea}")
            it.llm?.let { l -> appendLine("  IA: $l") }
            if (it.timings.isNotEmpty()) appendLine("  Tiempos: " + it.timings.entries.joinToString(" · ") { (k, v) -> "$k ${ms(v)}" })
            it.outputName?.let { n -> appendLine("  Archivo: $n") }
            it.notes.forEach { n -> appendLine("  Nota: $n") }
            if (it.voiceReport.isNotBlank()) it.voiceReport.lines().filter { l -> l.isNotBlank() }.forEach { l -> appendLine("  Voz: $l") }
            if (it.warnings.isNotEmpty()) appendLine("  Avisos del compilador (${it.warnings.size}): " + it.warnings.take(8).joinToString(" | "))
            it.error?.let { e -> appendLine("  ERROR en «${it.failedStage ?: "?"}»: $e") }
        }
        // Auditoría completa de la IA por video (prompt, respuesta original, tokens, analizador…)
        for (it in batch.items) {
            val f = it.auditPath?.let(::File)?.takeIf { f -> f.isFile } ?: continue
            appendLine()
            appendLine("##### Video ${it.index + 1} #####")
            append(f.readText().take(24_000))
        }
        if (batch.log.isNotEmpty()) {
            appendLine()
            appendLine("--- Registro ---")
            batch.log.takeLast(80).forEach { appendLine(it) }
        }
    }

    /** Último lote guardado (para el diagnóstico aunque la app se haya reiniciado). */
    fun lastBatch(context: Context): FactoryBatch? = File(context.filesDir, "factory/batch.json").takeIf { it.isFile }?.let { FactoryBatch.load(it) }
}
