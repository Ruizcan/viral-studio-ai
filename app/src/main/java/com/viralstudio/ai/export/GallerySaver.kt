package com.viralstudio.ai.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Publica el MP4 en la galería (Movies/ViralStudio) mediante MediaStore. No requiere permisos
 * de almacenamiento en Android 10+ porque la app sólo escribe sus propios archivos.
 */
object GallerySaver {
    const val RELATIVE_DIR = "ViralStudio"

    fun saveVideo(context: Context, source: File, displayName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$RELATIVE_DIR")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw ExportException("MediaStore no pudo crear el archivo")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: throw ExportException("No se pudo abrir el destino en la galería")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw if (e is ExportException) e else ExportException("Error al guardar en la galería: ${e.message}", e)
        }
        return uri
    }
}
