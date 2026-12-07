package com.pixmori.litepix.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageModelsTest {

    @Test
    fun calculateInSampleSize_downsamplesOversizedBitmapByPowerOfTwo() {
        val sample = ImageMath.calculateInSampleSize(
            srcWidth = 4032,
            srcHeight = 3024,
            reqWidth = 1080,
            reqHeight = 1080
        )
        assertEquals(2, sample)
    }

    @Test
    fun calculateTargetDimensions_preservesAspectRatioWithoutUpscaling() {
        val (w, h) = ImageMath.calculateTargetDimensions(4032, 3024, 1920)
        assertEquals(1920, w)
        assertEquals(1440, h)

        val (origW, origH) = ImageMath.calculateTargetDimensions(800, 600, 1920)
        assertEquals(800, origW)
        assertEquals(600, origH)
    }

    @Test
    fun estimateOutputBytes_reflectsResolutionAndFormatOrder() {
        val webpSmall = ImageMath.estimateOutputBytes(
            originalBytes = 4_280_000L,
            srcWidth = 4032,
            srcHeight = 3024,
            config = CompressionConfig(
                quality = 80,
                resolution = ResolutionOption.MAX_1080,
                format = OutputFormat.WEBP
            )
        )
        val jpegLarge = ImageMath.estimateOutputBytes(
            originalBytes = 4_280_000L,
            srcWidth = 4032,
            srcHeight = 3024,
            config = CompressionConfig(
                quality = 90,
                resolution = ResolutionOption.ORIGINAL,
                format = OutputFormat.JPEG
            )
        )
        assertTrue(webpSmall < jpegLarge)
    }

    @Test
    fun formatByteSize_formatsBytesKbAndMbCleanly() {
        assertEquals("0 B", ImageMath.formatByteSize(0L))
        assertEquals("342 KB", ImageMath.formatByteSize(350_208L))
        assertEquals("4.08 MB", ImageMath.formatByteSize(4_280_000L))
    }

    @Test
    fun exifReport_formatsGpsAndFlagsSensitivity() {
        val exposed = ExifMetadataReport(
            latitude = 31.2304,
            longitude = -121.4737,
            cameraMake = "Google",
            cameraModel = "Pixel 9 Pro",
            populatedTagCount = 12
        )
        assertTrue(exposed.hasGps)
        assertTrue(exposed.hasSensitiveMetadata)
        assertEquals("31.2304\u00B0 N, 121.4737\u00B0 W", exposed.formattedCoordinates)
        assertEquals("Google Pixel 9 Pro", exposed.deviceSummary)

        val clean = ExifMetadataReport()
        assertFalse(clean.hasGps)
        assertFalse(clean.hasSensitiveMetadata)
    }

    @Test
    fun formatOutputFileName_appliesNamingPatternsAndExtensions() {
        assertEquals(
            "vacation_lite.webp",
            ImageMath.formatOutputFileName("vacation.jpg", OutputFormat.WEBP, BatchNamingPattern.SUFFIX_LITE)
        )
        assertEquals(
            "LitePix_20261204_03.jpg",
            ImageMath.formatOutputFileName(
                "IMG_1003.HEIC",
                OutputFormat.JPEG,
                BatchNamingPattern.LITEPIX_DATE_INDEX,
                index = 3,
                dateStamp = "20261204"
            )
        )
        assertEquals(
            "receipt_min.png",
            ImageMath.formatOutputFileName("folder/receipt.png", OutputFormat.PNG, BatchNamingPattern.SUFFIX_COMPRESSED)
        )
    }

    @Test
    fun darkroomRecipe_roundTripsConfigAndSerialization() {
        val originalConfig = CompressionConfig(
            quality = 74,
            resolution = ResolutionOption.MAX_1440,
            format = OutputFormat.JPEG,
            stripExif = true,
            activePreset = null,
            keepCaptureDate = true,
            maxOutputBytes = 400L * 1024,
            alphaBackground = AlphaFlattenBackground.WHITE,
            namingPattern = BatchNamingPattern.LITEPIX_DATE_INDEX,
            cropAspect = CropAspectRatio.PORTRAIT_4_5,
            matting = MattingConfig(
                style = MattingStyle.OBSIDIAN_BLACK,
                showDate = true,
                customSignature = "Pixmori Studio"
            )
        )
        val recipe = DarkroomRecipe.fromConfig("r1", "Portfolio JPEG", originalConfig)
        val decoded = Json.decodeFromString<DarkroomRecipe>(Json.encodeToString(recipe))
        assertEquals(originalConfig, decoded.toCompressionConfig())
        assertTrue(decoded.summaryLine().contains("1440 px"))
        assertTrue(decoded.summaryLine().contains("JPEG 74%"))
        assertTrue(decoded.summaryLine().contains("4:5"))
        assertTrue(decoded.summaryLine().contains("Obsidian"))
    }

    @Test
    fun darkroomRecipe_decodesLegacyJsonWithoutCropOrMattingFields() {
        val legacyJson = """
            [{"id":"old","name":"Legacy","quality":82,"maxEdgePx":1920,"formatName":"WEBP","stripExif":true}]
        """.trimIndent()
        val decoded = DarkroomRecords.decodeRecipes(legacyJson)
        assertEquals(1, decoded.size)
        val config = decoded.first().toCompressionConfig()
        assertEquals(CropAspectRatio.ORIGINAL, config.cropAspect)
        assertEquals(MattingStyle.NONE, config.matting.style)
        assertEquals(82, config.quality)
    }

    @Test
    fun estimateOutputBytes_reflectsCropReductionAndRotation() {
        val uncropped = ImageMath.estimateOutputBytes(
            originalBytes = 5_000_000L,
            srcWidth = 4000,
            srcHeight = 3000,
            config = CompressionConfig(resolution = ResolutionOption.ORIGINAL, format = OutputFormat.JPEG)
        )
        val cropped = ImageMath.estimateOutputBytes(
            originalBytes = 5_000_000L,
            srcWidth = 4000,
            srcHeight = 3000,
            config = CompressionConfig(
                resolution = ResolutionOption.ORIGINAL,
                format = OutputFormat.JPEG,
                cropAspect = CropAspectRatio.FREE,
                customCropRect = NormalizedCropRect(0.25f, 0.25f, 0.75f, 0.75f)
            )
        )
        assertTrue(cropped < uncropped)

        assertEquals(3000 to 4000, ImageMath.transformedDimensions(4000, 3000, 90))
        assertEquals(4000 to 3000, ImageMath.transformedDimensions(4000, 3000, 180))
        assertEquals(3000 to 4000, ImageMath.transformedDimensions(4000, 3000, 270))
    }

    @Test
    fun compressionConfig_rotateAndFlipClearCustomCropAndWrapAngle() {
        val base = CompressionConfig(
            cropAspect = CropAspectRatio.FREE,
            customCropRect = NormalizedCropRect(0.1f, 0.1f, 0.9f, 0.9f)
        )
        val r90 = base.rotatedClockwise()
        assertEquals(90, r90.normalizedRotation)
        assertEquals(null, r90.customCropRect)
        val r360 = r90.rotatedClockwise().rotatedClockwise().rotatedClockwise()
        assertEquals(0, r360.normalizedRotation)

        val flipped = base.flippedHorizontally()
        assertTrue(flipped.flipHorizontal)
        assertEquals(null, flipped.customCropRect)
        assertFalse(flipped.flippedHorizontally().flipHorizontal)
    }

    @Test
    fun redactionBox_normalizesReversedAndOutOfBoundsCoordinates() {
        val box = RedactionBox(left = 0.85f, top = 1.2f, right = -0.1f, bottom = 0.3f, style = RedactionStyle.DARKROOM_BAR)
        val normalized = box.normalized()
        assertEquals(0f, normalized.left, 0.0001f)
        assertEquals(0.3f, normalized.top, 0.0001f)
        assertEquals(0.85f, normalized.right, 0.0001f)
        assertEquals(1f, normalized.bottom, 0.0001f)
        assertTrue(box.isValid())

        val tiny = RedactionBox(0.5f, 0.5f, 0.505f, 0.505f)
        assertFalse(tiny.isValid())
    }

    @Test
    fun calculateCenteredCropRect_computesExpectedAspectRatios() {
        val squareFromLandscape = ImageMath.calculateCenteredCropRect(4000, 2000, 1f)
        assertEquals(0.25f, squareFromLandscape.left, 0.001f)
        assertEquals(0.75f, squareFromLandscape.right, 0.001f)
        assertEquals(0f, squareFromLandscape.top, 0.001f)
        assertEquals(1f, squareFromLandscape.bottom, 0.001f)

        val full = ImageMath.calculateCenteredCropRect(4000, 2000, null)
        assertTrue(full.isFullImage())
    }

    @Test
    fun squareCropKeepsItsRatioAcrossLandscapeAndPortraitPhotos() {
        val config = CompressionConfig(
            cropAspect = CropAspectRatio.SQUARE,
            customCropRect = NormalizedCropRect(0.25f, 0f, 1f, 1f)
        )
        val landscape = ImageMath.calculateCropRect(4000, 3000, config)
        assertEquals(config.customCropRect, landscape)

        val portrait = ImageMath.calculateCropRect(3000, 4000, config)
        assertEquals(3000f, (portrait.right - portrait.left) * 3000, 0.001f)
        assertEquals(3000f, (portrait.bottom - portrait.top) * 4000, 0.001f)
    }

    @Test
    fun mosaicDensityIsTheSameForPreviewAndFullSizeExport() {
        assertEquals(5, ImageMath.mosaicCellCount(0.1f, 108))
        assertEquals(5, ImageMath.mosaicCellCount(0.1f, 410))
        assertEquals(1, ImageMath.mosaicCellCount(0.015f, 1))
    }

    @Test
    fun pickerDisplayNameReplacesSyntheticIdsButKeepsRealNames() {
        val uri = "content://media/picker/0/local/media/1000001387"
        val name = ImageMath.pickerDisplayName("1000001387.jpg", "1000001387", 1_800_000_000_000L, uri)
        assertTrue(Regex("Photo_[0-9]{8}_[0-9]{6}_[0-9a-f]{8}\\.jpg").matches(name))
        assertEquals(name, ImageMath.pickerDisplayName("1000001387.jpg", "1000001387", 1_800_000_000_000L, uri))
        assertTrue(Regex("Photo_[0-9a-f]{8}\\.png").matches(
            ImageMath.pickerDisplayName("1000001387.png", "1000001387", null, uri)
        ))
        assertEquals("holiday.jpg", ImageMath.pickerDisplayName("holiday.jpg", "1000001387", null, uri))
    }

    @Test
    fun computeLuminanceBins_normalizesPeakToOne() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val bins = ImageMath.computeLuminanceBins(intArrayOf(black, white, white), binCount = 8)
        assertEquals(8, bins.size)
        assertEquals(0.5f, bins.first(), 0.001f)
        assertEquals(1.0f, bins.last(), 0.001f)
    }
}
