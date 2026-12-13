package com.justdraw.wireframe.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * Кэш картинок проекта. В JSON хранится только имя файла,
 * реальные файлы лежат в filesDir/images.
 */
object ImageAssets {

    @Volatile
    var baseDir: File? = null

    private val cache = HashMap<String, ImageBitmap?>()
    private val lock = Any()

    fun load(name: String): ImageBitmap? {
        val dir = baseDir ?: return null
        val file = File(dir, name)
        if (!file.exists()) return null
        synchronized(lock) {
            if (cache.containsKey(name)) return cache[name]
            val bmp = runCatching {
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            }.getOrNull()
            cache[name] = bmp
            return bmp
        }
    }

    fun invalidate(name: String) {
        synchronized(lock) { cache.remove(name) }
    }
}
