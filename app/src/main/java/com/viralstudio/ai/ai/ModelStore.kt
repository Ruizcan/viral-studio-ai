package com.viralstudio.ai.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Modelos de IA local importados por el usuario (Storage Access Framework → almacenamiento
 * interno de la app). Nada se descarga de Internet: la app no tiene permiso INTERNET.
 */
class ModelStore(private val context: Context) {
    val dir: File = File(context.filesDir, "models").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("local_llm", Context.MODE_PRIVATE)

    data class Model(val file: File) {
        val name: String get() = file.name
        val sizeMb: Long get() = file.length() / (1024 * 1024)
    }

    fun list(): List<Model> = dir.listFiles { f -> f.isFile && f.name.endsWith(EXTENSION) }.orEmpty().sortedBy { it.name }.map(::Model)

    /** Modelo elegido (o el único importado). */
    fun selected(): Model? {
        val all = list()
        return all.firstOrNull { it.name == prefs.getString(KEY_SELECTED, null) } ?: all.singleOrNull()
    }

    /** Resultado de la última «Prueba del modelo» (medida real en este teléfono). */
    fun lastBenchmark(): String? = prefs.getString(KEY_BENCH, null)
    fun saveBenchmark(text: String) = prefs.edit().putString(KEY_BENCH, text).apply()

    /** Hilos de CPU para la IA (0 = los que elige el motor). Se elige y se mide en «Probar modelo». */
    fun threads(): Int = prefs.getInt(KEY_THREADS, 0)
    fun saveThreads(n: Int) = prefs.edit().putInt(KEY_THREADS, n).apply()

    fun select(m: Model) = prefs.edit().putString(KEY_SELECTED, m.name).apply()

    fun delete(m: Model): Boolean = m.file.delete()

    /** Copia el archivo elegido; comprueba extensión, tamaño y espacio libre. */
    fun import(uri: Uri, progress: (Float) -> Unit = {}): Model {
        val (name, size) = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) (c.getString(0) ?: "modelo$EXTENSION") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
        } ?: ("modelo$EXTENSION" to -1L)
        require(name.endsWith(EXTENSION)) { "El archivo debe ser un modelo $EXTENSION (LiteRT-LM). «$name» no lo es." }
        if (size in 1 until MIN_BYTES) throw IllegalArgumentException("«$name» es demasiado pequeño para ser un modelo de lenguaje.")
        if (size > MAX_BYTES) throw IllegalArgumentException("«$name» ocupa ${size / (1024 * 1024)} MB: demasiado grande para un teléfono (máximo ${MAX_BYTES / (1024 * 1024)} MB).")
        if (size > 0 && dir.usableSpace < size + 300L * 1024 * 1024) throw IllegalStateException("No hay espacio libre suficiente para copiar el modelo.")
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tmp = File(dir, "$safe.part")
        try {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 20); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (size > 0) progress(done.toFloat() / size)
                    }
                }
            }
            val target = File(dir, safe)
            target.delete()
            check(tmp.renameTo(target)) { "No se pudo guardar el modelo." }
            return Model(target).also(::select)
        } finally {
            tmp.delete()
        }
    }

    companion object {
        const val EXTENSION = ".litertlm"
        const val MIN_BYTES = 50L * 1024 * 1024
        /** Modelos de hasta ~2 B parámetros cuantizados; los mayores no caben bien en RAM. */
        const val MAX_BYTES = 3L * 1024 * 1024 * 1024
        private const val KEY_SELECTED = "selected"
        private const val KEY_BENCH = "benchmark"
        private const val KEY_THREADS = "threads"
    }
}
