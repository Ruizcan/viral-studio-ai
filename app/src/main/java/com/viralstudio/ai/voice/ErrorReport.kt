package com.viralstudio.ai.voice

/**
 * Informe COMPLETO de una excepción para el diagnóstico: clase original, mensaje, traza, cadena de
 * causas (incluida `ExceptionInInitializerError.getException()`) y excepciones suprimidas.
 * En la APK release las clases salen ofuscadas: se traducen con el mapping.txt de esa compilación (R8 retrace).
 */
object ErrorReport {
    /** Una línea: cada eslabón de la cadena de causas con su clase y mensaje. */
    fun short(t: Throwable): String = chain(t).joinToString(" ← ") { e -> e.javaClass.name + (e.message?.let { ": $it" } ?: "") }

    fun full(t: Throwable, maxFrames: Int = 40): String = buildString {
        val seen = HashSet<Throwable>()
        fun dump(e: Throwable, prefix: String, depth: Int) {
            if (!seen.add(e) || depth > 8) return
            appendLine("$prefix${e.javaClass.name}: ${e.message ?: "(sin mensaje)"}")
            e.stackTrace.take(maxFrames).forEach { appendLine("    at $it") }
            if (e.stackTrace.size > maxFrames) appendLine("    … ${e.stackTrace.size - maxFrames} marcos más")
            e.suppressed.forEach { dump(it, "Suprimida: ", depth + 1) }
            @Suppress("DEPRECATION")
            val init = (e as? ExceptionInInitializerError)?.exception
            if (init != null && init !== e.cause) dump(init, "Excepción en el inicializador estático: ", depth + 1)
            e.cause?.let { dump(it, "Causada por: ", depth + 1) }
        }
        dump(t, "", 0)
    }

    fun chain(t: Throwable): List<Throwable> {
        val out = ArrayList<Throwable>()
        var e: Throwable? = t
        while (e != null && e !in out && out.size < 10) {
            out += e
            @Suppress("DEPRECATION")
            e = e.cause ?: (e as? ExceptionInInitializerError)?.exception
        }
        return out
    }

    /** Fallos que dejan una clase o biblioteca inutilizable en ESTE proceso: hay que reiniciar la app. */
    fun isProcessFatal(t: Throwable): Boolean = chain(t).any { it is ExceptionInInitializerError || it is NoClassDefFoundError || it is UnsatisfiedLinkError }
}
