package com.pixmori.litepix.app.data

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class OutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val estimationMultiplier: Double
) {
    WEBP("WebP", "webp", "image/webp", 0.72),
    JPEG("JPEG", "jpg", "image/jpeg", 1.0),
    PNG("PNG", "png", "image/png", 2.4)
}

enum class ResolutionOption(val label: String, val maxEdgePx: Int?) {
    ORIGINAL("Orig", null),
    MAX_1920("1920", 1920),
    MAX_1440("1440", 1440),
    MAX_1200("1200", 1200),
    MAX_1080("1080", 1080)
}

enum class TargetPreset(
    val label: String,
    val quality: Int,
    val resolution: ResolutionOption,
    val format: OutputFormat
) {
    UNDER_200KB("<200KB", 55, ResolutionOption.MAX_1080, OutputFormat.WEBP),
    UNDER_500KB("<500KB", 72, ResolutionOption.MAX_1440, OutputFormat.WEBP),
    BALANCED("Balanced", 80, ResolutionOption.MAX_1920, OutputFormat.WEBP),
    ARCHIVE("Archive", 92, ResolutionOption.ORIGINAL, OutputFormat.JPEG)
}

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    DARK("Obsidian Dark"),
    LIGHT("Gallery Light")
}

data class ExifMetadataReport(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double? = null,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val captureTimestamp: String? = null,
    val exposureSummary: String? = null,
    val colorSpace: String? = null,
    val orientation: Int = 1,
    val populatedTagCount: Int = 0,
    val hasXmp: Boolean = false
) {
    val hasGps: Boolean
        get() = latitude != null && longitude != null

    val hasSensitiveMetadata: Boolean
        get() = hasGps || cameraModel != null || captureTimestamp != null || populatedTagCount > 0

    val deviceSummary: String?
        get() = listOfNotNull(cameraMake?.trim(), cameraModel?.trim())
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .ifBlank { null }

    val formattedCoordinates: String?
        get() {
            val lat = latitude ?: return null
            val lng = longitude ?: return null
            val latDir = if (lat >= 0) "N" else "S"
            val lngDir = if (lng >= 0) "E" else "W"
            return String.format(
                Locale.US,
                "%.4f\u00B0 %s, %.4f\u00B0 %s",
                kotlin.math.abs(lat),
                latDir,
                kotlin.math.abs(lng),
                lngDir
            )
        }
}

data class ScrubSelection(
    val stripGps: Boolean = true,
    val stripDevice: Boolean = true,
    val stripTimestamp: Boolean = true,
    val preserveColorProfile: Boolean = true
)

data class QueuedPhoto(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val exifReport: ExifMetadataReport
)

data class CompressionConfig(
    val quality: Int = 80,
    val resolution: ResolutionOption = ResolutionOption.MAX_1920,
    val format: OutputFormat = OutputFormat.WEBP,
    val stripExif: Boolean = true,
    val activePreset: TargetPreset? = TargetPreset.BALANCED,
    val keepCaptureDate: Boolean = false,
    val maxOutputBytes: Long? = null
)

@Serializable
data class ExportRecord(
    val id: String,
    val fileName: String,
    val originalBytes: Long,
    val outputBytes: Long,
    val formatName: String,
    val exifScrubbed: Boolean,
    val timestampMillis: Long,
    val fileCount: Int = 1
)

@Serializable
data class DarkroomRecipe(
    val id: String,
    val name: String,
    val quality: Int,
    val maxEdgePx: Int?,
    val formatName: String,
    val stripExif: Boolean,
    val isDefault: Boolean = false
)

object ImageMath {

    fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (
                (halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    fun calculateTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxEdgePx: Int?
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 0 to 0
        if (maxEdgePx == null || maxEdgePx <= 0) return srcWidth to srcHeight
        val longest = max(srcWidth, srcHeight)
        if (longest <= maxEdgePx) return srcWidth to srcHeight
        val ratio = maxEdgePx.toDouble() / longest.toDouble()
        val targetW = max(1, (srcWidth * ratio).roundToInt())
        val targetH = max(1, (srcHeight * ratio).roundToInt())
        return targetW to targetH
    }

    fun estimateOutputBytes(
        originalBytes: Long,
        srcWidth: Int,
        srcHeight: Int,
        config: CompressionConfig
    ): Long {
        if (originalBytes <= 0L || srcWidth <= 0 || srcHeight <= 0) return 0L
        val (targetW, targetH) = calculateTargetDimensions(srcWidth, srcHeight, config.resolution.maxEdgePx)
        val srcPixels = srcWidth.toDouble() * srcHeight.toDouble()
        val targetPixels = targetW.toDouble() * targetH.toDouble()
        val areaScale = min(1.0, (targetPixels / srcPixels).pow(0.92))
        val clampedQuality = config.quality.coerceIn(10, 100)
        val qualityFactor = when (config.format) {
            OutputFormat.PNG -> 0.56
            OutputFormat.WEBP, OutputFormat.JPEG -> 0.12 + (clampedQuality / 100.0) * 0.45
        }
        val estimated = (originalBytes * areaScale * qualityFactor * config.format.estimationMultiplier).roundToLong()
        return max(16_384L, estimated)
    }

    fun savingsPercent(originalBytes: Long, outputBytes: Long): Float {
        if (originalBytes <= 0L) return 0f
        val delta = originalBytes - outputBytes
        if (delta <= 0L) return 0f
        return ((delta.toDouble() / originalBytes.toDouble()) * 100.0).toFloat()
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        return when {
            bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%d KB", (bytes / 1_024.0).roundToInt())
            else -> "$bytes B"
        }
    }
}
