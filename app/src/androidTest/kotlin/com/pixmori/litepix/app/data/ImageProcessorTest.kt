package com.pixmori.litepix.app.data

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImageProcessorTest {

    @Before
    fun grantLegacyWritePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun openGalleryStream(context: Context, outcome: ExportOutcome): InputStream {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return checkNotNull(context.contentResolver.openInputStream(outcome.outputUri))
        }
        // On API 28, MediaProvider enforces READ_EXTERNAL_STORAGE (intentionally omitted per
        // zero-read-permission policy), while WRITE_EXTERNAL_STORAGE permits reading our own
        // exported file directly from Pictures/LitePix.
        val album = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "LitePix"
        )
        val suffix = "_${outcome.outputFileName.substringAfterLast('/').substringAfterLast('\\')}"
        val match = album.listFiles()
            ?.filter { it.isFile && it.name.endsWith(suffix) }
            ?.maxByOrNull { it.lastModified() }
        return checkNotNull(match) { "Expected exported file ending with $suffix in ${album.absolutePath}" }
            .inputStream()
    }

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
                    val savedBytes = openGalleryStream(context, saved).use { it.readBytes() }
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
    fun privacyVaultPreservesPngFormatOnReencode() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val source = File.createTempFile("vault-png-", ".png", shared)
        try {
            val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.argb(128, 30, 144, 255))
                source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
            val photo = ImageProcessor.inspectImage(context, uri)
            val result = ImageProcessor.scrubExifAndExport(
                context = context,
                photo = photo,
                selection = ScrubSelection(
                    preserveColorProfile = false,
                    redactions = listOf(RedactionBox(0.1f, 0.1f, 0.5f, 0.5f))
                ),
                saveToGallery = false
            )
            try {
                assertEquals("image/png", result.mimeType)
                assertTrue(result.outputFileName.endsWith("_clean.png"))
                assertTrue(result.outputBytes > 0)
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
                openGalleryStream(context, result).use { BitmapFactory.decodeStream(it, null, bounds) }
                assertEquals(960 to 1920, bounds.outWidth to bounds.outHeight)
                openGalleryStream(context, result).use {
                    assertNull(ExifInterface(it).getAttribute(ExifInterface.TAG_MODEL))
                }
            } finally {
                resolver.delete(result.outputUri, null, null)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun cleanupStaleSharedCacheRemovesExpiredEntriesOnly() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val staleDir = File(shared, "litepix-stale-test").apply { mkdirs() }
        val staleFile = File(staleDir, "old.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val freshDir = File(shared, "litepix-fresh-test").apply { mkdirs() }
        val freshFile = File(freshDir, "new.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val twoDaysAgo = System.currentTimeMillis() - 48L * 60 * 60 * 1000L
        staleFile.setLastModified(twoDaysAgo)
        staleDir.setLastModified(twoDaysAgo)
        try {
            ImageProcessor.cleanupStaleSharedCache(context, maxAgeMillis = 24L * 60 * 60 * 1000L)
            assertTrue(!staleDir.exists())
            assertTrue(freshFile.exists())
        } finally {
            staleDir.deleteRecursively()
            freshDir.deleteRecursively()
        }
    }

    @Test
    fun clockwiseRotationTurnsTheAlreadyFlippedImageClockwise() {
        val source = Bitmap.createBitmap(
            intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.WHITE, Color.BLACK),
            3, 2, Bitmap.Config.ARGB_8888
        )
        val config = CompressionConfig().flippedHorizontally().rotatedClockwise()
        val result = ImageProcessor.applyUserTransform(source, config.normalizedRotation, config.flipHorizontal)
        try {
            assertEquals(Color.BLACK, result.getPixel(0, 0))
            assertEquals(Color.BLUE, result.getPixel(1, 0))
            assertEquals(Color.YELLOW, result.getPixel(0, 2))
            assertEquals(Color.RED, result.getPixel(1, 2))
        } finally {
            result.recycle()
            source.recycle()
        }
    }

    @Test
    fun userTransformRotatesAndFlipsDimensionsCleanly() {
        val source = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        try {
            val rotated = ImageProcessor.applyUserTransform(source, rotationDegrees = 90, flipHorizontal = true)
            try {
                assertEquals(60, rotated.width)
                assertEquals(120, rotated.height)
            } finally {
                if (rotated !== source) rotated.recycle()
            }
        } finally {
            source.recycle()
        }
    }
}
