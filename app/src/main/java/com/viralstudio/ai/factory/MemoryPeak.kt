package com.viralstudio.ai.factory

import android.app.ActivityManager
import android.content.Context
import android.os.Debug

/**
 * Mide la memoria DURANTE una tarea (no sólo al final): muestrea cada [periodMs] la memoria
 * proporcional (PSS) del proceso — incluye la nativa del motor de IA — y la RAM libre del
 * sistema, y guarda el máximo y el mínimo.
 */
class MemoryPeak(context: Context, private val periodMs: Long = 400) : AutoCloseable {
    private val am = context.getSystemService(ActivityManager::class.java)
    @Volatile private var running = true
    @Volatile var peakPssMb = 0L; private set
    @Volatile var minFreeMb = Long.MAX_VALUE; private set
    @Volatile var totalMb = 0L; private set
    private val thread = Thread({
        val mi = ActivityManager.MemoryInfo()
        while (running) {
            sample(mi)
            try { Thread.sleep(periodMs) } catch (_: InterruptedException) { break }
        }
    }, "memoria-pico").apply { isDaemon = true; start() }

    private fun sample(mi: ActivityManager.MemoryInfo) {
        val pss = Debug.getPss() / 1024 // KB → MB
        if (pss > peakPssMb) peakPssMb = pss
        am.getMemoryInfo(mi)
        totalMb = mi.totalMem / (1024 * 1024)
        val free = mi.availMem / (1024 * 1024)
        if (free < minFreeMb) minFreeMb = free
    }

    fun summary(): String = "pico del proceso (PSS) $peakPssMb MB · mínimo de RAM libre del sistema " +
        (if (minFreeMb == Long.MAX_VALUE) "—" else "$minFreeMb MB") + " de $totalMb MB"

    override fun close() {
        running = false
        thread.interrupt()
        runCatching { thread.join(1000) }
        sample(ActivityManager.MemoryInfo())
    }
}
