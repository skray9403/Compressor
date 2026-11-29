package compress.joshattic.us.backgroundremoval

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BackgroundRemovalProgress(val percent: Int, val message: String)

object BackgroundRemovalEngine {
    private const val MODEL_SIZE = 4_574_861L
    private const val MODEL_SHA256 = "309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8"
    private const val MODEL_URL = "https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2netp.onnx"
    private const val MODEL_NAME = "u2netp.onnx"
    private const val INPUT_SIZE = 320
    private const val MAX_EDGE = 4096
    private const val MAX_PIXELS = 20_000_000L
    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    @Volatile private var session: OrtSession? = null

    suspend fun remove(context: Context, uri: Uri, onProgress: (BackgroundRemovalProgress) -> Unit): Bitmap {
        val model = ensureModel(context) { percent ->
            withContext(Dispatchers.Main.immediate) {
                onProgress(BackgroundRemovalProgress(percent, "Downloading one-time AI model…"))
            }
        }
        withContext(Dispatchers.Main.immediate) {
            onProgress(BackgroundRemovalProgress(32, "Reading photo…"))
        }
        val bitmap = withContext(Dispatchers.IO) { decode(context, uri) }
        try {
            withContext(Dispatchers.Main.immediate) {
                onProgress(BackgroundRemovalProgress(42, "Preparing image…"))
            }
            withContext(Dispatchers.Main.immediate) {
                onProgress(BackgroundRemovalProgress(50, "Running AI segmentation on this device…"))
            }
            val masked = withContext(Dispatchers.Default) {
                val tensorValues = preprocess(bitmap)
                val active = session(model)
                val inputName = active.inputNames.firstOrNull() ?: error("The model has no input tensor.")
                val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
                val inputBuffer = ByteBuffer.allocateDirect(tensorValues.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                inputBuffer.put(tensorValues)
                inputBuffer.rewind()
                val mask = OnnxTensor.createTensor(environment, inputBuffer, shape).use { input ->
                    active.run(mapOf(inputName to input)).use { outputs ->
                        val output = outputs[0] as? OnnxTensor ?: error("The model returned an invalid mask.")
                        readMask(output)
                    }
                }
                applyMask(bitmap, mask)
                bitmap
            }
            withContext(Dispatchers.Main.immediate) {
                onProgress(BackgroundRemovalProgress(86, "Finishing transparent cutout…"))
            }
            withContext(Dispatchers.Main.immediate) {
                onProgress(BackgroundRemovalProgress(100, "Background removed"))
            }
            return masked
        } catch (error: OutOfMemoryError) {
            bitmap.recycle()
            throw IllegalStateException("This image is too large for available memory. Try a smaller photo.", error)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
    }

    @Synchronized
    private fun session(model: File): OrtSession {
        session?.let { return it }
        val options = OrtSession.SessionOptions()
        return try {
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            options.setIntraOpNumThreads(2)
            options.setMemoryPatternOptimization(true)
            environment.createSession(model.absolutePath, options).also { session = it }
        } finally {
            options.close()
        }
    }

    private suspend fun ensureModel(context: Context, progress: suspend (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "background-removal/models").apply { mkdirs() }
        val model = File(directory, MODEL_NAME)
        if (validModel(model)) {
            return@withContext model
        }
        model.delete()
        val partial = File(directory, "$MODEL_NAME.part").apply { delete() }
        var connection: HttpURLConnection? = null
        val coroutineContext = currentCoroutineContext()
        try {
            connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Compressor-BackgroundRemover/1.0")
            }
            val code = connection.responseCode
            check(code in 200..299) { "AI model download failed (HTTP $code). Check your connection and retry." }
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        progress((3 + (downloaded * 27 / MODEL_SIZE).toInt()).coerceIn(3, 30))
                    }
                    output.fd.sync()
                }
            }
            check(partial.length() == MODEL_SIZE) { "AI model download was incomplete. Please retry." }
            check(sha256(partial) == MODEL_SHA256) { "AI model failed its SHA-256 integrity check. Please retry." }
            check(partial.renameTo(model)) { "Could not install the AI model in app storage." }
            model
        } catch (error: Throwable) {
            partial.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    private fun validModel(file: File): Boolean =
        file.isFile && file.length() == MODEL_SIZE && sha256(file) == MODEL_SHA256

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun decode(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This file is not a supported image." }
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_EDGE ||
            (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > MAX_PIXELS
        ) sample *= 2
        val orientation = try {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Android could not decode this photo.")
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return decoded
        }
        val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        decoded.recycle()
        val mutable = oriented.copy(Bitmap.Config.ARGB_8888, true)
            ?: run {
                oriented.recycle()
                error("Could not prepare this photo for background removal.")
            }
        oriented.recycle()
        return mutable
    }

    private fun preprocess(bitmap: Bitmap): FloatArray {
        val resized = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        if (resized !== bitmap) resized.recycle()
        val plane = INPUT_SIZE * INPUT_SIZE
        val tensor = FloatArray(plane * 3)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in pixels.indices) {
            val p = pixels[i]
            tensor[i] = (((p shr 16) and 255) / 255f - mean[0]) / std[0]
            tensor[plane + i] = (((p shr 8) and 255) / 255f - mean[1]) / std[1]
            tensor[plane * 2 + i] = ((p and 255) / 255f - mean[2]) / std[2]
        }
        return tensor
    }

    private fun readMask(tensor: OnnxTensor): FloatArray {
        val shape = tensor.info.shape
        val width = shape.last().toInt()
        val height = shape[shape.size - 2].toInt()
        require(width == INPUT_SIZE && height == INPUT_SIZE) { "Unexpected model mask dimensions: ${width}x${height}" }
        val buffer = tensor.floatBuffer.apply { rewind() }
        val raw = FloatArray(width * height)
        require(buffer.remaining() >= raw.size) { "Model returned an incomplete mask." }
        buffer.get(raw)
        var low = Float.POSITIVE_INFINITY
        var high = Float.NEGATIVE_INFINITY
        raw.forEach { if (it.isFinite()) { low = min(low, it); high = max(high, it) } }
        require(high - low > 1e-8f) { "Model returned an empty mask." }
        return FloatArray(raw.size) { i -> ((raw[i] - low) / (high - low)).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f }
    }

    private fun applyMask(bitmap: Bitmap, mask: FloatArray) {
        bitmap.setHasAlpha(true)
        val width = bitmap.width
        val height = bitmap.height
        val stripeRows = 64
        val pixels = IntArray(width * min(stripeRows, height))
        for (top in 0 until height step stripeRows) {
            val rows = min(stripeRows, height - top)
            bitmap.getPixels(pixels, 0, width, 0, top, width, rows)
            for (y in 0 until rows) {
                val my = (((top + y + 0.5f) * INPUT_SIZE / height) - 0.5f).coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                val y0 = floor(my).toInt()
                val y1 = min(y0 + 1, INPUT_SIZE - 1)
                val fy = my - y0
                for (x in 0 until width) {
                    val mx = (((x + 0.5f) * INPUT_SIZE / width) - 0.5f).coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                    val x0 = floor(mx).toInt()
                    val x1 = min(x0 + 1, INPUT_SIZE - 1)
                    val fx = mx - x0
                    val a = mask[y0 * INPUT_SIZE + x0]
                    val b = mask[y0 * INPUT_SIZE + x1]
                    val c = mask[y1 * INPUT_SIZE + x0]
                    val d = mask[y1 * INPUT_SIZE + x1]
                    val upper = a + (b - a) * fx
                    val lower = c + (d - c) * fx
                    val alpha = (upper + (lower - upper) * fy).coerceIn(0f, 1f)
                    val index = y * width + x
                    val pixel = pixels[index]
                    val newAlpha = (((pixel ushr 24) * alpha).roundToInt()).coerceIn(0, 255)
                    pixels[index] = (pixel and 0x00FFFFFF) or (newAlpha shl 24)
                }
            }
            bitmap.setPixels(pixels, 0, width, 0, top, width, rows)
        }
    }
}
