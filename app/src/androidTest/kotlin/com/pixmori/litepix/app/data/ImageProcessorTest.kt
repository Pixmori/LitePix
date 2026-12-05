package com.pixmori.litepix.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageProcessorTest {
    @Test
    fun mosaicReplacesTranslucentPixelsWithoutBlendingInTheOriginal() {
        val source = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        try {
            source.eraseColor(Color.argb(64, 255, 0, 0))
            val masked = ImageProcessor.applyRedactions(source, listOf(RedactionBox(0f, 0f, 1f, 1f)))
            try {
                assertEquals(source.getPixel(80, 80), masked.getPixel(80, 80))
            } finally {
                masked.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun pngTargetUsesMeasuredBytesAndGalleryKeepsThePreparedFile() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val source = File.createTempFile("target-test-", ".png", shared)
        try {
            val pixels = IntArray(512 * 512) { kotlin.random.Random(it).nextInt() or 0xff000000.toInt() }
            val bitmap = Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
            try {
                source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
            val photo = ImageProcessor.inspectImage(context, uri)
            val target = 24L * 1024
            val config = CompressionConfig(format = OutputFormat.PNG, maxOutputBytes = target)
            val ready = ImageProcessor.compressAndExport(context, photo, config, saveToGallery = false)
            val resolver = context.contentResolver
            try {
                val preparedBytes = checkNotNull(resolver.openInputStream(ready.outputUri)).use { it.readBytes() }
                assertTrue(ready.outputBytes <= target)
                assertEquals(ready.outputBytes, preparedBytes.size.toLong())
                val saved = ImageProcessor.savePrepared(context, ready)
                try {
                    val savedBytes = checkNotNull(resolver.openInputStream(saved.outputUri)).use { it.readBytes() }
                    assertTrue(preparedBytes.contentEquals(savedBytes))
                } finally {
                    resolver.delete(saved.outputUri, null, null)
                }
                val failure = runCatching {
                    ImageProcessor.compressAndExport(context, photo, config.copy(maxOutputBytes = 1), saveToGallery = false)
                }.exceptionOrNull()
                assertTrue(failure is OutputSizeLimitExceeded && failure.outputBytes > 1)
            } finally {
                resolver.delete(ready.outputUri, null, null)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun privacyVaultStripsGpsAndKeepsUnselectedDeviceAndTimestamp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val source = File.createTempFile("vault-test-", ".jpg", shared)
        try {
            val bitmap = Bitmap.createBitmap(160, 96, Bitmap.Config.ARGB_8888)
            try {
                source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            ExifInterface(source).apply {
                setLatLong(31.2304, 121.4737)
                setAttribute(ExifInterface.TAG_GPS_MAP_DATUM, "WGS-84")
                setAttribute(ExifInterface.TAG_MODEL, "LitePix test camera")
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:11:18 14:22:09")
                saveAttributes()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
            val photo = ImageProcessor.inspectImage(context, uri)
            assertTrue(photo.exifReport.hasGps)
            val result = ImageProcessor.scrubExifAndExport(context, photo,
                ScrubSelection(stripDevice = false, stripTimestamp = false), saveToGallery = false)
            try {
                checkNotNull(context.contentResolver.openInputStream(result.outputUri)).use {
                    val exif = ExifInterface(it)
                    assertNull(exif.latLong)
                    assertNull(exif.getAttribute(ExifInterface.TAG_GPS_MAP_DATUM))
                    assertEquals("LitePix test camera", exif.getAttribute(ExifInterface.TAG_MODEL))
                    assertEquals("2026:11:18 14:22:09", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                }
            } finally {
                context.contentResolver.delete(result.outputUri, null, null)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun balancedExportPreservesOrientationAndStripsExif() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val source = File.createTempFile("studio-test-", ".jpg", shared)
        try {
            val bitmap = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
            try {
                source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_MODEL, "LitePix test camera")
                saveAttributes()
            }
            val sourceUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
            val photo = ImageProcessor.inspectImage(context, sourceUri)
            assertEquals(1200 to 2400, photo.width to photo.height)
            val preview = checkNotNull(ImageProcessor.loadOrientedPreview(context, sourceUri))
            try {
                assertEquals(540 to 1080, preview.width to preview.height)
            } finally {
                preview.recycle()
            }
            val result = ImageProcessor.compressAndExport(context, photo, CompressionConfig(), saveToGallery = true)
            val resolver = context.contentResolver
            try {
                assertEquals("image/webp", resolver.getType(result.outputUri))
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(result.outputUri).use { BitmapFactory.decodeStream(it, null, bounds) }
                assertEquals(960 to 1920, bounds.outWidth to bounds.outHeight)
                checkNotNull(resolver.openInputStream(result.outputUri)).use {
                    assertNull(ExifInterface(it).getAttribute(ExifInterface.TAG_MODEL))
                }
            } finally {
                resolver.delete(result.outputUri, null, null)
            }
        } finally {
            source.delete()
        }
    }
}
