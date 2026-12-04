package com.pixmori.litepix.app.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.ImageMath
import com.pixmori.litepix.app.data.CompressionConfig
import com.pixmori.litepix.app.data.ExportRecord
import com.pixmori.litepix.app.data.ExportOutcome
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors

@Composable
fun MainScreen(
    viewModel: MainScreenViewModel = viewModel(),
    onSaved: (ExportRecord) -> Unit = {},
    onShare: (List<ExportOutcome>) -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingSave by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var showReview by rememberSaveable { mutableStateOf(false) }
    fun review(prepare: Boolean) {
        showReview = true
        if (prepare) viewModel.preparePhotos(context)
    }
    val storagePermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        val all = pendingSave
        pendingSave = null
        permissionDenied = !granted
        if (granted && all != null) viewModel.savePhotos(context, all, onSaved)
    }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_STUDIO_PHOTOS)) { uris ->
        viewModel.selectPhotos(context, uris, append = true)
    }
    StudioContent(
        state = state,
        onPick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        onSelect = { viewModel.showPhoto(context, it) },
        onSave = { all ->
            permissionDenied = false
            if (Build.VERSION.SDK_INT < 29 &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingSave = all
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                viewModel.savePhotos(context, all, onSaved)
            }
        },
        storagePermissionDenied = permissionDenied,
        onConfig = { viewModel.setConfig(context, it) },
        onShare = { review(state.photos.any { it.photo.uriString !in state.prepared }) },
        onClear = { viewModel.clearQueue(context) },
        onCheckSizes = { review(true) },
        onResults = { review(false) }
    )
    if (showReview && state.photos.isNotEmpty()) {
        ExportReview(
            state = state,
            onDismiss = { showReview = false },
            onRetry = { viewModel.preparePhotos(context) },
            onShare = { outputs ->
                viewModel.markShared(outputs)
                showReview = false
                onShare(outputs)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioContent(
    state: MainScreenUiState,
    onPick: () -> Unit,
    onSelect: (Int) -> Unit,
    onSave: (Boolean) -> Unit,
    storagePermissionDenied: Boolean = false,
    onConfig: (CompressionConfig) -> Unit = {},
    onShare: () -> Unit = {},
    onClear: () -> Unit = {},
    onCheckSizes: () -> Unit = {},
    onResults: () -> Unit = {}
) {
    val activePhoto = state.activePhoto?.photo
    val preparedOutput = activePhoto?.let { state.prepared[it.uriString]?.outcome }
    val multiple = state.photos.size > 1
    val hasLimit = state.config.maxOutputBytes != null
    val needsSizeCheck = hasLimit && state.photos.any { it.photo.uriString !in state.prepared }
    val readyToSave = state.photos.any { item ->
        val key = item.photo.uriString
        key !in state.exports && (!hasLimit || state.prepared[key]?.outcome != null)
    }
    Scaffold(bottomBar = {
        if (activePhoto != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpticalAction(
                        onClick = { if (needsSizeCheck) onCheckSizes() else onSave(multiple) },
                        enabled = !state.busy && (readyToSave || needsSizeCheck),
                        modifier = Modifier.weight(1f),
                        primary = true
                    ) {
                        Text(if (needsSizeCheck) "Check sizes"
                            else stringResource(if (multiple) R.string.studio_save_batch else R.string.studio_save))
                    }
                    OpticalAction(onShare, enabled = !state.busy) {
                        Text(if (multiple) "Share batch" else "Share")
                    }
                }
            }
        }
    }, topBar = {
        OpticalHeader(stringResource(R.string.app_name), activePhoto?.let { "${state.photos.size} QUEUED" }) {
            if (activePhoto != null) {
                OpticalAction(onClear, enabled = !state.busy) { Text("Clear") }
                OpticalAction(onPick, enabled = !state.busy) {
                    Text("+ Add")
                }
            }
        }
    }) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = OpticalCut,
                border = BorderStroke(1.dp, LocalDarkroomColors.current.hairlineStrong),
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(if (activePhoto == null) 275.dp else 260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = state.preview ?: state.activePhoto?.thumbnail
                    if (preview == null) {
                        EmptyViewfinder(onPick, !state.busy, stringResource(R.string.studio_choose))
                    } else {
                        StudioViewfinder(preview, state.config, preparedOutput?.outputUri)
                    }
                }
            }
            if (state.photos.size > 1) {
                StudioFilmstrip(state.photos, state.activeIndex, !state.busy, onSelect)
            }
            val selectedExport = activePhoto?.let { state.exports[it.uriString] }
            activePhoto?.let { photo ->
                Text(photo.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                StudioReadout(photo, state.config, preparedOutput?.outputBytes)
            }
            StudioSettings(state.config, !state.busy, onConfig)
            if (state.prepared.isNotEmpty() && !state.busy) {
                val ready = state.prepared.values.count { it.outcome != null }
                OpticalAction(onResults, modifier = Modifier.fillMaxWidth()) {
                    Text("Review sizes · $ready of ${state.photos.size} ready")
                }
            }
            if (activePhoto != null) {
                if (multiple && selectedExport == null &&
                    (!hasLimit || state.prepared[activePhoto.uriString]?.outcome != null)) {
                    OpticalAction(
                        onClick = { onSave(false) },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.studio_save_selected))
                    }
                }
            }
            val status = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            if (storagePermissionDenied) {
                Text(stringResource(R.string.studio_storage_permission_required), status, color = MaterialTheme.colorScheme.error)
            }
            val progress = state.progress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.completed.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.studio_export_progress, progress.completed, progress.total))
            } else if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            state.error?.let { Text(stringResource(it), modifier = status, color = MaterialTheme.colorScheme.error) }
            if (state.unreadablePhotos > 0) {
                Text(
                    pluralStringResource(R.plurals.studio_unreadable_photos, state.unreadablePhotos, state.unreadablePhotos),
                    modifier = status,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (!state.busy && state.failedSaves > 0) {
                Text(
                    pluralStringResource(R.plurals.studio_save_failures, state.failedSaves, state.failedSaves),
                    modifier = status,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (state.photos.size > 1 && state.exports.isNotEmpty()) {
                Text(stringResource(R.string.studio_batch_saved, state.exports.size, state.photos.size), modifier = status)
            } else if (selectedExport != null) {
                Text(
                    stringResource(
                        R.string.studio_saved,
                        selectedExport.outputFileName,
                        ImageMath.formatByteSize(selectedExport.outputBytes)
                    ),
                    modifier = status,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun ExportReview(
    state: MainScreenUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onShare: (List<ExportOutcome>) -> Unit
) {
    val ready = state.photos.mapNotNull { state.prepared[it.photo.uriString]?.outcome }
    val sharesAll = ready.size == state.photos.size
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = OpticalCut,
        title = { Text("Export results") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${ready.size} of ${state.photos.size} photos ready")
                state.progress?.let { LinearProgressIndicator(progress = { it.completed.toFloat() / it.total }) }
                state.photos.forEach { item ->
                    val result = state.prepared[item.photo.uriString]
                    Text(item.photo.displayName, style = MaterialTheme.typography.titleSmall)
                    val outcome = result?.outcome
                    val detail = when {
                        outcome != null -> ImageMath.formatByteSize(outcome.outputBytes)
                        result?.overLimitBytes != null -> "Over limit · ${ImageMath.formatByteSize(result.overLimitBytes)}"
                        result != null -> "Couldn’t prepare this photo"
                        else -> "Waiting to process"
                    }
                    Text(detail, fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = {
            OpticalAction({ onShare(ready) }, enabled = !state.busy && ready.isNotEmpty(), primary = true) {
                Text(if (sharesAll) "Share" else "Share ready (${ready.size})")
            }
        },
        dismissButton = {
            Row {
                if (!state.busy && !sharesAll && state.prepared.values.any {
                    it.outcome == null && it.overLimitBytes == null
                }) {
                    OpticalAction(onRetry) { Text("Retry") }
                }
                OpticalAction(onDismiss) { Text("Done") }
            }
        }
    )
}

@Composable
private fun StudioFilmstrip(
    photos: List<StudioPhoto>,
    activeIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(photos, key = { _, item -> item.photo.uriString }) { index, item ->
            val selected = index == activeIndex
            Surface(
                selected = selected,
                onClick = { onSelect(index) },
                enabled = enabled,
                modifier = Modifier.width(118.dp).height(56.dp),
                shape = OpticalCut,
                border = if (selected) BorderStroke(2.dp, LocalDarkroomColors.current.amber) else null
            ) {
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.foundation.Image(
                        bitmap = remember(item.thumbnail) { item.thumbnail.asImageBitmap() },
                        contentDescription = stringResource(R.string.studio_queue_photo, index + 1, item.photo.displayName),
                        modifier = Modifier.size(40.dp),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                    Column {
                        Text(item.photo.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall)
                        Text(ImageMath.formatByteSize(item.photo.sizeBytes), fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
