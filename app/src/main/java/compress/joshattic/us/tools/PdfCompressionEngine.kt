package compress.joshattic.us.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PdfInfo(val displayName: String, val sizeBytes: Long, val pageCount: Int)
data class PdfCompressionResult(
    val file: File, val pageCount: Int, val originalBytes: Long, val outputBytes: Long, val dpi: Int
)

object PdfCompressionEngine {
    fun inspect(context: Context, uri: Uri): PdfInfo {
        val source = copyInputToCache(context, uri)
        try {
            val descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(descriptor)
            return try {
                val displayName = context.contentResolver.query(
                    uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index) else null
                    } else null
                }?.removeSuffix(".pdf") ?: "PDF document"
                PdfInfo(displayName, source.length(), renderer.pageCount)
            } finally {
                renderer.close()
                descriptor.close()
            }
        } finally {
            source.delete()
        }
    }

    suspend fun compress(
        context: Context,
        uri: Uri,
        dpi: Int,
        onProgress: (Int, Int) -> Unit
    ): PdfCompressionResult = withContext(Dispatchers.IO) {
        require(dpi in listOf(96, 144, 200)) { "Unsupported PDF resolution." }
        val source = copyInputToCache(context, uri)
        val output = File(context.cacheDir, "compressed-${System.currentTimeMillis()}.pdf")
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        val document = PdfDocument()
        try {
            descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor)
            val count = renderer.pageCount
            require(count > 0) { "This PDF has no pages." }
            for (index in 0 until count) {
                currentCoroutineContext().ensureActive()
                val page = renderer.openPage(index)
                try {
                    val factor = dpi / 72f
                    var width = max(1, (page.width * factor).roundToInt())
                    var height = max(1, (page.height * factor).roundToInt())
                    val maxEdge = max(width, height)
                    val pixelCount = width.toLong() * height
                    val downscale = minOf(1f, 4096f / maxEdge, kotlin.math.sqrt(12_000_000f / pixelCount.toFloat()))
                    width = max(1, (width * downscale).roundToInt())
                    height = max(1, (height * downscale).roundToInt())
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val pageInfo = PdfDocument.PageInfo.Builder(page.width, page.height, index + 1).create()
                        val outputPage = document.startPage(pageInfo)
                        outputPage.canvas.drawBitmap(bitmap, null, Rect(0, 0, page.width, page.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                        document.finishPage(outputPage)
                    } finally {
                        bitmap.recycle()
                    }
                } finally {
                    page.close()
                }
                withContext(Dispatchers.Main.immediate) { onProgress(index + 1, count) }
            }
            FileOutputStream(output).use { stream ->
                document.writeTo(stream)
                stream.fd.sync()
            }
            check(output.length() > 0L) { "The compressed PDF could not be written." }
            PdfCompressionResult(output, renderer.pageCount, source.length(), output.length(), dpi)
        } catch (error: OutOfMemoryError) {
            output.delete()
            throw IllegalStateException("This PDF page is too large for the available memory. Try 96 DPI.", error)
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            document.close()
            renderer?.close()
            descriptor?.close()
            source.delete()
        }
    }

    private fun copyInputToCache(context: Context, uri: Uri): File {
        val input = File(context.cacheDir, "pdf-source-${System.currentTimeMillis()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                FileOutputStream(input).use { output -> stream.copyTo(output, 128 * 1024) }
            } ?: error("Android could not open this PDF.")
            require(input.length() > 0L) { "The selected PDF is empty." }
            return input
        } catch (error: Throwable) {
            input.delete()
            throw error
        }
    }
}
