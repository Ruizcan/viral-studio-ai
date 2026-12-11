package com.viralstudio.ai.ai

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import java.io.File

/**
 * Estado real del teléfono durante la IA local, para la auditoría: si la pantalla está
 * encendida, si la app está en primer plano, el estado térmico y el ahorro de batería. Con la
 * pantalla apagada o el teléfono caliente Android reduce la CPU y la generación se vuelve
 * mucho más lenta; esto permite ver la causa en vez de suponerla.
 */
object DeviceState {
    fun snapshot(context: Context): String {
        val pm = context.getSystemService(PowerManager::class.java)
        val info = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        val front = when {
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "app en primer plano"
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "servicio en primer plano"
            else -> "app en SEGUNDO PLANO"
        }
        val thermal = when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "leve"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERADO (CPU limitada)"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERO (CPU limitada)"
            else -> "CRÍTICO (CPU limitada)"
        }
        return (if (pm.isInteractive) "pantalla encendida" else "pantalla APAGADA") + " · $front · temperatura: $thermal" +
            (if (pm.isPowerSaveMode) " · AHORRO DE BATERÍA activo" else "")
    }

    /** Núcleos y su frecuencia máxima (p. ej. «6×2000 MHz + 2×2050 MHz»). */
    fun cpu(): String {
        val n = Runtime.getRuntime().availableProcessors()
        val freqs = (0 until n).mapNotNull { i ->
            runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000 }.getOrNull()
        }
        val groups = freqs.groupingBy { it }.eachCount().toSortedMap().entries.joinToString(" + ") { "${it.value}×${it.key} MHz" }
        return "$n núcleos" + if (groups.isNotEmpty()) " ($groups)" else ""
    }
}
