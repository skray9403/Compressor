package compress.joshattic.us.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import compress.joshattic.us.model.PhotoBackgroundMode
import compress.joshattic.us.model.PhotoCompressionMode
import compress.joshattic.us.model.PhotoOutputFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class PhotoCompressionRequest(
    val inputUri: Uri,
    val outputFile: File,
    val mode: PhotoCompressionMode,
    val format: PhotoOutputFormat,
    val quality: Int,
    val maxDimension: Int,
    val backgroundMode: PhotoBackgroundMode,
    val targetSizeBytes: Long
)

data class PhotoCompressionResult(
    val outputFile: File,
    val outputSizeBytes: Long,
    val outputWidth: Int,
    val outputHeight: Int,
    val finalFormat: PhotoOutputFormat,
    val finalQuality: Int,
    val warnings: List<String>
)

/**
 * Native on-device photo compression engine built on Android ImageDecoder/BitmapFactory
 * and Bitmap.CompressFormat (JPEG, WebP lossy, WebP lossless, PNG).
 * Supports quality mode, lossless mode, exact target-size binary search, and background removal.
 */
object PhotoCompressionEngine {

    suspend fun compress(
        context: Context,
        request: PhotoCompressionRequest,
        onProgress: (progress: Float, currentBytes: Long) -> Unit
    ): PhotoCompressionResult {
        val warnings = mutableListOf<String>()
        onProgress(0.08f, 0L)
        currentCoroutineContext().ensureActive()

        // Fast path: True lossless JPEG optimization without decoding to raw pixels.
        // Decoding a lossy JPEG to RGB and re-encoding as PNG/WebP-Lossless always inflates file size 3-5x.
        // Instead, strip EXIF/XMP/ICC/thumbnail APP segments while copying entropy-coded scan data untouched.
        if (request.mode == PhotoCompressionMode.LOSSLESS &&
            request.backgroundMode == PhotoBackgroundMode.KEEP &&
            request.maxDimension == 0
        ) {
            val rawBytes = context.contentResolver.openInputStream(request.inputUri)?.use { it.readBytes() }
            if (rawBytes != null && isJpegBytes(rawBytes)) {
                onProgress(0.45f, rawBytes.size.toLong())
                val stripped = stripJpegMetadataLossless(rawBytes)
                val finalBytes = if (stripped != null && stripped.size < rawBytes.size) {
                    stripped
                } else {
                    warnings.add("JPEG already has minimal metadata; kept original bitstream losslessly.")
                    rawBytes
                }
                request.outputFile.parentFile?.mkdirs()
                request.outputFile.writeBytes(finalBytes)
                val (w, h) = probeImageDimensions(context, request.inputUri)
                onProgress(1f, finalBytes.size.toLong())
                return PhotoCompressionResult(
                    outputFile = request.outputFile,
                    outputSizeBytes = finalBytes.size.toLong(),
                    outputWidth = w,
                    outputHeight = h,
                    finalFormat = PhotoOutputFormat.JPEG,
                    finalQuality = 100,
                    warnings = warnings
                )
            }
        }

        var workingBitmap = decodeBitmap(context, request.inputUri, request.maxDimension)
            ?: throw IllegalStateException("Unable to decode image")

        onProgress(0.25f, 0L)
        currentCoroutineContext().ensureActive()

        // Step 1: Optional on-device background removal
        if (request.backgroundMode != PhotoBackgroundMode.KEEP) {
            onProgress(0.35f, 0L)
            val bgResult = PhotoBackgroundRemover.removeBackground(workingBitmap, request.backgroundMode)
            if (bgResult.bitmap !== workingBitmap && !workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
            workingBitmap = bgResult.bitmap
            if (bgResult.usedFallbackEngine) {
                warnings.add("On-device ML subject segmentation was unavailable; used native edge-matting fallback.")
            }
            onProgress(0.55f, 0L)
            currentCoroutineContext().ensureActive()
        }

        // Step 2: Resolve final output format (honor transparency & lossless constraints)
        var effectiveFormat = request.format.resolvedForApi()
        if (request.mode == PhotoCompressionMode.LOSSLESS && !effectiveFormat.isLossless) {
            effectiveFormat = PhotoOutputFormat.WEBP_LOSSLESS.resolvedForApi()
        }
        if (request.backgroundMode == PhotoBackgroundMode.REMOVE_TRANSPARENT && !effectiveFormat.supportsTransparency) {
            effectiveFormat = if (request.mode == PhotoCompressionMode.LOSSLESS) {
                PhotoOutputFormat.WEBP_LOSSLESS.resolvedForApi()
            } else {
                PhotoOutputFormat.WEBP_LOSSY
            }
            warnings.add("Switched output to ${effectiveFormat.displayName} to preserve transparent background.")
        }

        // Flatten alpha onto white if encoding to opaque JPEG
        if (!effectiveFormat.supportsTransparency && workingBitmap.hasAlpha()) {
            val opaque = Bitmap.createBitmap(workingBitmap.width, workingBitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(opaque)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(workingBitmap, 0f, 0f, null)
            workingBitmap.recycle()
            workingBitmap = opaque
        }

        onProgress(0.65f, 0L)
        currentCoroutineContext().ensureActive()

        val encodedBytes: ByteArray
        var usedQuality = request.quality.coerceIn(10, 100)
        var finalWidth = workingBitmap.width
        var finalHeight = workingBitmap.height

        try {
            when (request.mode) {
                PhotoCompressionMode.LOSSLESS -> {
                    usedQuality = 100
                    encodedBytes = encodeBitmap(workingBitmap, effectiveFormat, 100)
                    onProgress(0.92f, encodedBytes.size.toLong())
                }
                PhotoCompressionMode.QUALITY -> {
                    encodedBytes = encodeBitmap(workingBitmap, effectiveFormat, usedQuality)
                    onProgress(0.92f, encodedBytes.size.toLong())
                }
                PhotoCompressionMode.TARGET_SIZE -> {
                    val targetFormat = if (effectiveFormat.isLossless) {
                        if (request.backgroundMode == PhotoBackgroundMode.REMOVE_TRANSPARENT) {
                            PhotoOutputFormat.WEBP_LOSSY
                        } else {
                            PhotoOutputFormat.JPEG
                        }
                    } else {
                        effectiveFormat
                    }
                    effectiveFormat = targetFormat

                    val targetBytes = request.targetSizeBytes.coerceAtLeast(8 * 1024L)
                    val searchOutcome = compressToTargetSize(
                        source = workingBitmap,
                        format = targetFormat,
                        targetBytes = targetBytes,
                        onProgress = { fraction, bytes ->
                            onProgress(0.65f + (fraction * 0.28f), bytes)
                        }
                    )
                    encodedBytes = searchOutcome.bytes
                    usedQuality = searchOutcome.quality
                    finalWidth = searchOutcome.width
                    finalHeight = searchOutcome.height
                    if (encodedBytes.size > targetBytes) {
                        warnings.add("Reached minimum quality/scale floor; final photo is slightly above target size.")
                    }
                }
            }

            request.outputFile.parentFile?.mkdirs()
            request.outputFile.writeBytes(encodedBytes)
            onProgress(1f, encodedBytes.size.toLong())

            return PhotoCompressionResult(
                outputFile = request.outputFile,
                outputSizeBytes = encodedBytes.size.toLong(),
                outputWidth = finalWidth,
                outputHeight = finalHeight,
                finalFormat = effectiveFormat,
                finalQuality = usedQuality,
                warnings = warnings
            )
        } finally {
            if (!workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
        }
    }

    private data class TargetSearchOutcome(
        val bytes: ByteArray,
        val quality: Int,
        val width: Int,
        val height: Int
    )

    private suspend fun compressToTargetSize(
        source: Bitmap,
        format: PhotoOutputFormat,
        targetBytes: Long,
        onProgress: (Float, Long) -> Unit
    ): TargetSearchOutcome {
        val scaleTiers = floatArrayOf(1.0f, 0.85f, 0.70f, 0.55f, 0.40f, 0.28f)
        var bestBytes: ByteArray? = null
        var bestQuality = 85
        var bestWidth = source.width
        var bestHeight = source.height

        for ((tierIdx, scale) in scaleTiers.withIndex()) {
            currentCoroutineContext().ensureActive()
            val candidateBitmap = if (scale >= 0.99f) {
                source
            } else {
                val w = max(64, (source.width * scale).roundToInt())
                val h = max(64, (source.height * scale).roundToInt())
                Bitmap.createScaledBitmap(source, w, h, true)
            }

            try {
                // Quick check at max quality first
                val maxQBytes = encodeBitmap(candidateBitmap, format, 96)
                onProgress((tierIdx + 0.2f) / scaleTiers.size, maxQBytes.size.toLong())
                if (maxQBytes.size <= targetBytes) {
                    return TargetSearchOutcome(maxQBytes, 96, candidateBitmap.width, candidateBitmap.height)
                }

                // Quick check at min quality to see if this resolution can fit
                val minQ = 12
                val minQBytes = encodeBitmap(candidateBitmap, format, minQ)
                bestBytes = minQBytes
                bestQuality = minQ
                bestWidth = candidateBitmap.width
                bestHeight = candidateBitmap.height
                onProgress((tierIdx + 0.4f) / scaleTiers.size, minQBytes.size.toLong())

                if (minQBytes.size > targetBytes) {
                    // Even at minimum quality this resolution is too large — try next downscale tier
                    continue
                }

                // Binary search quality in [minQ, 96] to get highest visual quality under targetBytes
                var low = minQ
                var high = 96
                var winningBytes = minQBytes
                var winningQuality = minQ

                repeat(7) { iter ->
                    currentCoroutineContext().ensureActive()
                    val mid = (low + high) / 2
                    val attempt = encodeBitmap(candidateBitmap, format, mid)
                    onProgress(
                        (tierIdx + 0.4f + 0.6f * ((iter + 1) / 7f)) / scaleTiers.size,
                        attempt.size.toLong()
                    )
                    if (attempt.size <= targetBytes) {
                        winningBytes = attempt
                        winningQuality = mid
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                    if (low > high) return@repeat
                }

                return TargetSearchOutcome(
                    bytes = winningBytes,
                    quality = winningQuality,
                    width = candidateBitmap.width,
                    height = candidateBitmap.height
                )
            } finally {
                if (candidateBitmap !== source && !candidateBitmap.isRecycled) {
                    candidateBitmap.recycle()
                }
            }
        }

        return TargetSearchOutcome(
            bytes = bestBytes ?: encodeBitmap(source, format, 12),
            quality = bestQuality,
            width = bestWidth,
            height = bestHeight
        )
    }

    internal fun encodeBitmap(bitmap: Bitmap, format: PhotoOutputFormat, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val compressFormat = when (format.resolvedForApi()) {
            PhotoOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            PhotoOutputFormat.PNG -> Bitmap.CompressFormat.PNG
            PhotoOutputFormat.WEBP_LOSSY -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
            PhotoOutputFormat.WEBP_LOSSLESS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    Bitmap.CompressFormat.PNG
                }
            }
        }
        val clampedQuality = if (format.isLossless) 100 else quality.coerceIn(1, 100)
        bitmap.compress(compressFormat, clampedQuality, baos)
        return baos.toByteArray()
    }

    fun decodeBitmap(context: Context, uri: Uri, maxDimension: Int = 0): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                if (maxDimension > 0) {
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxDimension) {
                        val ratio = maxDimension.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            max(1, (w * ratio).roundToInt()),
                            max(1, (h * ratio).roundToInt())
                        )
                    }
                }
            }
        } else {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sampleSize = 1
            if (maxDimension > 0) {
                val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
                while (longest / (sampleSize * 2) >= maxDimension) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            if (maxDimension > 0) {
                val longest = max(raw.width, raw.height)
                if (longest > maxDimension) {
                    val ratio = maxDimension.toFloat() / longest.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        raw,
                        max(1, (raw.width * ratio).roundToInt()),
                        max(1, (raw.height * ratio).roundToInt()),
                        true
                    )
                    if (scaled !== raw) raw.recycle()
                    return scaled
                }
            }
            raw
        }
    }

    fun probeImageDimensions(context: Context, uri: Uri): Pair<Int, Int> {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            Pair(opts.outWidth.coerceAtLeast(0), opts.outHeight.coerceAtLeast(0))
        } catch (_: Exception) {
            Pair(0, 0)
        }
    }

    internal fun isJpegBytes(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8

    /**
     * Losslessly strips APP1..APP15 (EXIF/XMP/ICC/thumbnails) and COM (0xFE) segments
     * from a JPEG while preserving APP0 (JFIF), DQT, DHT, SOF, DRI, and SOS entropy-coded
     * image data bit-for-bit untouched.
     */
    internal fun stripJpegMetadataLossless(input: ByteArray): ByteArray? {
        if (!isJpegBytes(input)) return null
        val out = ByteArrayOutputStream(input.size)
        out.write(0xFF)
        out.write(0xD8) // SOI

        var pos = 2
        while (pos + 1 < input.size) {
            if ((input[pos].toInt() and 0xFF) != 0xFF) return null
            // Skip fill 0xFF bytes
            while (pos < input.size && (input[pos].toInt() and 0xFF) == 0xFF) {
                pos++
            }
            if (pos >= input.size) break
            val marker = input[pos].toInt() and 0xFF
            pos++

            // SOS (0xDA): copy marker + rest of entropy-coded scan through EOI verbatim
            if (marker == 0xDA) {
                out.write(0xFF)
                out.write(marker)
                out.write(input, pos, input.size - pos)
                return out.toByteArray()
            }

            // EOI (0xD9) or standalone markers (RST0..RST7, TEM)
            if (marker == 0xD9) {
                out.write(0xFF)
                out.write(marker)
                return out.toByteArray()
            }
            if (marker in 0xD0..0xD7 || marker == 0x01) {
                out.write(0xFF)
                out.write(marker)
                continue
            }

            if (pos + 1 >= input.size) return null
            val segLen = ((input[pos].toInt() and 0xFF) shl 8) or (input[pos + 1].toInt() and 0xFF)
            if (segLen < 2 || pos + segLen > input.size) return null

            // Strip APP1..APP15 (0xE1..0xEF) and COM (0xFE); keep APP0 (JFIF) and all coding tables
            val isStrippableMetadata = (marker in 0xE1..0xEF) || marker == 0xFE
            if (!isStrippableMetadata) {
                out.write(0xFF)
                out.write(marker)
                out.write(input, pos, segLen)
            }
            pos += segLen
        }
        return out.toByteArray()
    }
}
