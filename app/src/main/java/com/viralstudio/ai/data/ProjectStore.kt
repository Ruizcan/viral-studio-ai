package com.viralstudio.ai.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.viralstudio.ai.engine.project.ProjectJson
import com.viralstudio.ai.engine.project.VideoProject
import java.io.File

/** Proyecto listado en la app: demo incluida en el APK o guardado por el usuario. */
data class StoredProject(val id: String, val title: String, val scenes: Int, val builtIn: Boolean, val json: String)

/** Archivo importado por el usuario (modelo o imagen) en almacenamiento interno. */
data class ImportedFile(val name: String, val sizeBytes: Long) {
    val ref: String get() = "user:$name"
    val isModel: Boolean get() = name.endsWith(".glb", true) || name.endsWith(".gltf", true)
}

/**
 * Proyectos JSON v2 y archivos importados. Todo se guarda en el almacenamiento interno de la
 * app (sin permisos de almacenamiento): los archivos del teléfono se eligen con el selector del
 * sistema (Storage Access Framework) y se copian aquí.
 */
class ProjectStore(context: Context) {
    private val app = context.applicationContext
    val projectDir = File(app.filesDir, "projects").also { it.mkdirs() }
    val importDir = File(app.filesDir, "imports").also { it.mkdirs() }

    private fun summarize(json: String, builtIn: Boolean): StoredProject? = runCatching {
        val p = ProjectJson.decodeFromString(VideoProject.serializer(), json)
        StoredProject(p.id, p.title, p.scenes.size, builtIn, json)
    }.getOrNull()

    fun demos(): List<StoredProject> = app.assets.list("projects").orEmpty().filter { it.endsWith(".json") }.sorted().mapNotNull { n ->
        summarize(app.assets.open("projects/$n").bufferedReader().use { it.readText() }, true)
    }

    fun userProjects(): List<StoredProject> = projectDir.listFiles { f -> f.extension == "json" && !f.name.startsWith("_") }
        .orEmpty().sortedByDescending { it.lastModified() }.mapNotNull { summarize(it.readText(), false) }

    private fun safeId(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(60).ifEmpty { "proyecto" }

    fun save(project: VideoProject): File {
        val f = File(projectDir, safeId(project.id) + ".json")
        f.writeText(ProjectJson.encodeToString(VideoProject.serializer(), project))
        return f
    }

    /** Copia temporal para el servicio de exportación (no aparece en la lista). */
    fun saveForRender(project: VideoProject): File =
        File(projectDir, "_render.json").also { it.writeText(ProjectJson.encodeToString(VideoProject.serializer(), project)) }

    fun delete(id: String) { File(projectDir, safeId(id) + ".json").delete() }

    fun readText(uri: Uri, maxBytes: Int = MAX_JSON): String {
        app.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "No se pudo abrir el archivo" }
            val bytes = input.readNBytesCompat(maxBytes + 1)
            require(bytes.size <= maxBytes) { "El archivo supera ${maxBytes / 1024 / 1024} MB" }
            return String(bytes, Charsets.UTF_8)
        }
    }

    fun displayName(uri: Uri): String? = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }

    fun imports(): List<ImportedFile> = importDir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name.lowercase() }
        .map { ImportedFile(it.name, it.length()) }

    /** Copia un .glb/.gltf/.png/.jpg/.webp elegido por el usuario. Devuelve el archivo importado. */
    fun importFile(uri: Uri): ImportedFile {
        val raw = displayName(uri) ?: "archivo"
        val ext = raw.substringAfterLast('.', "").lowercase()
        require(ext in IMPORT_EXTENSIONS) { "Formato no admitido (.$ext). Usa: ${IMPORT_EXTENSIONS.joinToString(", ") { ".$it" }}" }
        val name = raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val bytes = app.contentResolver.openInputStream(uri).use { requireNotNull(it) { "No se pudo abrir el archivo" }.readNBytesCompat(MAX_IMPORT + 1) }
        require(bytes.size <= MAX_IMPORT) { "El archivo supera ${MAX_IMPORT / 1024 / 1024} MB" }
        val f = File(importDir, name)
        f.writeBytes(bytes)
        return ImportedFile(f.name, f.length())
    }

    fun deleteImport(name: String) { File(importDir, File(name).name).delete() }

    companion object {
        const val MAX_JSON = 4 * 1024 * 1024
        const val MAX_IMPORT = 40 * 1024 * 1024
        val IMPORT_EXTENSIONS = listOf("glb", "gltf", "png", "jpg", "jpeg", "webp")
    }
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    var total = 0
    while (total < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - total))
        if (n < 0) break
        out.write(buf, 0, n); total += n
    }
    return out.toByteArray()
}
