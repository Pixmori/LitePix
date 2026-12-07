package com.pixmori.litepix.app.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.ExportOutcome
import com.pixmori.litepix.app.data.ExportRecord
import com.pixmori.litepix.app.data.ImageMath
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.data.RedactionBox
import com.pixmori.litepix.app.data.RedactionStyle
import com.pixmori.litepix.app.data.ScrubSelection
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private val RedactionsSaver = Saver<List<RedactionBox>, String>(
    save = { Json.encodeToString(it) },
    restore = { Json.decodeFromString(it) }
)

private val UriListSaver = Saver<List<String>, ArrayList<String>>(
    save = { ArrayList(it) },
    restore = { it.toList() }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivacyVault(
    onSaved: (ExportRecord) -> Unit,
    studioActivePhoto: QueuedPhoto? = null,
    handoffUri: String? = null,
    handoffVersion: Int = 0,
    onConsumeHandoff: () -> Unit = {},
    onBusy: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var uris by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf(emptyList()) }
    var activeIndex by rememberSaveable { mutableIntStateOf(0) }
    var gps by rememberSaveable { mutableStateOf(true) }
    var device by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(true) }
    var keepProfile by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ExportProgress?>(null) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var redactionStyle by rememberSaveable { mutableStateOf(RedactionStyle.MOSAIC) }
    var redactions by rememberSaveable(stateSaver = RedactionsSaver) { mutableStateOf(emptyList()) }
    var showAllMetadata by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val inspectedCache = remember { mutableStateMapOf<String, QueuedPhoto?>() }
    var selectionVersion by remember { mutableIntStateOf(0) }

    fun replaceSelection(selection: List<String>) {
        inspectedCache.clear()
        selectionVersion += 1
        uris = selection
        activeIndex = 0
        status = null
        redactions = emptyList()
        showAllMetadata = false
    }

    LaunchedEffect(handoffVersion) {
        if (handoffUri != null && !busy) {
            replaceSelection(listOf(handoffUri))
            onConsumeHandoff()
        }
    }

    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_STUDIO_PHOTOS)) { picked ->
        if (picked.isNotEmpty()) {
            replaceSelection(picked.map(Uri::toString).distinct())
        }
    }

    LaunchedEffect(uris, selectionVersion) {
        for (item in uris.filterNot { it in inspectedCache }) {
            inspectedCache[item] = try {
                ImageProcessor.inspectImage(context.applicationContext, Uri.parse(item))
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
        }
    }

    val loadingPhotos = uris.any { it !in inspectedCache }
    val unreadablePositions = uris.mapIndexedNotNull { index, uri ->
        (index + 1).takeIf { uri in inspectedCache && inspectedCache[uri] == null }
    }
    val photos = uris.mapNotNull { inspectedCache[it] }
    val safeIndex = activeIndex.coerceIn(0, (photos.lastIndex).coerceAtLeast(0))
    val photo = photos.getOrNull(safeIndex)
    val isBatch = uris.size > 1
    val canRedact = !loadingPhotos && photos.size == 1
    val activeUri = photo?.uriString

    val preview by key(activeUri) {
        produceState<Bitmap?>(null) {
            if (activeUri == null) return@produceState
            try {
                value = ImageProcessor.loadOrientedPreview(context.applicationContext, Uri.parse(activeUri), maxEdge = 1080)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                value = null
            }
        }
    }

    fun canUseGranularJpeg(target: QueuedPhoto, withRedactions: Boolean): Boolean {
        val isJpeg = context.contentResolver.getType(Uri.parse(target.uriString)) == "image/jpeg" ||
            target.displayName.endsWith(".jpg", true) || target.displayName.endsWith(".jpeg", true)
        return isJpeg && !target.exifReport.hasXmp && !withRedactions
    }

    val hasRedactions = canRedact && redactions.isNotEmpty()
    val canPreserveProfile = photos.any { canUseGranularJpeg(it, withRedactions = hasRedactions) }
    val granular = canPreserveProfile && keepProfile

    val export: (Boolean) -> Unit = { gallery ->
        val currentUriSet = uris.toSet()
        val targets = photos.filter { it.uriString in currentUriSet }.takeIf { it.isNotEmpty() }
        if (!busy && !loadingPhotos && targets != null) {
            busy = true
            onBusy(true)
            status = null
            val selectedCount = uris.size
            val skippedCount = selectedCount - targets.size
            val activeRedactions = if (hasRedactions) redactions else emptyList()
            progress = if (isBatch) ExportProgress(skippedCount, selectedCount) else null
            scope.launch {
                val outcomes = mutableListOf<ExportOutcome>()
                try {
                    targets.forEachIndexed { index, target ->
                        val useGranular = keepProfile && canUseGranularJpeg(target, activeRedactions.isNotEmpty())
                        val selection = if (useGranular) {
                            ScrubSelection(gps, device, time, preserveColorProfile = true, redactions = activeRedactions)
                        } else {
                            ScrubSelection(preserveColorProfile = false, redactions = activeRedactions)
                        }
                        try {
                            val result = ImageProcessor.scrubExifAndExport(
                                context.applicationContext, target, selection, gallery
                            )
                            outcomes += result
                            if (gallery) onSaved(result.record)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            // Continue processing the batch and report the output count below.
                        }
                        if (isBatch) {
                            progress = ExportProgress(skippedCount + index + 1, selectedCount)
                        }
                    }
                    if (gallery) {
                        status = when {
                            outcomes.isEmpty() -> context.getString(R.string.privacy_export_failed)
                            isBatch -> context.getString(R.string.privacy_batch_saved, outcomes.size, selectedCount)
                            else -> context.getString(R.string.privacy_saved_gallery)
                        }
                    } else {
                        if (outcomes.isNotEmpty()) {
                            sharePhotos(context, outcomes)
                            if (outcomes.size < selectedCount) {
                                status = context.getString(R.string.privacy_batch_share_partial, outcomes.size, selectedCount)
                            }
                        } else {
                            status = context.getString(R.string.privacy_export_failed)
                        }
                    }
                } finally {
                    busy = false
                    progress = null
                    onBusy(false)
                }
            }
        }
    }

    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) export(true) else status = context.getString(R.string.privacy_android9_permission)
    }

    val needsScrubSelection = granular && !gps && !device && !time && !hasRedactions
    val canExport = !busy && !loadingPhotos && photos.isNotEmpty() && !needsScrubSelection
    val gpsCount = photos.count { it.exifReport.hasGps }

    Scaffold(
        bottomBar = {
            if (photos.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (needsScrubSelection && !busy && !loadingPhotos) {
                            Text(stringResource(R.string.privacy_choose_scrub_action),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OpticalAction(
                                onClick = {
                                    if (Build.VERSION.SDK_INT < 29 &&
                                        context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                                    ) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else export(true)
                                },
                                enabled = canExport,
                                modifier = Modifier.weight(1f),
                                primary = true
                            ) {
                                Text(
                                    stringResource(
                                        if (isBatch) R.string.privacy_scrub_save_batch else R.string.privacy_scrub_save
                                    )
                                )
                            }
                            OpticalAction(onClick = { export(false) }, enabled = canExport) {
                                Text(
                                    stringResource(
                                        if (isBatch) R.string.privacy_clean_share_batch else R.string.privacy_clean_share
                                    )
                                )
                            }
                        }
                    }
                }
            }
        },
        topBar = {
            OpticalHeader(
                title = stringResource(R.string.privacy_title),
                note = if (isBatch) stringResource(R.string.privacy_batch_count, uris.size, gpsCount) else null
            ) {
                if (uris.isNotEmpty()) {
                    OpticalAction({
                        replaceSelection(emptyList())
                        gps = true; device = true; time = true; keepProfile = true
                    }, enabled = !busy) { Text(stringResource(R.string.action_clear)) }
                    OpticalAction({
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }, enabled = !busy) { Text(stringResource(R.string.privacy_change_photo)) }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (photos.isEmpty()) {
                Surface(
                    shape = OpticalCut,
                    border = BorderStroke(1.dp, LocalDarkroomColors.current.hairlineStrong),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(Modifier.fillMaxWidth().height(260.dp)) {
                        EmptyViewfinder(
                            { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                            !busy,
                            stringResource(R.string.privacy_choose_photos),
                            stringResource(R.string.privacy_empty_title)
                        )
                    }
                }
                if (studioActivePhoto != null) {
                    DarkroomCard {
                        Text(stringResource(R.string.privacy_studio_handoff_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${ImageMath.formatByteSize(studioActivePhoto.sizeBytes)} · ${studioActivePhoto.width} × ${studioActivePhoto.height}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OpticalAction(
                            onClick = {
                                replaceSelection(listOf(studioActivePhoto.uriString))
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(R.string.privacy_studio_handoff_action, studioActivePhoto.displayName),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(stringResource(R.string.privacy_scope_title), style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    PrivacyScopeRow(
                        Icons.Outlined.LocationOn,
                        stringResource(R.string.privacy_field_gps),
                        stringResource(R.string.privacy_scope_gps_desc)
                    )
                    HorizontalDivider()
                    PrivacyScopeRow(
                        Icons.Outlined.PhotoCamera,
                        stringResource(R.string.privacy_field_device),
                        stringResource(R.string.privacy_scope_device_desc)
                    )
                    HorizontalDivider()
                    PrivacyScopeRow(
                        Icons.Outlined.Schedule,
                        stringResource(R.string.privacy_field_timestamp),
                        stringResource(R.string.privacy_scope_time_desc)
                    )
                    HorizontalDivider()
                    PrivacyScopeRow(
                        Icons.Outlined.VisibilityOff,
                        stringResource(R.string.privacy_redaction_title),
                        stringResource(R.string.privacy_scope_redaction_desc)
                    )
                }
                Text(stringResource(R.string.privacy_modes_title), style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    Text(stringResource(R.string.privacy_mode_jpeg), style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(stringResource(R.string.privacy_mode_reencode), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (unreadablePositions.isNotEmpty()) {
                Text(
                    if (isBatch) stringResource(R.string.privacy_batch_unreadable, unreadablePositions.joinToString())
                    else stringResource(R.string.privacy_open_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (isBatch && photos.isNotEmpty()) {
                PrivacyBatchStrip(
                    photos = photos,
                    activeIndex = safeIndex,
                    enabled = !busy,
                    onSelect = { activeIndex = it },
                    onRemove = { removeIdx ->
                        val removedUri = photos.getOrNull(removeIdx)?.uriString ?: return@PrivacyBatchStrip
                        uris = uris.filterNot { it == removedUri }
                        if (activeIndex >= uris.size) activeIndex = (uris.lastIndex).coerceAtLeast(0)
                    }
                )
            }

            photo?.let { selected ->
                if (!canRedact) {
                    preview?.let { bitmap ->
                        Surface(
                            shape = OpticalCut,
                            border = BorderStroke(1.dp, LocalDarkroomColors.current.hairlineStrong)
                        ) {
                            Image(
                                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                                contentDescription = selected.displayName,
                                modifier = Modifier.fillMaxWidth().height(260.dp).padding(6.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }
                val report = selected.exifReport
                val radar = if (report.hasGps) LocalDarkroomColors.current.alert else LocalDarkroomColors.current.emerald
                DarkroomCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(selected.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(
                                    R.string.privacy_tags_summary,
                                    report.populatedTagCount,
                                    ImageMath.formatByteSize(selected.sizeBytes)
                                ),
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                stringResource(if (report.hasGps) R.string.privacy_gps_exposed else R.string.privacy_gps_clean),
                                style = MaterialTheme.typography.labelLarge
                            )
                            report.formattedCoordinates?.let { Text(it, fontFamily = FontFamily.Monospace) }
                            report.altitudeMeters?.let { Text(stringResource(R.string.privacy_altitude, it.toInt())) }
                        }
                        Canvas(Modifier.size(74.dp)) {
                            for (part in 1..3) drawCircle(radar, radius = size.minDimension * part / 7, style = Stroke(1.dp.toPx()))
                            drawLine(radar, Offset(center.x, 0f), Offset(center.x, size.height))
                            drawLine(radar, Offset(0f, center.y), Offset(size.width, center.y))
                            if (report.hasGps) drawCircle(radar, 3.dp.toPx(), center + Offset(8.dp.toPx(), -6.dp.toPx()))
                        }
                    }
                }

                // Collapsible full metadata inspector
                DarkroomCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.privacy_all_metadata_title, report.detailEntries.size),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        OpticalAction({ showAllMetadata = !showAllMetadata }) {
                            Text(stringResource(if (showAllMetadata) R.string.action_hide else R.string.action_show))
                        }
                    }
                    if (showAllMetadata) {
                        HorizontalDivider()
                        if (report.detailEntries.isEmpty()) {
                            Text(stringResource(R.string.privacy_all_metadata_empty), style = MaterialTheme.typography.bodySmall)
                        } else {
                            report.detailEntries.forEachIndexed { idx, (key, value) ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        key, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        value,
                                        modifier = Modifier.weight(1f),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (idx < report.detailEntries.lastIndex) HorizontalDivider()
                            }
                        }
                    }
                }

                if (canRedact) {
                    Text(stringResource(R.string.privacy_redaction_title), style = MaterialTheme.typography.titleMedium)
                    DarkroomCard {
                        Text(
                            if (hasRedactions) stringResource(R.string.privacy_redaction_count, redactions.size)
                            else stringResource(R.string.privacy_redaction_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RedactionStyle.entries.forEach { style ->
                                val styleLabel = stringResource(
                                    when (style) {
                                        RedactionStyle.MOSAIC -> R.string.redaction_mosaic
                                        RedactionStyle.DARKROOM_BAR -> R.string.redaction_dark_bar
                                        RedactionStyle.AMBER_BAR -> R.string.redaction_amber_bar
                                    }
                                )
                                OpticalChoice(
                                    redactionStyle == style,
                                    { redactionStyle = style },
                                    styleLabel,
                                    !busy,
                                    Modifier.weight(1f)
                                )
                            }
                        }
                        preview?.let { bitmap ->
                            RedactionViewfinder(
                                bitmap = bitmap,
                                redactions = redactions,
                                activeStyle = redactionStyle,
                                enabled = !busy,
                                onAddBox = { redactions = redactions + it }
                            )
                        }
                        if (hasRedactions) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                redactions.forEachIndexed { idx, box ->
                                    val styleName = stringResource(
                                        when (box.style) {
                                            RedactionStyle.MOSAIC -> R.string.redaction_mosaic
                                            RedactionStyle.DARKROOM_BAR -> R.string.redaction_dark_bar
                                            RedactionStyle.AMBER_BAR -> R.string.redaction_amber_bar
                                        }
                                    )
                                    Row(
                                        Modifier.heightIn(min = 48.dp)
                                            .clip(OpticalCut)
                                            .border(1.dp, LocalDarkroomColors.current.hairlineStrong, OpticalCut)
                                            .clickable(enabled = !busy, role = Role.Button) {
                                                redactions = redactions.toMutableList().apply { removeAt(idx) }
                                            }
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text("#${idx + 1} $styleName", style = MaterialTheme.typography.labelSmall)
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.privacy_redaction_remove_cd, idx + 1),
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OpticalAction(
                                onClick = { redactions = redactions.dropLast(1) },
                                enabled = !busy && hasRedactions,
                                modifier = Modifier.weight(1f)
                            ) { Text(stringResource(R.string.action_undo)) }
                            OpticalAction(
                                onClick = { redactions = emptyList() },
                                enabled = !busy && hasRedactions,
                                modifier = Modifier.weight(1f)
                            ) { Text(stringResource(R.string.privacy_clear_marks)) }
                        }
                    }
                }

                Text(stringResource(R.string.privacy_select_fields), style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    ScrubRow(stringResource(R.string.privacy_field_gps), report.formattedCoordinates, gps || !granular, granular && !busy) { gps = !gps }
                    HorizontalDivider()
                    ScrubRow(
                        stringResource(R.string.privacy_field_device),
                        listOfNotNull(report.deviceSummary, report.exposureSummary).joinToString(" · "),
                        device || !granular, granular && !busy
                    ) { device = !device }
                    HorizontalDivider()
                    ScrubRow(stringResource(R.string.privacy_field_timestamp), report.captureTimestamp, time || !granular, granular && !busy) { time = !time }
                    HorizontalDivider()
                    ScrubRow(stringResource(R.string.privacy_field_icc), report.colorSpace, !granular, canPreserveProfile && !busy) { keepProfile = !keepProfile }
                }
                if (hasRedactions) {
                    Text(stringResource(R.string.privacy_redaction_reencode_note), style = MaterialTheme.typography.bodySmall)
                } else if (isBatch) {
                    Text(stringResource(R.string.privacy_batch_note), style = MaterialTheme.typography.bodySmall)
                } else if (report.hasXmp && !hasRedactions) {
                    Text(stringResource(R.string.privacy_xmp_detected_note), style = MaterialTheme.typography.bodySmall)
                } else if (!granular) {
                    Text(stringResource(R.string.privacy_full_reencode_note), style = MaterialTheme.typography.bodySmall)
                }
            }
            val currentProgress = progress
            if (currentProgress != null) {
                LinearProgressIndicator(
                    progress = { currentProgress.completed.toFloat() / currentProgress.total },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.studio_export_progress, currentProgress.completed, currentProgress.total))
            } else if (busy || loadingPhotos) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            status?.let { Text(it) }
        }
    }
}

@Composable
private fun PrivacyBatchStrip(
    photos: List<QueuedPhoto>,
    activeIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    onRemove: (Int) -> Unit
) {
    val optical = LocalDarkroomColors.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(photos, key = { _, item -> item.uriString }) { index, item ->
            val selected = index == activeIndex
            Surface(
                selected = selected,
                onClick = { onSelect(index) },
                enabled = enabled,
                modifier = Modifier.width(168.dp).height(56.dp),
                shape = OpticalCut,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) optical.amber else optical.hairlineStrong
                )
            ) {
                Row(
                    Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(if (item.exifReport.hasGps) optical.alert else optical.emerald)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                        Text(
                            ImageMath.formatByteSize(item.sizeBytes),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    IconButton(
                        onClick = { onRemove(index) },
                        enabled = enabled,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.studio_remove_photo_cd, item.displayName),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyScopeRow(icon: ImageVector, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = LocalDarkroomColors.current.accentInk, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ScrubRow(title: String, detail: String?, scrub: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail?.takeIf { it.isNotBlank() } ?: stringResource(R.string.privacy_not_reported), style = MaterialTheme.typography.bodySmall)
        }
        OpticalChoice(scrub, onToggle, stringResource(if (scrub) R.string.privacy_scrub else R.string.privacy_keep), enabled)
    }
}

@Composable
private fun RedactionViewfinder(
    bitmap: Bitmap,
    redactions: List<RedactionBox>,
    activeStyle: RedactionStyle,
    enabled: Boolean,
    onAddBox: (RedactionBox) -> Unit
) {
    val optical = LocalDarkroomColors.current
    val currentOnAddBox by rememberUpdatedState(onAddBox)
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    var panMode by remember(bitmap) { mutableStateOf(false) }
    var zoomScale by remember(bitmap) { mutableFloatStateOf(1f) }
    var panOffset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    val displayBitmap by produceState(bitmap, bitmap, redactions) {
        value = if (redactions.isEmpty()) {
            bitmap
        } else {
            withContext(Dispatchers.Default) {
                ImageProcessor.applyRedactions(bitmap, redactions)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OpticalChoice(
                selected = !panMode,
                onClick = { panMode = false },
                label = stringResource(R.string.privacy_redaction_mode_draw),
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
            OpticalChoice(
                selected = panMode,
                onClick = {
                    panMode = true
                    zoomScale = 2f
                },
                label = stringResource(R.string.privacy_redaction_mode_zoom),
                enabled = enabled,
                modifier = Modifier.weight(1f)
            )
            if (zoomScale > 1f) {
                OpticalAction(
                    onClick = {
                        panMode = false
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    },
                    enabled = enabled
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            }
        }
        Surface(
            shape = OpticalCut,
            border = BorderStroke(1.dp, optical.hairlineStrong),
            color = MaterialTheme.colorScheme.surface
        ) {
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(260.dp).padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val maxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val fitScale = minOf(maxW / bitmap.width.coerceAtLeast(1), maxH / bitmap.height.coerceAtLeast(1))
                val boxWPx = (bitmap.width * fitScale).coerceAtLeast(1f)
                val boxHPx = (bitmap.height * fitScale).coerceAtLeast(1f)
                val boxW = with(density) { boxWPx.toDp() }
                val boxH = with(density) { boxHPx.toDp() }

                fun screenToImageNormalized(pos: Offset): Offset {
                    val halfW = boxWPx / 2f
                    val halfH = boxHPx / 2f
                    val imgX = halfW + (pos.x - halfW - panOffset.x) / zoomScale
                    val imgY = halfH + (pos.y - halfH - panOffset.y) / zoomScale
                    return Offset((imgX / boxWPx).coerceIn(0f, 1f), (imgY / boxHPx).coerceIn(0f, 1f))
                }

                Box(Modifier.size(boxW, boxH).clipToBounds()) {
                    Image(
                        bitmap = remember(displayBitmap) { displayBitmap.asImageBitmap() },
                        contentDescription = stringResource(R.string.privacy_redaction_preview_cd),
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                        contentScale = ContentScale.FillBounds
                    )
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(enabled, activeStyle, panMode, zoomScale, boxWPx, boxHPx) {
                            if (!enabled) return@pointerInput
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (!panMode) {
                                        dragStart = screenToImageNormalized(start)
                                        dragCurrent = dragStart
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (panMode) {
                                        val maxPanX = ((zoomScale - 1f) * boxWPx / 2f).coerceAtLeast(0f)
                                        val maxPanY = ((zoomScale - 1f) * boxHPx / 2f).coerceAtLeast(0f)
                                        panOffset = Offset(
                                            (panOffset.x + dragAmount.x).coerceIn(-maxPanX, maxPanX),
                                            (panOffset.y + dragAmount.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    } else {
                                        dragCurrent = screenToImageNormalized(change.position)
                                    }
                                },
                                onDragEnd = {
                                    if (!panMode) {
                                        val start = dragStart
                                        val end = dragCurrent
                                        dragStart = null
                                        dragCurrent = null
                                        if (start != null && end != null) {
                                            val candidate = RedactionBox(
                                                left = start.x,
                                                top = start.y,
                                                right = end.x,
                                                bottom = end.y,
                                                style = activeStyle
                                            ).normalized()
                                            if (candidate.isValid()) currentOnAddBox(candidate)
                                        }
                                    }
                                },
                                onDragCancel = {
                                    dragStart = null
                                    dragCurrent = null
                                }
                            )
                        }
                    ) {
                        fun imgNormToScreen(u: Float, v: Float): Offset {
                            val halfW = size.width / 2f
                            val halfH = size.height / 2f
                            val sx = halfW + (u * size.width - halfW) * zoomScale + panOffset.x
                            val sy = halfH + (v * size.height - halfH) * zoomScale + panOffset.y
                            return Offset(sx, sy)
                        }

                        redactions.forEach { box ->
                            if (box.style == RedactionStyle.MOSAIC) {
                                val tl = imgNormToScreen(box.left, box.top)
                                val br = imgNormToScreen(box.right, box.bottom)
                                drawRect(
                                    optical.amber.copy(alpha = 0.6f),
                                    tl,
                                    Size(br.x - tl.x, br.y - tl.y),
                                    style = Stroke(1.dp.toPx())
                                )
                            }
                        }
                        if (dragStart != null && dragCurrent != null) {
                            val s = dragStart!!
                            val e = dragCurrent!!
                            val box = RedactionBox(s.x, s.y, e.x, e.y, activeStyle).normalized()
                            val tl = imgNormToScreen(box.left, box.top)
                            val br = imgNormToScreen(box.right, box.bottom)
                            val rectSize = Size(br.x - tl.x, br.y - tl.y)
                            when (box.style) {
                                RedactionStyle.MOSAIC -> {
                                    drawRect(optical.amberTint.copy(alpha = 0.72f), tl, rectSize)
                                    drawRect(optical.amber, tl, rectSize, style = Stroke(1.5.dp.toPx()))
                                }
                                RedactionStyle.DARKROOM_BAR -> {
                                    drawRect(Color(0xFF0B0B0D), tl, rectSize)
                                    drawRect(optical.hairlineStrong, tl, rectSize, style = Stroke(1.dp.toPx()))
                                }
                                RedactionStyle.AMBER_BAR -> {
                                    drawRect(optical.amber, tl, rectSize)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
