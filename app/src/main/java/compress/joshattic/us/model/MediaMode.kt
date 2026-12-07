package compress.joshattic.us.model

import android.os.Build

enum class MediaType {
    VIDEO,
    PHOTO,
    PDF
}

enum class TargetSizeUnit(val label: String, val bytesPerUnit: Long) {
    KB("KB", 1024L),
    MB("MB", 1024L * 1024L)
}

enum class PhotoCompressionMode {
    QUALITY,
    TARGET_SIZE,
    LOSSLESS
}

enum class PhotoOutputFormat(
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val isLossless: Boolean,
    val supportsTransparency: Boolean
) {
    JPEG(
        displayName = "JPEG",
        extension = "jpg",
        mimeType = "image/jpeg",
        isLossless = false,
        supportsTransparency = false
    ),
    WEBP_LOSSY(
        displayName = "WebP",
        extension = "webp",
        mimeType = "image/webp",
        isLossless = false,
        supportsTransparency = true
    ),
    WEBP_LOSSLESS(
        displayName = "WebP Lossless",
        extension = "webp",
        mimeType = "image/webp",
        isLossless = true,
        supportsTransparency = true
    ),
    PNG(
        displayName = "PNG (Lossless)",
        extension = "png",
        mimeType = "image/png",
        isLossless = true,
        supportsTransparency = true
    );

    fun resolvedForApi(): PhotoOutputFormat {
        return if (this == WEBP_LOSSLESS && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            PNG
        } else {
            this
        }
    }
}

enum class PhotoBackgroundMode(val displayName: String) {
    KEEP("Keep"),
    REMOVE_TRANSPARENT("Transparent"),
    SOLID_WHITE("White"),
    SOLID_BLACK("Black")
}

enum class PdfCompressionMode {
    BALANCED,
    TARGET_SIZE,
    LOSSLESS
}
