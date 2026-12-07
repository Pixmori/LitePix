package com.pixmori.litepix.app.ui.main

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.pixmori.litepix.app.data.BatchNamingPattern
import com.pixmori.litepix.app.data.CompressionConfig
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StudioBatchTest {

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
    @Test
    fun addingAfterRemovalKeepsPreparedBatchNamesUnique() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val files = List(4) { File.createTempFile("studio-names-", ".jpg", shared) }
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
        val viewModel = MainScreenViewModel()
        try {
            val bitmap = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
            try {
                files.forEach { file ->
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
                }
            } finally {
                bitmap.recycle()
            }
            withContext(Dispatchers.Main) {
                viewModel.setConfig(context, CompressionConfig(namingPattern = BatchNamingPattern.LITEPIX_DATE_INDEX))
                viewModel.selectPhotos(context, uris.take(3))
            }
            withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            withContext(Dispatchers.Main) { viewModel.preparePhotos(context) }
            val initial = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }

            withContext(Dispatchers.Main) { viewModel.removePhoto(context, 0) }
            withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            withContext(Dispatchers.Main) { viewModel.selectPhotos(context, uris.takeLast(1), append = true) }
            withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            withContext(Dispatchers.Main) { viewModel.preparePhotos(context) }
            val updated = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }

            val names = updated.prepared.values.map { checkNotNull(it.outcome).outputFileName }
            assertEquals(3, names.toSet().size)
            assertEquals(initial.prepared[uris[2].toString()], updated.prepared[uris[2].toString()])
            assertTrue(names.last().substringBeforeLast('.').endsWith("_04"))
        } finally {
            withContext(Dispatchers.Main) { viewModel.clearQueue(context) }
            files.forEach { it.delete() }
        }
    }

    @Test
    fun retrySavesOnlyThePhotoThatFailed() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        val first = File.createTempFile("studio-batch-first-", ".jpg", shared)
        val second = File.createTempFile("studio-batch-second-", ".jpg", shared)
        val viewModel = MainScreenViewModel()
        try {
            val bitmap = Bitmap.createBitmap(160, 96, Bitmap.Config.ARGB_8888)
            try {
                first.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            first.copyTo(second, overwrite = true)
            val firstUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", first)
            val secondUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", second)
            withContext(Dispatchers.Main) { viewModel.selectPhotos(context, listOf(firstUri, secondUri, firstUri)) }
            val selected = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            assertEquals(listOf(firstUri.toString(), secondUri.toString()), selected.photos.map { it.photo.uriString })
            withContext(Dispatchers.Main) { viewModel.showPhoto(context, 1) }
            val focused = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            assertEquals(secondUri.toString(), focused.activePhoto?.photo?.uriString)

            assertTrue(second.delete())
            withContext(Dispatchers.Main) { viewModel.savePhotos(context, all = true) }
            val partial = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            assertEquals(1, partial.failedSaves)
            assertEquals(setOf(firstUri.toString()), partial.exports.keys)

            first.copyTo(second)
            withContext(Dispatchers.Main) { viewModel.savePhotos(context, all = true) }
            val retried = withTimeout(15_000) { viewModel.uiState.first { !it.busy } }
            assertEquals(0, retried.failedSaves)
            assertEquals(setOf(firstUri.toString(), secondUri.toString()), retried.exports.keys)
            assertEquals(partial.exports[firstUri.toString()], retried.exports[firstUri.toString()])
        } finally {
            viewModel.uiState.value.exports.values.forEach {
                context.contentResolver.delete(it.outputUri, null, null)
            }
            first.delete()
            second.delete()
        }
    }
}
