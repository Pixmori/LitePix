package com.pixmori.litepix.app.data

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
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

enum class LanguagePreference(val tag: String?, val nativeLabel: String) {
    SYSTEM(null, "System"),
    ENGLISH("en", "English"),
    CHINESE("zh-CN", "简体中文"),
    INDONESIAN("id", "Bahasa Indonesia"),
    SPANISH("es", "Español")
}

enum class AlphaFlattenBackground(val label: String, val argb: Int?) {
    NONE("Transparent", null),
    BLACK("Black", 0xFF000000.toInt()),
    WHITE("White", 0xFFFFFFFF.toInt()),
    DARKROOM("Darkroom", 0xFF18181B.toInt())
}

enum class BatchNamingPattern(val label: String) {
    SUFFIX_LITE("{name}_lite"),
    LITEPIX_DATE_INDEX("LitePix_{date}_{nn}"),
    SUFFIX_COMPRESSED("{name}_min")
}

enum class RedactionStyle(val label: String) {
    MOSAIC("Mosaic"),
    DARKROOM_BAR("Dark Bar"),
    AMBER_BAR("Amber Bar")
}

enum class CropAspectRatio(val label: String, val ratio: Float?) {
    ORIGINAL("Orig", null),
    FREE("Free", null),
    SQUARE("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    WIDE_16_9("16:9", 16f / 9f),
    STORY_9_16("9:16", 9f / 16f)
}

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    fun normalized(): NormalizedCropRect {
        val l = minOf(left, right).coerceIn(0f, 1f - MIN_SPAN)
        val t = minOf(top, bottom).coerceIn(0f, 1f - MIN_SPAN)
        val r = maxOf(left, right).coerceIn(l + MIN_SPAN, 1f)
        val b = maxOf(top, bottom).coerceIn(t + MIN_SPAN, 1f)
        return NormalizedCropRect(l, t, r, b)
    }

    fun isFullImage(): Boolean = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f

    companion object {
        internal const val MIN_SPAN = 0.05f
    }
}

enum class MattingStyle(val label: String, val backgroundArgb: Int?, val primaryTextArgb: Int, val secondaryTextArgb: Int) {
    NONE("Off", null, 0, 0),
    GALLERY_WHITE("White", 0xFFF8F8FA.toInt(), 0xFF18181B.toInt(), 0xFF71717A.toInt()),
    OBSIDIAN_BLACK("Obsidian", 0xFF0B0B0D.toInt(), 0xFFFAFAFA.toInt(), 0xFFA1A1AA.toInt())
}

data class MattingConfig(
    val style: MattingStyle = MattingStyle.NONE,
    val showDate: Boolean = false,
    val customSignature: String = ""
)

@Serializable
data class RedactionBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val style: RedactionStyle = RedactionStyle.MOSAIC
) {
    fun normalized(): RedactionBox = copy(
        left = minOf(left, right).coerceIn(0f, 1f),
        top = minOf(top, bottom).coerceIn(0f, 1f),
        right = maxOf(left, right).coerceIn(0f, 1f),
        bottom = maxOf(top, bottom).coerceIn(0f, 1f)
    )

    fun isValid(): Boolean {
        val n = normalized()
        return (n.right - n.left) >= 0.015f && (n.bottom - n.top) >= 0.015f
    }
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
    val hasXmp: Boolean = false,
    val detailEntries: List<Pair<String, String>> = emptyList()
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
    val preserveColorProfile: Boolean = true,
    val redactions: List<RedactionBox> = emptyList()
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
    val maxOutputBytes: Long? = null,
    val alphaBackground: AlphaFlattenBackground = AlphaFlattenBackground.NONE,
    val namingPattern: BatchNamingPattern = BatchNamingPattern.SUFFIX_LITE,
    val cropAspect: CropAspectRatio = CropAspectRatio.ORIGINAL,
    val customCropRect: NormalizedCropRect? = null,
    val matting: MattingConfig = MattingConfig(),
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false
) {
    val normalizedRotation: Int
        get() = ((rotationDegrees % 360) + 360) % 360

    fun rotatedClockwise(): CompressionConfig = copy(
        // Rotation is stored before the mirror, which reverses its visible direction.
        rotationDegrees = (normalizedRotation + if (flipHorizontal) 270 else 90) % 360,
        customCropRect = null,
        activePreset = null
    )

    fun flippedHorizontally(): CompressionConfig = copy(
        flipHorizontal = !flipHorizontal,
        customCropRect = null,
        activePreset = null
    )
}

@Serializable
data class ExportRecord(
    val id: String,
    val fileName: String,
    val originalBytes: Long,
    val outputBytes: Long,
    val formatName: String,
    val exifScrubbed: Boolean,
    val timestampMillis: Long,
    val fileCount: Int = 1,
    val outputUri: String? = null,
    val mimeType: String? = null
)

@Serializable
data class DarkroomRecipe(
    val id: String,
    val name: String,
    val quality: Int,
    val maxEdgePx: Int?,
    val formatName: String,
    val stripExif: Boolean,
    val isDefault: Boolean = false,
    val keepCaptureDate: Boolean = false,
    val maxOutputBytes: Long? = null,
    val alphaBackgroundName: String = AlphaFlattenBackground.NONE.name,
    val namingPatternName: String = BatchNamingPattern.SUFFIX_LITE.name,
    val cropAspectName: String = CropAspectRatio.ORIGINAL.name,
    val mattingStyleName: String = MattingStyle.NONE.name,
    val mattingShowDate: Boolean = false,
    val mattingSignature: String = ""
) {
    fun resolveFormat(): OutputFormat =
        OutputFormat.entries.firstOrNull { it.name == formatName || it.label == formatName } ?: OutputFormat.WEBP

    fun resolveCropAspect(): CropAspectRatio =
        CropAspectRatio.entries.firstOrNull { it.name == cropAspectName } ?: CropAspectRatio.ORIGINAL

    fun resolveMattingStyle(): MattingStyle =
        MattingStyle.entries.firstOrNull { it.name == mattingStyleName } ?: MattingStyle.NONE

    fun toCompressionConfig(): CompressionConfig {
        val format = resolveFormat()
        val resolution = ResolutionOption.entries.firstOrNull { it.maxEdgePx == maxEdgePx }
            ?: ResolutionOption.ORIGINAL
        val alpha = AlphaFlattenBackground.entries.firstOrNull { it.name == alphaBackgroundName }
            ?: AlphaFlattenBackground.NONE
        val naming = BatchNamingPattern.entries.firstOrNull { it.name == namingPatternName }
            ?: BatchNamingPattern.SUFFIX_LITE
        val crop = resolveCropAspect()
        val mattingStyle = resolveMattingStyle()
        return CompressionConfig(
            quality = quality.coerceIn(15, 100),
            resolution = resolution,
            format = format,
            stripExif = stripExif,
            activePreset = null,
            keepCaptureDate = keepCaptureDate && format == OutputFormat.JPEG,
            maxOutputBytes = maxOutputBytes,
            alphaBackground = alpha,
            namingPattern = naming,
            cropAspect = crop,
            matting = MattingConfig(
                style = mattingStyle,
                showDate = mattingShowDate && mattingStyle != MattingStyle.NONE,
                customSignature = if (mattingStyle != MattingStyle.NONE) mattingSignature else ""
            )
        )
    }

    fun summaryLine(
        origLabel: String = "Orig",
        keepDateLabel: String = "Keep Date",
        stripExifLabel: String = "Strip EXIF",
        cropLabel: String? = null,
        mattingLabel: String? = null
    ): String {
        val format = resolveFormat()
        val parts = buildList {
            add(maxEdgePx?.let { "$it px" } ?: origLabel)
            add("${format.label} $quality%")
            add(if (keepCaptureDate && format == OutputFormat.JPEG) keepDateLabel else stripExifLabel)
            maxOutputBytes?.let { add("≤ ${ImageMath.formatByteSize(it)}") }
            val resolvedCrop = cropLabel ?: resolveCropAspect().takeIf { it != CropAspectRatio.ORIGINAL }?.label
            resolvedCrop?.let(::add)
            val resolvedMatting = mattingLabel ?: resolveMattingStyle().takeIf { it != MattingStyle.NONE }?.label
            resolvedMatting?.let(::add)
        }
        return parts.joinToString(" · ")
    }

    companion object {
        fun fromConfig(id: String, name: String, config: CompressionConfig): DarkroomRecipe = DarkroomRecipe(
            id = id,
            name = name.trim(),
            quality = config.quality,
            maxEdgePx = config.resolution.maxEdgePx,
            formatName = config.format.name,
            stripExif = config.stripExif,
            isDefault = false,
            keepCaptureDate = config.keepCaptureDate,
            maxOutputBytes = config.maxOutputBytes,
            alphaBackgroundName = config.alphaBackground.name,
            namingPatternName = config.namingPattern.name,
            cropAspectName = config.cropAspect.name,
            mattingStyleName = config.matting.style.name,
            mattingShowDate = config.matting.showDate,
            mattingSignature = config.matting.customSignature.trim()
        )
    }
}

object DarkroomRecords {
    const val MAX_RECORDS = 200
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun appendRecord(existing: List<ExportRecord>, record: ExportRecord): List<ExportRecord> =
        (listOf(record) + existing).take(MAX_RECORDS)

    fun totalSavedBytes(records: List<ExportRecord>): Long =
        records.sumOf { (it.originalBytes - it.outputBytes).coerceAtLeast(0L) }

    fun savingsByFormat(records: List<ExportRecord>): Map<String, Long> =
        records.groupBy { it.formatName }
            .mapValues { (_, group) -> totalSavedBytes(group) }
            .filterValues { it > 0L }

    fun encodeRecords(records: List<ExportRecord>): String = json.encodeToString(records.take(MAX_RECORDS))

    fun decodeRecords(raw: String?): List<ExportRecord> =
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString<List<ExportRecord>>(raw).take(MAX_RECORDS) }.getOrDefault(emptyList())

    fun encodeRecipes(recipes: List<DarkroomRecipe>): String = json.encodeToString(recipes)

    fun decodeRecipes(raw: String?): List<DarkroomRecipe> =
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString<List<DarkroomRecipe>>(raw) }.getOrDefault(emptyList())
}

object ImageMath {

    fun transformedDimensions(srcWidth: Int, srcHeight: Int, rotationDegrees: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 0 to 0
        val normalized = ((rotationDegrees % 360) + 360) % 360
        return if (normalized == 90 || normalized == 270) srcHeight to srcWidth else srcWidth to srcHeight
    }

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
        val (rotW, rotH) = transformedDimensions(srcWidth, srcHeight, config.rotationDegrees)
        val cropRect = calculateCropRect(rotW, rotH, config)
        val croppedW = ((cropRect.right - cropRect.left) * rotW).roundToInt().coerceIn(1, rotW)
        val croppedH = ((cropRect.bottom - cropRect.top) * rotH).roundToInt().coerceIn(1, rotH)
        val (targetW, targetH) = calculateTargetDimensions(croppedW, croppedH, config.resolution.maxEdgePx)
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

    fun formatOutputFileName(
        sourceDisplayName: String,
        format: OutputFormat,
        pattern: BatchNamingPattern,
        index: Int = 1,
        dateStamp: String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    ): String {
        val baseName = sourceDisplayName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.')
            .ifBlank { "litepix" }
        val safeIndex = index.coerceAtLeast(1).toString().padStart(2, '0')
        val stem = when (pattern) {
            BatchNamingPattern.SUFFIX_LITE -> "${baseName}_lite"
            BatchNamingPattern.LITEPIX_DATE_INDEX -> "LitePix_${dateStamp}_$safeIndex"
            BatchNamingPattern.SUFFIX_COMPRESSED -> "${baseName}_min"
        }
        return "$stem.${format.extension}"
    }

    internal fun pickerDisplayName(
        displayName: String,
        pickerId: String,
        dateTakenMillis: Long?,
        sourceKey: String
    ): String {
        // Photo Picker can expose a synthetic name formed from its media ID and extension.
        if (displayName.substringBeforeLast('.') != pickerId) return displayName

        val date = dateTakenMillis?.takeIf { it > 0 }?.let {
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(it))
        }
        val suffix = sourceKey.hashCode().toUInt().toString(16).padStart(8, '0')
        val stem = listOfNotNull("Photo", date, suffix).joinToString("_")
        return "$stem.${displayName.substringAfterLast('.', "jpg")}"
    }

    fun calculateCropRect(srcWidth: Int, srcHeight: Int, config: CompressionConfig): NormalizedCropRect {
        val adjustment = config.customCropRect
        val ratio = config.cropAspect.ratio
            ?: return if (config.cropAspect == CropAspectRatio.FREE) {
                adjustment?.normalized() ?: NormalizedCropRect()
            } else NormalizedCropRect()
        val centered = calculateCenteredCropRect(srcWidth, srcHeight, ratio)
        if (adjustment == null) return centered

        val width = centered.right - centered.left
        val height = centered.bottom - centered.top
        val left = ((adjustment.left + adjustment.right - width) / 2f).coerceIn(0f, 1f - width)
        val top = ((adjustment.top + adjustment.bottom - height) / 2f).coerceIn(0f, 1f - height)
        return NormalizedCropRect(left, top, left + width, top + height)
    }

    fun calculateCenteredCropRect(srcWidth: Int, srcHeight: Int, targetRatio: Float?): NormalizedCropRect {
        if (srcWidth <= 0 || srcHeight <= 0 || targetRatio == null || targetRatio <= 0f) {
            return NormalizedCropRect()
        }
        val srcRatio = srcWidth.toFloat() / srcHeight.toFloat()
        return if (srcRatio > targetRatio) {
            val cropW = targetRatio / srcRatio
            val margin = (1f - cropW) / 2f
            NormalizedCropRect(left = margin, top = 0f, right = 1f - margin, bottom = 1f)
        } else {
            val cropH = srcRatio / targetRatio
            val margin = (1f - cropH) / 2f
            NormalizedCropRect(left = 0f, top = margin, right = 1f, bottom = 1f - margin)
        }
    }

    // Use image-relative cells so preview and export obscure the same amount of detail.
    fun mosaicCellCount(span: Float, pixels: Int): Int = (span * 48).roundToInt().coerceIn(1, pixels)

    fun computeLuminanceBins(argbPixels: IntArray, binCount: Int = 48): List<Float> {
        if (argbPixels.isEmpty() || binCount <= 0) return emptyList()
        val counts = IntArray(binCount)
        for (pixel in argbPixels) {
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 255f)
            val bin = ((luma / 256f) * binCount).toInt().coerceIn(0, binCount - 1)
            counts[bin]++
        }
        val peak = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
        return counts.map { it.toFloat() / peak.toFloat() }
    }
}
