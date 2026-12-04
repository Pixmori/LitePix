package com.pixmori.litepix.app.ui.main

import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioBatchTest {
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
