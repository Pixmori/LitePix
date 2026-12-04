package com.pixmori.litepix.app.data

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
}
