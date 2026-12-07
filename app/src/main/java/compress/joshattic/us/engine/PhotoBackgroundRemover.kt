package compress.joshattic.us.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import compress.joshattic.us.model.PhotoBackgroundMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.FloatBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class BackgroundRemovalResult(
    val bitmap: Bitmap,
    val usedFallbackEngine: Boolean
)

/**
 * 100% on-device background remover:
 * 1. Primary: Google ML Kit Subject Segmentation (on-device TFLite model via Google Play services,
 *    no app INTERNET permission required) with smoothstep alpha feathering.
 * 2. Fallback: Pure-Kotlin border-seeded color-distance flood-fill + 3x3 box-blur alpha feathering
 *    for devices without Play services or when the unbundled model is unavailable.
 */
object PhotoBackgroundRemover {

    suspend fun removeBackground(
        source: Bitmap,
        mode: PhotoBackgroundMode
    ): BackgroundRemovalResult {
        if (mode == PhotoBackgroundMode.KEEP) {
            return BackgroundRemovalResult(source, usedFallbackEngine = false)
        }

        val argbSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val (cutout, usedFallback) = try {
            val mlKitCutout = segmentWithMlKit(argbSource)
            mlKitCutout to false
        } catch (_: Throwable) {
            removeBackgroundNativeFallback(argbSource) to true
        }

        if (argbSource !== source && !argbSource.isRecycled) {
            argbSource.recycle()
        }

        val finalBitmap = when (mode) {
            PhotoBackgroundMode.REMOVE_TRANSPARENT -> cutout
            PhotoBackgroundMode.SOLID_WHITE -> compositeOnSolid(cutout, Color.WHITE).also {
                if (cutout !== it && !cutout.isRecycled) cutout.recycle()
            }
            PhotoBackgroundMode.SOLID_BLACK -> compositeOnSolid(cutout, Color.BLACK).also {
                if (cutout !== it && !cutout.isRecycled) cutout.recycle()
            }
            PhotoBackgroundMode.KEEP -> cutout
        }

        return BackgroundRemovalResult(finalBitmap, usedFallbackEngine = usedFallback)
    }

    private suspend fun segmentWithMlKit(source: Bitmap): Bitmap {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        val inputImage = InputImage.fromBitmap(source, 0)

        return try {
            val confidenceMask: FloatBuffer = suspendCancellableCoroutine { cont ->
                segmenter.process(inputImage)
                    .addOnSuccessListener { result ->
                        val mask = result.foregroundConfidenceMask
                        if (mask != null) {
                            cont.resume(mask)
                        } else {
                            cont.resumeWithException(IllegalStateException("Foreground mask unavailable"))
                        }
                    }
                    .addOnFailureListener { error ->
                        cont.resumeWithException(error)
                    }
            }
            applyConfidenceMask(source, confidenceMask)
        } finally {
            try {
                segmenter.close()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun applyConfidenceMask(source: Bitmap, mask: FloatBuffer): Bitmap {
        val width = source.width
        val height = source.height
        val totalPixels = width * height
        val pixels = IntArray(totalPixels)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        mask.rewind()
        val maskLimit = mask.remaining()
        val count = min(totalPixels, maskLimit)

        for (i in 0 until count) {
            val confidence = mask.get()
            // Smoothstep feathering between 0.35 and 0.65 avoids jagged halos around hair/edges
            val alphaFloat = smoothstep(0.35f, 0.65f, confidence)
            val originalColor = pixels[i]
            val originalAlpha = (originalColor ushr 24) and 0xFF
            val outAlpha = (originalAlpha * alphaFloat).toInt().coerceIn(0, 255)
            pixels[i] = (outAlpha shl 24) or (originalColor and 0x00FFFFFF)
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    /**
     * Pure-Kotlin on-device fallback: samples border pixels to estimate the backdrop palette,
     * performs 4-connected BFS flood-fill from image edges using perceptual RGB distance,
     * and applies a 3x3 feather pass along the foreground boundary.
     */
    internal fun removeBackgroundNativeFallback(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val total = width * height
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        // Estimate mean border color from 4 edges
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var samples = 0L

        val stepX = max(1, width / 64)
        val stepY = max(1, height / 64)
        for (x in 0 until width step stepX) {
            val top = pixels[x]
            val bottom = pixels[(height - 1) * width + x]
            sumR += ((top shr 16) and 0xFF) + ((bottom shr 16) and 0xFF)
            sumG += ((top shr 8) and 0xFF) + ((bottom shr 8) and 0xFF)
            sumB += (top and 0xFF) + (bottom and 0xFF)
            samples += 2
        }
        for (y in 0 until height step stepY) {
            val left = pixels[y * width]
            val right = pixels[y * width + (width - 1)]
            sumR += ((left shr 16) and 0xFF) + ((right shr 16) and 0xFF)
            sumG += ((left shr 8) and 0xFF) + ((right shr 8) and 0xFF)
            sumB += (left and 0xFF) + (right and 0xFF)
            samples += 2
        }

        val bgR = (sumR / max(1L, samples)).toInt()
        val bgG = (sumG / max(1L, samples)).toInt()
        val bgB = (sumB / max(1L, samples)).toInt()

        val visited = BooleanArray(total)
        val isBg = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        val globalThreshold = 58.0
        val neighborThreshold = 24.0

        fun enqueueIfBg(idx: Int) {
            if (visited[idx]) return
            val c = pixels[idx]
            if (colorDistance(c, bgR, bgG, bgB) <= globalThreshold) {
                visited[idx] = true
                isBg[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until width) {
            enqueueIfBg(x)
            enqueueIfBg((height - 1) * width + x)
        }
        for (y in 0 until height) {
            enqueueIfBg(y * width)
            enqueueIfBg(y * width + (width - 1))
        }

        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % width
            val cy = cur / width
            val curColor = pixels[cur]
            val curR = (curColor shr 16) and 0xFF
            val curG = (curColor shr 8) and 0xFF
            val curB = curColor and 0xFF

            fun checkNeighbor(nx: Int, ny: Int) {
                val nIdx = ny * width + nx
                if (visited[nIdx]) return
                val nc = pixels[nIdx]
                val distToBg = colorDistance(nc, bgR, bgG, bgB)
                val distToCur = colorDistance(nc, curR, curG, curB)
                if (distToBg <= globalThreshold || distToCur <= neighborThreshold) {
                    visited[nIdx] = true
                    isBg[nIdx] = true
                    queue[tail++] = nIdx
                }
            }

            if (cx > 0) checkNeighbor(cx - 1, cy)
            if (cx + 1 < width) checkNeighbor(cx + 1, cy)
            if (cy > 0) checkNeighbor(cx, cy - 1)
            if (cy + 1 < height) checkNeighbor(cx, cy + 1)
        }

        // Build alpha mask with 3x3 feathering
        val rawAlpha = IntArray(total) { if (isBg[it]) 0 else 255 }
        val outPixels = IntArray(total)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                val alpha = if (x == 0 || y == 0 || x == width - 1 || y == height - 1) {
                    rawAlpha[idx]
                } else {
                    var sum = 0
                    for (dy in -1..1) {
                        val row = (y + dy) * width
                        sum += rawAlpha[row + x - 1] + rawAlpha[row + x] + rawAlpha[row + x + 1]
                    }
                    sum / 9
                }
                val orig = pixels[idx]
                val origA = (orig ushr 24) and 0xFF
                val finalA = (origA * alpha) / 255
                outPixels[idx] = (finalA shl 24) or (orig and 0x00FFFFFF)
            }
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, width, 0, 0, width, height)
        }
    }

    private fun compositeOnSolid(foreground: Bitmap, backgroundColor: Int): Bitmap {
        val result = Bitmap.createBitmap(foreground.width, foreground.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(backgroundColor)
        canvas.drawBitmap(foreground, 0f, 0f, null)
        return result
    }

    private fun colorDistance(color: Int, r2: Int, g2: Int, b2: Int): Double {
        val r1 = (color shr 16) and 0xFF
        val g1 = (color shr 8) and 0xFF
        val b1 = color and 0xFF
        val dr = abs(r1 - r2).toDouble()
        val dg = abs(g1 - g2).toDouble()
        val db = abs(b1 - b2).toDouble()
        // Weighted perceptual RGB distance
        return sqrt(0.30 * dr * dr + 0.59 * dg * dg + 0.11 * db * db)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
