package com.viralstudio.ai.render

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.viralstudio.ai.engine.gltf.GltfModel
import com.viralstudio.ai.engine.project.AssetLibrary
import com.viralstudio.ai.engine.project.ModelProvider
import java.io.File

/**
 * Acceso a los recursos del motor v2 en Android: biblioteca (assets/library), modelos glTF
 * (APK o importados por el usuario) e imágenes. Las rutas "user:nombre" apuntan a los
 * archivos importados en almacenamiento interno (filesDir/imports); el resto, al APK.
 */
class ProjectAssets(context: Context) {
    val assets: AssetManager = context.applicationContext.assets
    val importDir: File = File(context.applicationContext.filesDir, "imports").also { it.mkdirs() }

    val library: AssetLibrary by lazy {
        val files = assets.list("library").orEmpty().filter { it.endsWith(".json") }
        AssetLibrary.parse(files.associateWith { n -> assets.open("library/$n").bufferedReader().use { it.readText() } })
    }

    private val modelCache = HashMap<String, GltfModel?>()

    /** Lee un archivo por ruta del motor ("user:x" o ruta dentro del APK). */
    fun readBytes(path: String): ByteArray? = runCatching {
        if (path.startsWith("user:")) userFile(path.removePrefix("user:")).takeIf { it.isFile }?.readBytes()
        else assets.open(path).use { it.readBytes() }
    }.getOrNull()

    fun userFile(name: String): File {
        val safe = File(name).name // evita rutas fuera de la carpeta de importación
        return File(importDir, safe)
    }

    val models = ModelProvider { path ->
        synchronized(modelCache) {
            modelCache.getOrPut(path) { readBytes(path)?.let { runCatching { GltfModel.parse(it) }.getOrNull() } }
        }
    }

    /**
     * Decodifica una referencia de imagen de [com.viralstudio.ai.engine.project.MaterialFrame.image]
     * o del entorno: "user:x.png", "asset:ruta" o "m:<modelo>#img<i>" (textura incrustada en un glTF).
     * Se limita a [maxSize] px de lado para no agotar memoria.
     */
    fun decodeImage(ref: String, maxSize: Int = 2048): Bitmap? {
        val bytes: ByteArray = when {
            ref.startsWith("m:") -> {
                val path = ref.removePrefix("m:").substringBeforeLast("#img")
                val idx = ref.substringAfterLast("#img").toIntOrNull() ?: return null
                models.model(path)?.images?.getOrNull(idx)?.bytes ?: return null
            }
            ref.startsWith("asset:") -> readBytes(ref.removePrefix("asset:")) ?: return null
            else -> readBytes(ref) ?: return null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888; inPremultiplied = false }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
