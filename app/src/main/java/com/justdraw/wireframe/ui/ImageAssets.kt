package com.justdraw.wireframe.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.max

/**
 * Кэш картинок. Новые изображения не копируются в приложение:
 * в Shape.imageUri хранится content:// ссылка на файл устройства
 * (с persistable-разрешением). Старые проекты с imagePath продолжают работать.
 */
object ImageAssets {

    @Volatile
    private var baseDir: File? = null

    @Volatile
    private var resolver: ContentResolver? = null

    private val cache = HashMap<String, ImageBitmap?>()
    private val lock = Any()

    fun init(contentResolver: ContentResolver, legacyDir: File) {
        resolver = contentResolver
        baseDir = legacyDir
    }

    fun load(key: String): ImageBitmap? {
        if (key.isBlank()) return null
        synchronized(lock) {
            if (cache.containsKey(key)) return cache[key]
        }
        val bmp = runCatching { decode(key) }.getOrNull()?.asImageBitmap()
        synchronized(lock) { cache[key] = bmp }
        return bmp
    }

    private fun decode(key: String): Bitmap? {
        val isUri = key.startsWith("content://") || key.startsWith("file://")
        if (isUri) return decodeUri(key)
        val dir = baseDir ?: return null
        val file = File(dir, key)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds) }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun decodeUri(key: String): Bitmap? {
        val res = resolver ?: return null
        val uri = android.net.Uri.parse(key)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { res.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds) }
        return runCatching {
            res.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private fun sampleFor(bounds: BitmapFactory.Options): Int {
        var sample = 1
        val maxDim = 2048
        while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
            max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim
        ) {
            sample *= 2
        }
        return sample
    }
}
