package com.pixmori.litepix.app.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.CompressionConfig
import com.pixmori.litepix.app.data.ExportOutcome
import com.pixmori.litepix.app.data.ExportRecord
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.data.OutputSizeLimitExceeded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainScreenViewModel : ViewModel() {
    private val state = MutableStateFlow(MainScreenUiState())
    val uiState = state.asStateFlow()
    private val sharedUris = mutableSetOf<Uri>()

    fun selectPhotos(context: Context, uris: List<Uri>, append: Boolean = false) {
        val previous = state.value
        if (previous.busy || uris.isEmpty()) return
        val existing = if (append) previous.photos else emptyList()
        val existingUris = existing.map { it.photo.uriString }.toSet()
        val selection = uris.distinct().filterNot { it.toString() in existingUris }
        if (selection.isEmpty()) {
            state.value = previous.copy(error = R.string.studio_already_in_queue)
            return
        }
        if (existing.size + selection.size > MAX_STUDIO_PHOTOS) {
            state.value = previous.copy(error = R.string.studio_too_many_photos)
            return
        }
        state.value = previous.copy(busy = true, error = null)
        viewModelScope.launch {
            var nextBatchIndex = if (append) previous.nextBatchIndex else 1
            val photos = selection.mapNotNull { uri ->
                imageOperation {
                    val photo = ImageProcessor.inspectImage(context, uri)
                    val thumbnail = checkNotNull(ImageProcessor.loadOrientedPreview(context, uri, maxEdge = 160))
                    StudioPhoto(photo, thumbnail, nextBatchIndex++)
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
                discardPrepared(context, previous)
                MainScreenUiState(photos = photos, preview = preview,
                    unreadablePhotos = selection.size - photos.size, config = previous.config,
                    nextBatchIndex = nextBatchIndex)
            } else {
                previous.copy(photos = existing + photos, unreadablePhotos = selection.size - photos.size,
                    error = null, failedSaves = 0, nextBatchIndex = nextBatchIndex)
            }
        }
    }

    fun clearQueue(context: Context) {
        val current = state.value
        if (!current.busy) {
            discardPrepared(context, current)
            state.value = MainScreenUiState(config = current.config)
        }
    }

    fun removePhoto(context: Context, index: Int) {
        val previous = state.value
        if (previous.busy || index !in previous.photos.indices) return
        val removed = previous.photos[index]
        val remaining = previous.photos.toMutableList().apply { removeAt(index) }
        if (remaining.isEmpty()) {
            clearQueue(context)
            return
        }
        val removedKey = removed.photo.uriString
        previous.prepared[removedKey]?.outcome?.outputUri?.let { uri ->
            if (uri !in sharedUris) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }
            sharedUris.remove(uri)
        }
        val nextIndex = when {
            index < previous.activeIndex -> previous.activeIndex - 1
            previous.activeIndex >= remaining.size -> remaining.lastIndex
            else -> previous.activeIndex
        }
        val activeChanged = index == previous.activeIndex
        val updated = previous.copy(
            photos = remaining,
            activeIndex = nextIndex,
            preview = if (activeChanged) null else previous.preview,
            busy = activeChanged,
            exports = previous.exports - removedKey,
            prepared = previous.prepared - removedKey,
            error = null
        )
        state.value = updated
        if (activeChanged) {
            val nextPhoto = remaining[nextIndex].photo
            viewModelScope.launch {
                val preview = imageOperation {
                    ImageProcessor.loadOrientedPreview(context, Uri.parse(nextPhoto.uriString))
                }
                state.value = state.value.copy(
                    preview = preview,
                    busy = false,
                    error = if (preview == null) R.string.photo_open_failed else null
                )
            }
        }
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

    fun setConfig(context: Context, config: CompressionConfig) {
        val current = state.value
        if (!current.busy && config != current.config) {
            discardPrepared(context, current)
            state.value = current.copy(config = config, exports = emptyMap(), failedSaves = 0, prepared = emptyMap())
        }
    }

    fun preparePhotos(context: Context) {
        val previous = state.value
        if (previous.busy) return
        val pending = previous.photos.filter { previous.prepared[it.photo.uriString]?.outcome == null }
        if (pending.isEmpty()) return
        state.value = previous.copy(busy = true, progress = ExportProgress(0, pending.size))
        viewModelScope.launch {
            for ((index, item) in pending.withIndex()) {
                val result = try {
                    PreparedPhoto(
                        ImageProcessor.compressAndExport(
                            context, item.photo, previous.config, saveToGallery = false, batchIndex = item.batchIndex
                        )
                    )
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: OutputSizeLimitExceeded) {
                    PreparedPhoto(overLimitBytes = exception.outputBytes)
                } catch (_: Exception) {
                    PreparedPhoto()
                }
                val current = state.value
                state.value = current.copy(
                    prepared = current.prepared + (item.photo.uriString to result),
                    progress = ExportProgress(index + 1, pending.size)
                )
            }
            state.value = state.value.copy(busy = false, progress = null)
        }
    }

    fun markShared(outcomes: List<ExportOutcome>) {
        sharedUris += outcomes.map { it.outputUri }
    }

    private fun discardPrepared(context: Context, previous: MainScreenUiState) {
        val candidates = previous.prepared.values.mapNotNull { it.outcome?.outputUri }
        val unused = candidates.filterNot { it in sharedUris }
        sharedUris.removeAll(candidates.toSet())
        if (unused.isNotEmpty()) viewModelScope.launch(Dispatchers.IO) {
            unused.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
        }
    }

    fun savePhotos(context: Context, all: Boolean, onSaved: (ExportRecord) -> Unit = {}) {
        val previous = state.value
        if (previous.busy) return
        val selected = if (all) previous.photos else listOfNotNull(previous.activePhoto)
        val pending = selected.filter {
            it.photo.uriString !in previous.exports &&
                (previous.config.maxOutputBytes == null || previous.prepared[it.photo.uriString]?.outcome != null)
        }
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
                    val prepared = previous.prepared[item.photo.uriString]?.outcome
                    if (prepared == null) {
                        ImageProcessor.compressAndExport(
                            context, item.photo, previous.config, saveToGallery = true, batchIndex = item.batchIndex
                        )
                    } else {
                        ImageProcessor.savePrepared(context, prepared)
                    }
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

data class StudioPhoto(val photo: QueuedPhoto, val thumbnail: Bitmap, val batchIndex: Int)

data class ExportProgress(val completed: Int, val total: Int)

data class PreparedPhoto(val outcome: ExportOutcome? = null, val overLimitBytes: Long? = null)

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
    val config: CompressionConfig = CompressionConfig(),
    val prepared: Map<String, PreparedPhoto> = emptyMap(),
    val nextBatchIndex: Int = 1
) {
    val activePhoto: StudioPhoto? get() = photos.getOrNull(activeIndex)
}
