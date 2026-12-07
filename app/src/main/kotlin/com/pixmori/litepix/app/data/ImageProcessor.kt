package com.pixmori.litepix.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.math.sqrt

class OutputSizeLimitExceeded(val outputBytes: Long) : Exception("Image exceeds the output limit")

data class ExportOutcome(
    val outputUri: Uri,
    val outputFileName: String,
    val outputBytes: Long,
    val mimeType: String,
    val record: ExportRecord
)

object ImageProcessor {
    suspend fun cleanupStaleSharedCache(
        context: Context,
        maxAgeMillis: Long = 24L * 60 * 60 * 1000L
    ) = withContext(Dispatchers.IO) {
        val sharedDir = File(context.cacheDir, "shared")
        if (!sharedDir.isDirectory) return@withContext
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        sharedDir.listFiles()?.forEach { entry ->
            if (entry.name.startsWith("litepix-") && entry.lastModified() <= cutoff) {
                runCatching { entry.deleteRecursively() }
            }
        }
    }

    internal fun applyUserTransform(
        source: Bitmap,
        rotationDegrees: Int,
        flipHorizontal: Boolean
    ): Bitmap {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        if (normalized == 0 && !flipHorizontal) return source
        val matrix = Matrix()
        if (normalized != 0) matrix.postRotate(normalized.toFloat())
        if (flipHorizontal) matrix.postScale(-1f, 1f)
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    suspend fun compressionPreview(
        source: Bitmap,
        config: CompressionConfig,
        exifReport: ExifMetadataReport = ExifMetadataReport()
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            val transformed = applyUserTransform(source, config.normalizedRotation, config.flipHorizontal)
            val cropped = applyCrop(transformed, config)
            if (transformed !== source && cropped !== transformed) transformed.recycle()
            val (width, height) = ImageMath.calculateTargetDimensions(
                cropped.width, cropped.height, config.resolution.maxEdgePx
            )
            val scaled = Bitmap.createScaledBitmap(cropped, width, height, true)
            if (cropped !== source && cropped !== scaled) cropped.recycle()
            val flattened = flattenAlphaIfNeeded(scaled, config.alphaBackground)
            if (flattened !== scaled && scaled !== source) scaled.recycle()
            val framed = applyMattingFrame(flattened, config.matting, exifReport)
            if (framed !== flattened && flattened !== source) flattened.recycle()
            try {
                val buffer = ByteArrayOutputStream()
                if (!framed.compress(resolveCompressFormat(config.format), config.quality, buffer)) {
                    return@withContext null
                }
                val bytes = buffer.toByteArray()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } finally {
                if (framed !== source) framed.recycle()
            }
        }

    suspend fun computeLuminanceHistogram(source: Bitmap, binCount: Int = 48): List<Float> =
        withContext(Dispatchers.IO) {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) return@withContext emptyList()
            val (w, h) = ImageMath.calculateTargetDimensions(source.width, source.height, 192)
            val sample = if (w < source.width || h < source.height) {
                Bitmap.createScaledBitmap(source, w, h, true)
            } else {
                source
            }
            try {
                val pixels = IntArray(sample.width * sample.height)
                sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
                ImageMath.computeLuminanceBins(pixels, binCount)
            } finally {
                if (sample !== source) sample.recycle()
            }
        }

    private val gpsTags = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_GPS_SATELLITES,
        ExifInterface.TAG_GPS_STATUS,
        ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_DOP,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_DIFFERENTIAL,
        ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE,
        ExifInterface.TAG_GPS_DEST_DISTANCE_REF
    )

    private val deviceTags = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_LENS_SERIAL_NUMBER,
        ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_CAMERA_OWNER_NAME,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_MAKER_NOTE,
        ExifInterface.TAG_IMAGE_UNIQUE_ID,
        ExifInterface.TAG_USER_COMMENT
    )

    private val timestampTags = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED
    )

    private val inspectedTags = gpsTags + deviceTags + timestampTags + listOf(
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_COLOR_SPACE,
        ExifInterface.TAG_XMP
    )

    suspend fun inspectImage(context: Context, uri: Uri): QueuedPhoto = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "photo_${System.currentTimeMillis()}.jpg"
        var sizeBytes = 0L

        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        val pickerId = uri.lastPathSegment
        if (uri.authority == MediaStore.AUTHORITY && uri.pathSegments.firstOrNull() == "picker" &&
            pickerId != null && displayName.substringBeforeLast('.') == pickerId
        ) {
            val dateTaken = runCatching {
                resolver.query(uri, arrayOf(MediaStore.PickerMediaColumns.DATE_TAKEN), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null }
            }.getOrNull()
            displayName = ImageMath.pickerDisplayName(displayName, pickerId, dateTaken, uri.toString())
        }

        if (sizeBytes <= 0L) {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0L) sizeBytes = afd.length
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        check(rawW > 0 && rawH > 0) { "Unable to read image dimensions" }
        val exifReport = readExifReport(context, uri)
        val isSwapped = exifReport.orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifReport.orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifReport.orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifReport.orientation == ExifInterface.ORIENTATION_TRANSVERSE

        QueuedPhoto(
            uriString = uri.toString(),
            displayName = displayName,
            sizeBytes = sizeBytes,
            width = if (isSwapped) rawH else rawW,
            height = if (isSwapped) rawW else rawH,
            exifReport = exifReport
        )
    }

    suspend fun loadOrientedPreview(
        context: Context,
        uri: Uri,
        maxEdge: Int = 1080
    ): Bitmap? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        val orientation = readExifReport(context, uri).orientation

        val (targetW, targetH) = ImageMath.calculateTargetDimensions(bounds.outWidth, bounds.outHeight, maxEdge)
        val sample = ImageMath.calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetW, targetH)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@withContext null

        scaleDown(applyExifOrientation(decoded, orientation), maxEdge)
    }

    suspend fun compressAndExport(
        context: Context,
        photo: QueuedPhoto,
        config: CompressionConfig,
        saveToGallery: Boolean,
        batchIndex: Int = 1
    ): ExportOutcome = withContext(Dispatchers.IO) {
        val uri = Uri.parse(photo.uriString)
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        check(rawW > 0 && rawH > 0) { "Unable to read image dimensions" }
        // Leave heap room for the decoded, rotated, resized, and preview bitmaps.
        val pixelBudget = (Runtime.getRuntime().maxMemory() / 32).coerceIn(1L, 16_000_000L)
        val safeEdge = (maxOf(rawW, rawH) *
            sqrt(pixelBudget.toDouble() / (rawW.toLong() * rawH)).coerceAtMost(1.0))
            .toInt().coerceAtLeast(1)
        val requestedEdge = config.resolution.maxEdgePx ?: if (config.maxOutputBytes != null) 4096 else safeEdge
        val maxEdge = minOf(requestedEdge, safeEdge)
        val (targetW, targetH) = ImageMath.calculateTargetDimensions(rawW, rawH, maxEdge)
        var sample = ImageMath.calculateInSampleSize(rawW, rawH, targetW, targetH)
        while (((rawW.toLong() + sample - 1) / sample) *
            ((rawH.toLong() + sample - 1) / sample) > pixelBudget) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: error("Unable to decode image: ${photo.displayName}")

        val outName = ImageMath.formatOutputFileName(
            sourceDisplayName = photo.displayName,
            format = config.format,
            pattern = config.namingPattern,
            index = batchIndex
        )
        val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val oriented = applyExifOrientation(decoded, photo.exifReport.orientation)
        val transformed = applyUserTransform(oriented, config.normalizedRotation, config.flipHorizontal)
        if (transformed !== oriented) oriented.recycle()
        val cropped = applyCrop(transformed, config)
        if (cropped !== transformed) transformed.recycle()
        val scaled = scaleDown(cropped, maxEdge)
        val flattened = flattenAlphaIfNeeded(scaled, config.alphaBackground)
        if (flattened !== scaled) scaled.recycle()
        val finalBitmap = applyMattingFrame(flattened, config.matting, photo.exifReport)
        if (finalBitmap !== flattened) flattened.recycle()
        val tempFile = try {
            if (saveToGallery) File.createTempFile("litepix-", ".${config.format.extension}", sharedDir)
            else File(Files.createTempDirectory(sharedDir.toPath(), "litepix-").toFile(), outName)
        } catch (exception: Exception) {
            finalBitmap.recycle()
            throw exception
        }

        var keepForSharing = false
        try {
            try {
                val format = resolveCompressFormat(config.format)
                val preferredQuality = config.quality.coerceIn(10, 100)
                val limit = config.maxOutputBytes
                fun encode(bitmap: Bitmap, quality: Int) {
                    coroutineContext.ensureActive()
                    FileOutputStream(tempFile).use {
                        check(bitmap.compress(format, quality, it)) { "Failed to compress ${photo.displayName}" }
                    }
                    if (config.format == OutputFormat.JPEG && (!config.stripExif || config.keepCaptureDate)) {
                        copySafeMetadata(context, uri, tempFile, dateOnly = config.stripExif)
                    }
                }
                if (limit == null) {
                    encode(finalBitmap, preferredQuality)
                } else {
                    encodeWithinLimit(finalBitmap, config.format, preferredQuality, limit, tempFile, ::encode)
                }
            } finally {
                finalBitmap.recycle()
            }

            val outBytes = tempFile.length()
            val exportUri = if (saveToGallery) {
                writeToMediaStore(context, tempFile, outName, config.format.mimeType)
            } else {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile)
                    .also { keepForSharing = true }
            }
            ExportOutcome(
                outputUri = exportUri,
                outputFileName = outName,
                outputBytes = outBytes,
                mimeType = config.format.mimeType,
                record = ExportRecord(
                    id = UUID.randomUUID().toString(),
                    fileName = outName,
                    originalBytes = photo.sizeBytes,
                    outputBytes = outBytes,
                    formatName = config.format.label,
                    exifScrubbed = config.stripExif && !config.keepCaptureDate,
                    timestampMillis = System.currentTimeMillis(),
                    outputUri = if (saveToGallery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        exportUri.toString()
                    } else null,
                    mimeType = config.format.mimeType
                )
            )
        } finally {
            if (!keepForSharing) {
                tempFile.delete()
                if (!saveToGallery) tempFile.parentFile?.delete()
            }
        }
    }

    private fun applyCrop(source: Bitmap, config: CompressionConfig): Bitmap {
        val rect = ImageMath.calculateCropRect(source.width, source.height, config)
        val left = (rect.left * source.width).roundToInt().coerceIn(0, source.width - 1)
        val top = (rect.top * source.height).roundToInt().coerceIn(0, source.height - 1)
        val width = ((rect.right - rect.left) * source.width).roundToInt().coerceIn(1, source.width - left)
        val height = ((rect.bottom - rect.top) * source.height).roundToInt().coerceIn(1, source.height - top)
        if (left == 0 && top == 0 && width == source.width && height == source.height) return source
        return Bitmap.createBitmap(source, left, top, width, height)
    }

    private fun applyMattingFrame(
        source: Bitmap,
        matting: MattingConfig,
        exifReport: ExifMetadataReport
    ): Bitmap {
        val bgColor = matting.style.backgroundArgb ?: return source
        val minEdge = minOf(source.width, source.height)
        val sidePad = (minEdge * 0.045f).roundToInt().coerceIn(14, 72)
        val bottomPad = (sidePad * 2.5f).roundToInt().coerceIn(44, 180)
        val outW = source.width + sidePad * 2
        val outH = source.height + sidePad + bottomPad
        val framed = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(framed)
        canvas.drawColor(bgColor)
        canvas.drawBitmap(source, sidePad.toFloat(), sidePad.toFloat(), null)

        val primaryText = matting.customSignature.trim().ifEmpty {
            exifReport.deviceSummary ?: "LITEPIX DARKROOM"
        }
        val secondaryParts = buildList {
            exifReport.exposureSummary?.let(::add)
            if (matting.showDate) exifReport.captureTimestamp?.take(10)?.let(::add)
            if (isEmpty()) add("${source.width} × ${source.height}")
        }
        val secondaryText = secondaryParts.joinToString("  ·  ")

        val titleSize = (bottomPad * 0.25f).coerceIn(11f, 36f)
        val metaSize = (bottomPad * 0.20f).coerceIn(9f, 28f)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = matting.style.primaryTextArgb
            textSize = titleSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = matting.style.secondaryTextArgb
            textSize = metaSize
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        val baselineY = source.height + sidePad + (bottomPad * 0.58f)
        val meta = TextUtils.ellipsize(secondaryText, metaPaint, source.width / 2f, TextUtils.TruncateAt.END).toString()
        val gap = if (meta.isEmpty()) 0 else sidePad
        val titleWidth = (source.width - metaPaint.measureText(meta) - gap).coerceAtLeast(0f)
        val title = TextUtils.ellipsize(primaryText, titlePaint, titleWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(title, sidePad.toFloat(), baselineY, titlePaint)
        canvas.drawText(meta, (outW - sidePad).toFloat(), baselineY, metaPaint)
        return framed
    }

    internal fun applyRedactions(source: Bitmap, redactions: List<RedactionBox>): Bitmap {
        if (redactions.isEmpty()) return source
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val samplePaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val mosaicPaint = Paint().apply {
            isFilterBitmap = false
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        redactions.forEach { raw ->
            val box = raw.normalized()
            val left = (box.left * output.width).roundToInt().coerceIn(0, output.width - 1)
            val top = (box.top * output.height).roundToInt().coerceIn(0, output.height - 1)
            val right = (box.right * output.width).roundToInt().coerceIn(left + 1, output.width)
            val bottom = (box.bottom * output.height).roundToInt().coerceIn(top + 1, output.height)
            val width = right - left
            val height = bottom - top
            when (box.style) {
                RedactionStyle.MOSAIC -> {
                    val sampleW = ImageMath.mosaicCellCount(box.right - box.left, width)
                    val sampleH = ImageMath.mosaicCellCount(box.bottom - box.top, height)
                    val bounds = Rect(left, top, right, bottom)
                    val tiny = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(tiny).drawBitmap(output, bounds, Rect(0, 0, sampleW, sampleH), samplePaint)
                        canvas.drawBitmap(tiny, null, bounds, mosaicPaint)
                    } finally {
                        tiny.recycle()
                    }
                }
                RedactionStyle.DARKROOM_BAR -> {
                    fillPaint.color = 0xFF0B0B0D.toInt()
                    canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), fillPaint)
                }
                RedactionStyle.AMBER_BAR -> {
                    fillPaint.color = 0xFFE5A93C.toInt()
                    canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), fillPaint)
                }
            }
        }
        return output
    }

    private fun flattenAlphaIfNeeded(source: Bitmap, background: AlphaFlattenBackground): Bitmap {
        val bgColor = background.argb ?: return source
        if (!source.hasAlpha()) return source
        val flattened = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flattened)
        canvas.drawColor(bgColor)
        canvas.drawBitmap(source, 0f, 0f, null)
        return flattened
    }

    private fun encodeWithinLimit(
        source: Bitmap,
        format: OutputFormat,
        preferredQuality: Int,
        limit: Long,
        file: File,
        encode: (Bitmap, Int) -> Unit
    ) {
        require(limit > 0)
        var edge = maxOf(source.width, source.height)
        val minimumEdge = minOf(edge, 64)
        val minimumQuality = minOf(preferredQuality, 15)
        while (true) {
            val (width, height) = ImageMath.calculateTargetDimensions(source.width, source.height, edge)
            val bitmap = Bitmap.createScaledBitmap(source, width, height, true)
            try {
                var quality = preferredQuality
                while (true) {
                    encode(bitmap, quality)
                    if (file.length() <= limit) return
                    if (format == OutputFormat.PNG || quality <= minimumQuality) break
                    quality = (quality - 10).coerceAtLeast(minimumQuality)
                }
            } finally {
                if (bitmap !== source) bitmap.recycle()
            }
            if (edge == minimumEdge) throw OutputSizeLimitExceeded(file.length())
            val scale = sqrt(limit.toDouble() / file.length()).coerceIn(0.5, 0.85)
            edge = (edge * scale).toInt().coerceAtLeast(minimumEdge)
        }
    }

    suspend fun savePrepared(context: Context, prepared: ExportOutcome): ExportOutcome = withContext(Dispatchers.IO) {
        val cache = File.createTempFile("litepix-copy-", ".tmp", context.cacheDir)
        try {
            checkNotNull(context.contentResolver.openInputStream(prepared.outputUri)) { "Prepared output is missing" }.use { input ->
                cache.outputStream().use { input.copyTo(it) }
            }
            check(cache.length() == prepared.outputBytes) { "Prepared output size changed" }
            val uri = writeToMediaStore(context, cache, prepared.outputFileName, prepared.mimeType)
            prepared.copy(
                outputUri = uri,
                record = prepared.record.copy(
                    outputUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) uri.toString() else null,
                    mimeType = prepared.mimeType
                )
            )
        } finally {
            cache.delete()
        }
    }

    suspend fun scrubExifAndExport(
        context: Context,
        photo: QueuedPhoto,
        selection: ScrubSelection,
        saveToGallery: Boolean
    ): ExportOutcome = withContext(Dispatchers.IO) {
        val uri = Uri.parse(photo.uriString)
        val resolver = context.contentResolver
        val sourceMime = resolver.getType(uri)
        val isJpeg = sourceMime.equals("image/jpeg", ignoreCase = true) ||
            photo.displayName.endsWith(".jpg", ignoreCase = true) ||
            photo.displayName.endsWith(".jpeg", ignoreCase = true)
        val isPng = sourceMime.equals("image/png", ignoreCase = true) ||
            photo.displayName.endsWith(".png", ignoreCase = true)

        val baseName = photo.displayName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.').ifBlank { "litepix" }
        val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }

        val outExt: String
        val outMime: String
        val tempDir = Files.createTempDirectory(sharedDir.toPath(), "litepix-").toFile()
        var shared = false
        try {
            val tempFile: File

            if (isJpeg && selection.preserveColorProfile && selection.redactions.isEmpty()) {
                outExt = "jpg"
                outMime = "image/jpeg"
                tempFile = File(tempDir, "${baseName}_clean.$outExt")
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Unable to open image stream")

                val exif = ExifInterface(tempFile.absolutePath)
                if (selection.stripGps) {
                    gpsTags.forEach { exif.setAttribute(it, null) }
                }
                if (selection.stripDevice) {
                    deviceTags.forEach { exif.setAttribute(it, null) }
                }
                if (selection.stripTimestamp) {
                    timestampTags.forEach { exif.setAttribute(it, null) }
                }
                check(!exif.hasAttribute(ExifInterface.TAG_XMP)) { "XMP requires full re-encode" }
                exif.saveAttributes()
                if (selection.stripGps) {
                    val savedExif = ExifInterface(tempFile.absolutePath)
                    check(gpsTags.none(savedExif::hasAttribute)) { "GPS metadata remains in the clean copy" }
                }
            } else {
                outExt = when {
                    isJpeg -> "jpg"
                    isPng -> "png"
                    else -> "webp"
                }
                outMime = when {
                    isJpeg -> "image/jpeg"
                    isPng -> "image/png"
                    else -> "image/webp"
                }
                tempFile = File(tempDir, "${baseName}_clean.$outExt")
                val oriented = loadOrientedPreview(context, uri, maxEdge = 4096)
                    ?: error("Unable to decode ${photo.displayName}")
                val processed = applyRedactions(oriented, selection.redactions)
                if (processed !== oriented) oriented.recycle()
                try {
                    FileOutputStream(tempFile).use { fos ->
                        val format = when {
                            isJpeg -> Bitmap.CompressFormat.JPEG
                            isPng -> Bitmap.CompressFormat.PNG
                            else -> resolveCompressFormat(OutputFormat.WEBP)
                        }
                        val quality = if (isPng) 100 else 95
                        check(processed.compress(format, quality, fos)) { "Unable to encode clean copy" }
                    }
                } finally {
                    processed.recycle()
                }
            }

            val outName = tempFile.name
            val outBytes = tempFile.length()
            val exportUri = if (saveToGallery) {
                writeToMediaStore(context, tempFile, outName, outMime)
            } else {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile).also { shared = true }
            }

            ExportOutcome(
                outputUri = exportUri,
                outputFileName = outName,
                outputBytes = outBytes,
                mimeType = outMime,
                record = ExportRecord(
                    id = UUID.randomUUID().toString(),
                    fileName = outName,
                    originalBytes = photo.sizeBytes,
                    outputBytes = outBytes,
                    formatName = "EXIF",
                    exifScrubbed = true,
                    timestampMillis = System.currentTimeMillis(),
                    fileCount = 1,
                    outputUri = if (saveToGallery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        exportUri.toString()
                    } else null,
                    mimeType = outMime
                )
            )
        } finally {
            if (!shared) tempDir.deleteRecursively()
        }
    }

    private fun readExifReport(context: Context, uri: Uri): ExifMetadataReport {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val latLong = exif.latLong
                val altitude = exif.getAltitude(Double.NaN).takeIf { !it.isNaN() }
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                val timestamp = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                val orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )

                val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, Double.NaN)
                    .takeIf { !it.isNaN() && it > 0 }
                    ?.let { "${it.roundToInt()}mm" }
                val fNumber = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, Double.NaN)
                    .takeIf { !it.isNaN() && it > 0 }
                    ?.let { String.format(Locale.US, "f/%.1f", it) }
                val exposureTime = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, Double.NaN)
                    .takeIf { !it.isNaN() && it > 0 }
                    ?.let { secs ->
                        if (secs < 1.0) "1/${(1.0 / secs).roundToInt()}s"
                        else String.format(Locale.US, "%.1fs", secs)
                    }
                val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    ?.let { "ISO $it" }

                val exposureSummary = listOfNotNull(focal, fNumber, exposureTime, iso)
                    .joinToString(" · ")
                    .ifBlank { null }

                val colorSpace = when (exif.getAttributeInt(ExifInterface.TAG_COLOR_SPACE, -1)) {
                    1 -> "sRGB"
                    65535 -> "Uncalibrated / Display P3"
                    else -> null
                }

                val details = inspectedTags.mapNotNull { tag ->
                    val value = if (tag == ExifInterface.TAG_MAKER_NOTE || tag == ExifInterface.TAG_XMP) {
                        exif.getAttributeBytes(tag)?.let { ImageMath.formatByteSize(it.size.toLong()) }
                    } else {
                        exif.getAttribute(tag)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    value?.let { tag to it }
                }

                ExifMetadataReport(
                    latitude = latLong?.getOrNull(0),
                    longitude = latLong?.getOrNull(1),
                    altitudeMeters = altitude,
                    cameraMake = make,
                    cameraModel = model,
                    captureTimestamp = timestamp,
                    exposureSummary = exposureSummary,
                    colorSpace = colorSpace,
                    orientation = orientation,
                    populatedTagCount = details.size,
                    hasXmp = exif.hasAttribute(ExifInterface.TAG_XMP),
                    detailEntries = details
                )
            } ?: ExifMetadataReport()
        }.getOrDefault(ExifMetadataReport())
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    private fun copySafeMetadata(context: Context, sourceUri: Uri, targetFile: File, dateOnly: Boolean) {
        runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val src = ExifInterface(input)
                val dst = ExifInterface(targetFile.absolutePath)
                val tags = if (dateOnly) timestampTags else listOf(
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_MAKE,
                    ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_FOCAL_LENGTH,
                    ExifInterface.TAG_F_NUMBER,
                    ExifInterface.TAG_EXPOSURE_TIME,
                    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY
                )
                tags.forEach { tag ->
                    src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
                }
                dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                dst.saveAttributes()
            }
        }
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int?): Bitmap {
        val (width, height) = ImageMath.calculateTargetDimensions(bitmap.width, bitmap.height, maxEdge)
        if (width == bitmap.width && height == bitmap.height) return bitmap
        return try {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        } finally {
            bitmap.recycle()
        }
    }

    private fun resolveCompressFormat(format: OutputFormat): Bitmap.CompressFormat {
        return when (format) {
            OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            OutputFormat.PNG -> Bitmap.CompressFormat.PNG
            OutputFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun writeToMediaStore(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): Uri {
        val resolver = context.contentResolver
        val scopedStorage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (scopedStorage) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LitePix")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val album = File(pictures, "LitePix")
                check(album.isDirectory || album.mkdirs()) { "Unable to create LitePix album" }
                val fileName = "${UUID.randomUUID().toString().take(8)}_${displayName.substringAfterLast('/').substringAfterLast('\\')}"
                put(MediaStore.Images.Media.DATA, File(album, fileName).absolutePath)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore insert failed")
        var published = false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("MediaStore stream open failed")
            if (scopedStorage) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) == 1) { "MediaStore publish failed" }
            }
            published = true
            return uri
        } finally {
            if (!published) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
