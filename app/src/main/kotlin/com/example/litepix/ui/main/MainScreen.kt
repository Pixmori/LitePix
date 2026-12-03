package com.example.litepix.ui.main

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.example.litepix.R
import com.example.litepix.data.ImageMath
import com.example.litepix.data.CompressionConfig
import com.example.litepix.data.ExportRecord
import com.example.litepix.ui.theme.LocalDarkroomColors

@Composable
fun MainScreen(
    viewModel: MainScreenViewModel = viewModel(),
    onSaved: (ExportRecord) -> Unit = {},
    onShare: (StudioPhoto, CompressionConfig) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current.applicationContext
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingSave by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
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
        onConfig = viewModel::setConfig,
        onShare = { state.activePhoto?.let { onShare(it, state.config) } },
        onClear = viewModel::clearQueue
    )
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
    onClear: () -> Unit = {}
) {
    val activePhoto = state.activePhoto?.photo
    val multiple = state.photos.size > 1
    Scaffold(bottomBar = {
        if (activePhoto != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSave(multiple) },
                        enabled = !state.busy && state.exports.size < state.photos.size,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(if (multiple) R.string.studio_save_batch else R.string.studio_save))
                    }
                    FilledTonalButton(onShare, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Share")
                    }
                }
            }
        }
    }, topBar = {
        TopAppBar(
            title = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_name))
                    if (activePhoto != null) Text("${state.photos.size} QUEUED",
                        style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
            },
            actions = {
                if (activePhoto != null) TextButton(onClear, enabled = !state.busy) { Text("Clear") }
                OutlinedButton(onPick, enabled = !state.busy, modifier = Modifier.padding(end = 12.dp).heightIn(min = 48.dp)) {
                    Text(if (activePhoto == null) stringResource(R.string.studio_choose) else "+ Add")
                }
            }
        )
    }) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = state.preview ?: state.activePhoto?.thumbnail
                    if (preview == null) {
                        TextButton(onPick, enabled = !state.busy) {
                            Icon(Icons.Outlined.Image, null, tint = LocalDarkroomColors.current.amber)
                            Text("Add photos", Modifier.padding(start = 8.dp))
                        }
                    } else {
                        StudioViewfinder(preview, state.config)
                    }
                }
            }
            if (state.photos.size > 1) {
                StudioFilmstrip(state.photos, state.activeIndex, !state.busy, onSelect)
            }
            val selectedExport = activePhoto?.let { state.exports[it.uriString] }
            activePhoto?.let { photo ->
                Text(photo.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                StudioReadout(photo, state.config)
            }
            StudioSettings(state.config, !state.busy, onConfig)
            if (activePhoto != null) {
                if (multiple && selectedExport == null && state.exports.size < state.photos.size) {
                    OutlinedButton(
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
                shape = MaterialTheme.shapes.small,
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
