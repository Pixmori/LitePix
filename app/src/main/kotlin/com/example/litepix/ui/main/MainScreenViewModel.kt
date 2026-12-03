package com.example.litepix.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.litepix.R
import com.example.litepix.data.CompressionConfig
import com.example.litepix.data.ExportOutcome
import com.example.litepix.data.ExportRecord
import com.example.litepix.data.ImageProcessor
import com.example.litepix.data.QueuedPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainScreenViewModel : ViewModel() {
    private val state = MutableStateFlow(MainScreenUiState())
    val uiState = state.asStateFlow()

    fun selectPhotos(context: Context, uris: List<Uri>, append: Boolean = false) {
        val previous = state.value
        if (previous.busy || uris.isEmpty()) return
        val existing = if (append) previous.photos else emptyList()
        val existingUris = existing.map { it.photo.uriString }.toSet()
        val selection = uris.distinct().filterNot { it.toString() in existingUris }
        if (selection.isEmpty()) return
        if (existing.size + selection.size > MAX_STUDIO_PHOTOS) {
            state.value = previous.copy(error = R.string.studio_too_many_photos)
            return
        }
        state.value = previous.copy(busy = true, error = null)
        viewModelScope.launch {
            val photos = selection.mapNotNull { uri ->
                imageOperation {
                    val photo = ImageProcessor.inspectImage(context, uri)
                    val thumbnail = checkNotNull(ImageProcessor.loadOrientedPreview(context, uri, maxEdge = 160))
                    StudioPhoto(photo, thumbnail)
                }
            }
            val first = photos.firstOrNull()
            if (first == null) {
                state.value = previous.copy(error = R.string.photo_open_failed)
                return@launch
            }
            state.value = if (existing.isEmpty()) {
                val preview = imageOperation {
                    ImageProcessor.loadOrientedPreview(context, Uri.parse(first.photo.uriString))
                }
                MainScreenUiState(photos = photos, preview = preview,
                    unreadablePhotos = selection.size - photos.size, config = previous.config)
            } else {
                previous.copy(photos = existing + photos, unreadablePhotos = selection.size - photos.size,
                    error = null, failedSaves = 0)
            }
        }
    }

    fun clearQueue() {
        val current = state.value
        if (!current.busy) state.value = MainScreenUiState(config = current.config)
    }

    fun showPhoto(context: Context, index: Int) {
        val previous = state.value
        if (previous.busy || index == previous.activeIndex) return
        val selected = previous.photos.getOrNull(index) ?: return
        state.value = previous.copy(activeIndex = index, preview = null, busy = true, error = null)
        viewModelScope.launch {
            val preview = imageOperation {
                ImageProcessor.loadOrientedPreview(context, Uri.parse(selected.photo.uriString))
            }
            state.value = state.value.copy(
                preview = preview,
                busy = false,
                error = if (preview == null) R.string.photo_open_failed else null
            )
        }
    }

    fun setConfig(config: CompressionConfig) {
        val current = state.value
        if (!current.busy && config != current.config) {
            state.value = current.copy(config = config, exports = emptyMap(), failedSaves = 0)
        }
    }

    fun savePhotos(context: Context, all: Boolean, onSaved: (ExportRecord) -> Unit = {}) {
        val previous = state.value
        if (previous.busy) return
        val selected = if (all) previous.photos else listOfNotNull(previous.activePhoto)
        val pending = selected.filter { it.photo.uriString !in previous.exports }
        if (pending.isEmpty()) return
        state.value = previous.copy(
            busy = true,
            error = null,
            failedSaves = 0,
            progress = ExportProgress(0, pending.size)
        )
        viewModelScope.launch {
            for ((index, item) in pending.withIndex()) {
                val result = imageOperation {
                    ImageProcessor.compressAndExport(context, item.photo, previous.config, saveToGallery = true)
                }
                val current = state.value
                state.value = current.copy(
                    exports = if (result == null) current.exports else current.exports + (item.photo.uriString to result),
                    failedSaves = current.failedSaves + if (result == null) 1 else 0,
                    progress = ExportProgress(index + 1, pending.size)
                )
                result?.let { onSaved(it.record) }
            }
            state.value = state.value.copy(busy = false, progress = null)
        }
    }

    private inline fun <T> imageOperation(block: () -> T): T? = try {
        block()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        null
    }
}

internal const val MAX_STUDIO_PHOTOS = 20

data class StudioPhoto(val photo: QueuedPhoto, val thumbnail: Bitmap)

data class ExportProgress(val completed: Int, val total: Int)

data class MainScreenUiState(
    val photos: List<StudioPhoto> = emptyList(),
    val activeIndex: Int = 0,
    val preview: Bitmap? = null,
    val busy: Boolean = false,
    val error: Int? = null,
    val unreadablePhotos: Int = 0,
    val exports: Map<String, ExportOutcome> = emptyMap(),
    val failedSaves: Int = 0,
    val progress: ExportProgress? = null,
    val config: CompressionConfig = CompressionConfig()
) {
    val activePhoto: StudioPhoto? get() = photos.getOrNull(activeIndex)
}
