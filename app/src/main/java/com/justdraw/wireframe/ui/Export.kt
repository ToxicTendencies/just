package com.justdraw.wireframe.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import com.justdraw.wireframe.model.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

fun renderPageBitmap(
    page: Page,
    measurer: TextMeasurer,
    scale: Float = 3f,
    pageColor: Int = 0xFFFFFFFF.toInt()
): Bitmap {
    val w = (page.w * scale).roundToInt().coerceAtLeast(1)
    val h = (page.h * scale).roundToInt().coerceAtLeast(1)
    val image = ImageBitmap(w, h)
    val canvas = Canvas(image)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(w.toFloat(), h.toFloat())
    ) {
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            drawRect(Color(pageColor), Offset.Zero, Size(page.w, page.h))
            page.shapes.forEach { if (!it.hidden) drawShape(it, measurer) }
        }
    }
    return image.asAndroidBitmap()
}

suspend fun saveToGallery(context: Context, bitmap: Bitmap, displayName: String): Boolean =
    withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/JustDraw")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        var ok = false
        runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }.onFailure { ok = false }
        if (ok) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            runCatching { resolver.delete(uri, null, null) }
        }
        ok
    }

suspend fun exportToCache(context: Context, bitmap: Bitmap, fileName: String): File =
    withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        file
    }

fun shareFile(context: Context, file: File) {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Поделиться PNG"))
}

fun shareFiles(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    if (files.size == 1) {
        shareFile(context, files.first())
        return
    }
    val uris = ArrayList<Uri>(files.size)
    for (f in files) {
        uris.add(FileProvider.getUriForFile(context, "${context.packageName}.files", f))
    }
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/png"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Поделиться PNG"))
}

/** Собирает PDF со всеми экранами (по одной странице на экран). */
fun exportPdf(
    context: Context,
    pages: List<Page>,
    measurer: TextMeasurer,
    pageColor: Int
): File {
    val pdf = android.graphics.pdf.PdfDocument()
    try {
        pages.forEachIndexed { index, page ->
            val bitmap = renderPageBitmap(page, measurer, scale = 2.5f, pageColor = pageColor)
            val info = android.graphics.pdf.PdfDocument.PageInfo
                .Builder(bitmap.width, bitmap.height, index + 1)
                .create()
            val pdfPage = pdf.startPage(info)
            pdfPage.canvas.drawColor(android.graphics.Color.WHITE)
            pdfPage.canvas.drawBitmap(bitmap, 0f, 0f, null)
            pdf.finishPage(pdfPage)
            bitmap.recycle()
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "JustDraw.pdf")
        file.outputStream().use { pdf.writeTo(it) }
        return file
    } finally {
        pdf.close()
    }
}

fun sharePdf(context: Context, file: File) {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Поделиться PDF"))
}

suspend fun savePdfToDownloads(context: Context, file: File, displayName: String): Boolean =
    withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) return@withContext false
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/JustDraw")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        var ok = false
        runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                ok = true
            }
        }.onFailure { ok = false }
        if (ok) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            runCatching { resolver.delete(uri, null, null) }
        }
        ok
    }
