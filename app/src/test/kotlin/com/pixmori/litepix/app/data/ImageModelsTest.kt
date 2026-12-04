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
            namingPattern = BatchNamingPattern.LITEPIX_DATE_INDEX
        )
        val recipe = DarkroomRecipe.fromConfig("r1", "Portfolio JPEG", originalConfig)
        val decoded = Json.decodeFromString<DarkroomRecipe>(Json.encodeToString(recipe))
        assertEquals(originalConfig, decoded.toCompressionConfig())
        assertTrue(decoded.summaryLine().contains("1440 px"))
        assertTrue(decoded.summaryLine().contains("JPEG 74%"))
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
    fun computeLuminanceBins_normalizesPeakToOne() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val bins = ImageMath.computeLuminanceBins(intArrayOf(black, white, white), binCount = 8)
        assertEquals(8, bins.size)
        assertEquals(0.5f, bins.first(), 0.001f)
        assertEquals(1.0f, bins.last(), 0.001f)
    }
}
