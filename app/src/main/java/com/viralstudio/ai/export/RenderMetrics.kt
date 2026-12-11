package com.viralstudio.ai.export

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.SystemClock

/**
 * Métricas MEDIDAS de una exportación en el teléfono (no estimaciones):
 * fotogramas renderizados por segundo de reloj, tiempo total, memoria pico (Java, nativa y,
 * si el sistema la expone, gráfica) y temperatura de la batería al empezar y al terminar.
 *
 * Exportar a 30 fps significa que el MP4 tiene 30 fotogramas por segundo de video; el render
 * puede ir más rápido o más lento que eso. Aquí se mide la velocidad real del render.
 */
class RenderMetrics(private val context: Context) {
    private val t0 = SystemClock.elapsedRealtime()
    private var lastSample = 0L
    val batteryStartC: Float? = batteryTemperature(context)
    var peakJavaMb = 0L; private set
    var peakNativeMb = 0L; private set
    var peakPssMb = 0L; private set
    var peakGraphicsMb: Long? = null; private set

    /** Muestra la memoria como mucho una vez por segundo (Debug.getMemoryInfo cuesta ~ms). */
    fun sample(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastSample < 1000) return
        lastSample = now
        val rt = Runtime.getRuntime()
        peakJavaMb = maxOf(peakJavaMb, (rt.totalMemory() - rt.freeMemory()) / MB)
        peakNativeMb = maxOf(peakNativeMb, Debug.getNativeHeapAllocatedSize() / MB)
        val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        peakPssMb = maxOf(peakPssMb, mi.totalPss / 1024L)
        mi.getMemoryStat("summary.graphics")?.toLongOrNull()?.let { g -> peakGraphicsMb = maxOf(peakGraphicsMb ?: 0L, g / 1024L) }
    }

    fun report(frames: Int, renderMs: Long, videoSeconds: Float, maxThermal: Int): List<String> {
        sample(force = true)
        val totalMs = SystemClock.elapsedRealtime() - t0
        val end = batteryTemperature(context)
        val fps = frames * 1000f / renderMs.coerceAtLeast(1)
        return listOf(
            "Render medido: %d fotogramas en %.1f s = %.1f fotogramas/s (%.2f× tiempo real para %.1f s de video)".format(
                frames, renderMs / 1000f, fps, fps / 30f, videoSeconds),
            "Tiempo total de exportación (render + audio + QC + guardado): %.1f s".format(totalMs / 1000f),
            "Memoria pico: Java %d MB · nativa %d MB · PSS total %d MB%s".format(
                peakJavaMb, peakNativeMb, peakPssMb, peakGraphicsMb?.let { " · gráfica %d MB".format(it) } ?: " · gráfica no expuesta por el sistema"),
            "Temperatura de batería: %s → %s · estado térmico máximo: %s".format(
                batteryStartC?.let { "%.1f °C".format(it) } ?: "n/d", end?.let { "%.1f °C".format(it) } ?: "n/d",
                com.viralstudio.ai.factory.Diagnostics.thermalName(maxThermal)),
        )
    }

    companion object {
        private const val MB = 1024L * 1024L
        fun batteryTemperature(context: Context): Float? {
            val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            return if (t == Int.MIN_VALUE) null else t / 10f
        }
    }
}
