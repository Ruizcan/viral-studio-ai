package com.viralstudio.ai.generator

/**
 * Catálogo de los modelos de IA que la app puede usar, separado por tarea: el modelo del guion y
 * el de la voz se eligen por separado. Puro (sin Android): se prueba en la JVM.
 *
 * Comprobado en la documentación oficial (aistudio.google.com/docs/models y /docs/deprecations,
 * consultadas el 2026-12-10):
 *  - gemini-3.8-flash (estable, 2026-09-02) y gemini-3.5-flash-lite (estable, 2026-07-21):
 *    texto, `generateContent`, nivel gratuito «Free of charge».
 *  - gemini-3.8-flash-tts y gemini-3.8-flash-lite-tts (2026-09-22): voz, Interactions API
 *    (`v1beta`), nivel gratuito; entrada máx. 8192 tokens, salida 16 384 tokens (≈ 25 tokens
 *    por segundo de audio → ≈ 10 min por respuesta). No informan tiempos por palabra.
 *  - Retirados o a punto de retirarse (NO se usan): gemini-2.5-flash-preview-tts y
 *    gemini-2.5-pro-preview-tts (cierre 2026-12-18), gemini-3.1-flash-tts-preview (2026-12-18),
 *    gemini-2.5-flash y gemini-2.5-pro (cerrados el 2026-12-01). gemini-2.5-flash-lite sigue
 *    activo pero sólo para proyectos que ya lo usaban: no se ofrece.
 *
 * Los límites gratuitos por modelo (RPM / RPD) no se publican en la documentación: se ven en
 * AI Studio › Rate limit. Por eso la app no inventa cifras: aprende el estado de cada modelo
 * de las respuestas reales (429) y deja que el usuario anote su límite diario.
 */
object AiModels {
    enum class Task(val label: String) { SCRIPT("Guion"), VOICE("Voz") }

    data class Model(
        val id: String,
        val task: Task,
        val label: String,
        /** true = en línea (Gemini, gasta cuota); false = en el teléfono (sin cuota). */
        val remote: Boolean,
        val note: String,
    )

    const val QWEN = "qwen-local"
    const val CHATTERBOX = "chatterbox"

    val SCRIPT = listOf(
        Model("gemini-3.8-flash", Task.SCRIPT, "Gemini 3.8 Flash", true, "Más capaz; cuota gratuita menor que Flash-Lite."),
        Model("gemini-3.5-flash-lite", Task.SCRIPT, "Gemini 3.5 Flash-Lite", true, "Rápido; suele tener la cuota gratuita diaria más alta."),
        Model(QWEN, Task.SCRIPT, "Qwen local", false, "En el teléfono, sin Internet ni cuota."),
    )
    val VOICE = listOf(
        Model("gemini-3.8-flash-tts", Task.VOICE, "Gemini 3.8 Flash TTS", true, "La voz más expresiva de Gemini."),
        Model("gemini-3.8-flash-lite-tts", Task.VOICE, "Gemini 3.8 Flash-Lite TTS", true, "Más ligera; cuota independiente de Flash TTS."),
        Model(CHATTERBOX, Task.VOICE, "Chatterbox LATAM", false, "En el teléfono, sin Internet ni cuota."),
    )
    val ALL = SCRIPT + VOICE

    /** Modelos retirados o próximos a retirarse, con su sustituto en este catálogo. */
    val RETIRED = mapOf(
        "gemini-2.5-flash-preview-tts" to "gemini-3.8-flash-tts",
        "gemini-2.5-flash-tts" to "gemini-3.8-flash-tts",
        "gemini-2.5-pro-preview-tts" to "gemini-3.8-flash-tts",
        "gemini-2.5-pro-tts" to "gemini-3.8-flash-tts",
        "gemini-3.1-flash-tts-preview" to "gemini-3.8-flash-tts",
        "gemini-2.5-flash" to "gemini-3.5-flash-lite",
        "gemini-2.5-pro" to "gemini-3.8-flash",
        "gemini-2.5-flash-lite" to "gemini-3.5-flash-lite",
    )

    val GEMINI_SCRIPT = SCRIPT.filter { it.remote }.map { it.id }
    val GEMINI_VOICE = VOICE.filter { it.remote }.map { it.id }

    fun of(id: String): Model? = ALL.firstOrNull { it.id == id }
    fun label(id: String): String = of(id)?.label ?: id
    fun isRetired(id: String) = id.trim() in RETIRED

    /**
     * Un modelo guardado en ajustes antiguos pasa a su sustituto (null = ya es válido). En el
     * guion se respeta un modelo de texto que tu conexión informó (si no está retirado); en la voz
     * sólo valen los dos TTS 3.8, porque el formato de la petición es propio de ellos.
     */
    fun migrate(id: String, task: Task): String? {
        val t = id.trim()
        RETIRED[t]?.let { return it }
        if (t.isBlank()) return if (task == Task.SCRIPT) GEMINI_SCRIPT.last() else GEMINI_VOICE.first()
        return if (task == Task.VOICE && t !in GEMINI_VOICE) GEMINI_VOICE.first() else null
    }

    /** Para mostrar: «retirado» con el sustituto, o null. */
    fun retiredNote(id: String): String? = RETIRED[id.trim()]?.let { "«$id» está retirado o se retira el 18 de diciembre de 2026; se usa $it." }
}
