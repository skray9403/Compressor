package compress.joshattic.us.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

enum class PhotoOutputFormat(val mimeType: String, val extension: String) {
    JPEG("image/jpeg", "jpg"), PNG("image/png", "png")
}
data class PhotoSourceInfo(val displayName: String, val sizeBytes: Long, val width: Int, val height: Int, val mimeType: String?)
data class PhotoCompressionResult(
    val file: File, val width: Int, val height: Int, val originalBytes: Long,
    val outputBytes: Long, val format: PhotoOutputFormat
)

object PhotoCompressionEngine {
    private const val MAX_INPUT_PIXELS = 20_000_000L

    fun inspect(context: Context, uri: Uri): PhotoSourceInfo {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Android could not open this photo.")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This file is not a supported image." }
        val metadata = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) null else {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    (if (nameIndex >= 0) cursor.getString(nameIndex) else null) to
                        (if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L)
                }
            }
        val orientation = readOrientation(context, uri)
        val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        return PhotoSourceInfo(
            metadata?.first?.takeIf { it.isNotBlank() } ?: "photo",
            metadata?.second ?: 0L,
            if (rotated) bounds.outHeight else bounds.outWidth,
            if (rotated) bounds.outWidth else bounds.outHeight,
            resolver.getType(uri)
        )
    }

    fun decodePreview(context: Context, uri: Uri): Bitmap = decode(context, uri, 1100)

    fun compress(context: Context, uri: Uri, quality: Int, maxLongEdge: Int, format: PhotoOutputFormat): PhotoCompressionResult {
        val info = inspect(context, uri)
        val bitmap = decode(context, uri, maxLongEdge)
        var exportBitmap: Bitmap = bitmap
        try {
            if (format == PhotoOutputFormat.JPEG && bitmap.hasAlpha()) {
                exportBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.RGB_565)
                Canvas(exportBitmap).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(bitmap, 0f, 0f, null)
                }
            }
            val output = File(context.cacheDir, "photo-compressed-${System.currentTimeMillis()}.${format.extension}")
            try {
                FileOutputStream(output).use { stream ->
                    val encoded = when (format) {
                        PhotoOutputFormat.JPEG -> exportBitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(25, 95), stream)
                        PhotoOutputFormat.PNG -> exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                    check(encoded && output.length() > 0L) { "The compressed image could not be encoded." }
                    stream.fd.sync()
                }
            } catch (error: Throwable) {
                output.delete()
                throw error
            }
            return PhotoCompressionResult(output, exportBitmap.width, exportBitmap.height, info.sizeBytes, output.length(), format)
        } catch (error: OutOfMemoryError) {
            throw IllegalStateException("This photo is too large to process. Choose a smaller image.", error)
        } finally {
            if (exportBitmap !== bitmap) exportBitmap.recycle()
            bitmap.recycle()
        }
    }

    private fun decode(context: Context, uri: Uri, maxLongEdge: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This file is not a supported image." }
        var sample = 1
        while ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > MAX_INPUT_PIXELS) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Android could not decode this photo.")
        val oriented = orient(decoded, readOrientation(context, uri))
        if (oriented !== decoded) decoded.recycle()
        val longEdge = max(oriented.width, oriented.height)
        if (longEdge <= maxLongEdge) return oriented
        val scale = maxLongEdge.toFloat() / longEdge
        val scaled = Bitmap.createScaledBitmap(
            oriented,
            max(1, (oriented.width * scale).toInt()),
            max(1, (oriented.height * scale).toInt()),
            true
        )
        if (scaled !== oriented) oriented.recycle()
        return scaled
    }

    private fun readOrientation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun orient(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
