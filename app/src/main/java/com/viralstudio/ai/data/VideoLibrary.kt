package com.viralstudio.ai.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.viralstudio.ai.export.GallerySaver

data class LibraryVideo(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
)

/** Consulta en MediaStore los videos generados por la app (carpeta Movies/ViralStudio). */
object VideoLibrary {
    fun list(context: Context): List<LibraryVideo> {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("${Environment.DIRECTORY_MOVIES}/${GallerySaver.RELATIVE_DIR}%")
        val out = mutableListOf<LibraryVideo>()
        context.contentResolver.query(collection, projection, selection, args, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val name = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val size = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val dur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val w = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val h = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val date = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            while (c.moveToNext()) {
                out += LibraryVideo(
                    uri = ContentUris.withAppendedId(collection, c.getLong(id)),
                    name = c.getString(name) ?: "",
                    sizeBytes = c.getLong(size),
                    durationMs = c.getLong(dur),
                    width = c.getInt(w),
                    height = c.getInt(h),
                    dateAddedSec = c.getLong(date),
                )
            }
        }
        return out
    }

    /** Borra un video propio de la app (no requiere permisos en Android 10+). */
    fun delete(context: Context, uri: Uri): Boolean = context.contentResolver.delete(uri, null, null) > 0
}
