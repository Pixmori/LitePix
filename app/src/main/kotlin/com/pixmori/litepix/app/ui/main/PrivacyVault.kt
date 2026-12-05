package com.pixmori.litepix.app.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.R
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
    var uri by rememberSaveable { mutableStateOf<String?>(null) }
    var gps by rememberSaveable { mutableStateOf(true) }
    var device by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(true) }
    var keepProfile by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var redactionStyle by rememberSaveable { mutableStateOf(RedactionStyle.MOSAIC) }
    var redactions by rememberSaveable(stateSaver = RedactionsSaver) { mutableStateOf(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(handoffVersion) {
        if (handoffUri != null && !busy) {
            uri = handoffUri
            status = null
            redactions = emptyList()
            onConsumeHandoff()
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { picked ->
        picked?.let {
            uri = it.toString()
            status = null
            redactions = emptyList()
        }
    }
    val photo by key(uri) {
        produceState<QueuedPhoto?>(null) {
            val selected = uri ?: return@produceState
            try {
                value = ImageProcessor.inspectImage(context.applicationContext, Uri.parse(selected))
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                status = context.getString(R.string.privacy_open_failed)
            }
        }
    }
    val preview by key(uri) {
        produceState<Bitmap?>(null) {
            val selected = uri ?: return@produceState
            try {
                value = ImageProcessor.loadOrientedPreview(context.applicationContext, Uri.parse(selected), maxEdge = 1080)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                value = null
            }
        }
    }
    val jpeg = photo?.let {
        context.contentResolver.getType(Uri.parse(it.uriString)) == "image/jpeg" ||
            it.displayName.endsWith(".jpg", true) || it.displayName.endsWith(".jpeg", true)
    } == true
    val hasRedactions = redactions.isNotEmpty()
    val canPreserveProfile = jpeg && photo?.exifReport?.hasXmp == false && !hasRedactions
    val granular = canPreserveProfile && keepProfile
    val export: (Boolean) -> Unit = { gallery ->
        val selected = photo?.takeIf { it.uriString == uri }
        if (!busy && selected != null) {
            busy = true
            onBusy(true)
            status = null
            val activeRedactions = redactions
            val selection = if (granular) ScrubSelection(gps, device, time, true, activeRedactions)
                else ScrubSelection(preserveColorProfile = false, redactions = activeRedactions)
            scope.launch {
                try {
                    val result = ImageProcessor.scrubExifAndExport(context.applicationContext, selected, selection, gallery)
                    if (gallery) {
                        onSaved(result.record)
                        status = context.getString(R.string.privacy_saved_gallery)
                    } else {
                        sharePhoto(context, result)
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    status = context.getString(R.string.privacy_export_failed)
                } finally {
                    busy = false
                    onBusy(false)
                }
            }
        }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) export(true) else status = context.getString(R.string.privacy_android9_permission)
    }
    val canExport = !busy && photo != null && (!granular || gps || device || time || hasRedactions)
    Scaffold(
        bottomBar = {
            if (photo != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                            Text(stringResource(R.string.privacy_scrub_save))
                        }
                        OpticalAction(onClick = { export(false) }, enabled = canExport) {
                            Text(stringResource(R.string.privacy_clean_share))
                        }
                    }
                }
            }
        },
        topBar = {
            OpticalHeader(stringResource(R.string.privacy_title)) {
                if (photo != null) {
                    OpticalAction({
                        uri = null
                        gps = true; device = true; time = true; keepProfile = true
                        redactions = emptyList()
                        status = null
                    }, enabled = !busy) { Text(stringResource(R.string.action_clear)) }
                    OpticalAction({
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }, enabled = !busy) { Text(stringResource(R.string.privacy_change_photo)) }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (photo == null) {
                Surface(
                    shape = OpticalCut,
                    border = BorderStroke(1.dp, LocalDarkroomColors.current.hairlineStrong),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(Modifier.fillMaxWidth().height(260.dp)) {
                        EmptyViewfinder({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                            !busy, stringResource(R.string.privacy_choose_photo), stringResource(R.string.privacy_empty_title))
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
                                uri = studioActivePhoto.uriString
                                status = null
                                redactions = emptyList()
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
            photo?.let { selected ->
                val report = selected.exifReport
                val radar = if (report.hasGps) LocalDarkroomColors.current.alert else LocalDarkroomColors.current.emerald
                DarkroomCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(selected.displayName, style = MaterialTheme.typography.titleMedium)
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
                            OpticalChoice(redactionStyle == style, { redactionStyle = style },
                                styleLabel, !busy, Modifier.weight(1f))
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
                if (!granular) Text(
                    stringResource(if (hasRedactions) R.string.privacy_redaction_reencode_note else R.string.privacy_full_reencode_note),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it) }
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
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    val displayBitmap by produceState(bitmap, bitmap, redactions) {
        value = if (redactions.isEmpty()) {
            bitmap
        } else {
            withContext(Dispatchers.Default) {
                ImageProcessor.applyRedactions(bitmap, redactions)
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
            val scale = minOf(maxW / bitmap.width.coerceAtLeast(1), maxH / bitmap.height.coerceAtLeast(1))
            val boxW = with(density) { (bitmap.width * scale).toDp() }
            val boxH = with(density) { (bitmap.height * scale).toDp() }

            Box(Modifier.size(boxW, boxH)) {
                Image(
                    bitmap = remember(displayBitmap) { displayBitmap.asImageBitmap() },
                    contentDescription = stringResource(R.string.privacy_redaction_preview_cd),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
                Canvas(
                    Modifier.fillMaxSize().pointerInput(enabled, activeStyle) {
                        if (!enabled) return@pointerInput
                        detectDragGestures(
                            onDragStart = { start ->
                                dragStart = start
                                dragCurrent = start
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                dragCurrent = change.position
                            },
                            onDragEnd = {
                                val start = dragStart
                                val end = dragCurrent
                                dragStart = null
                                dragCurrent = null
                                if (start != null && end != null && size.width > 0 && size.height > 0) {
                                    val candidate = RedactionBox(
                                        left = start.x / size.width,
                                        top = start.y / size.height,
                                        right = end.x / size.width,
                                        bottom = end.y / size.height,
                                        style = activeStyle
                                    ).normalized()
                                    if (candidate.isValid()) onAddBox(candidate)
                                }
                            },
                            onDragCancel = {
                                dragStart = null
                                dragCurrent = null
                            }
                        )
                    }
                ) {
                    val activePreview = if (dragStart != null && dragCurrent != null) {
                        val s = dragStart!!
                        val e = dragCurrent!!
                        RedactionBox(
                            left = s.x / size.width.coerceAtLeast(1f),
                            top = s.y / size.height.coerceAtLeast(1f),
                            right = e.x / size.width.coerceAtLeast(1f),
                            bottom = e.y / size.height.coerceAtLeast(1f),
                            style = activeStyle
                        ).normalized()
                    } else null

                    redactions.forEach { box ->
                        if (box.style == RedactionStyle.MOSAIC) {
                            val l = box.left * size.width
                            val t = box.top * size.height
                            val w = (box.right - box.left) * size.width
                            val h = (box.bottom - box.top) * size.height
                            drawRect(optical.amber.copy(alpha = 0.6f), Offset(l, t), Size(w, h), style = Stroke(1.dp.toPx()))
                        }
                    }
                    activePreview?.let { box ->
                        val l = box.left * size.width
                        val t = box.top * size.height
                        val w = (box.right - box.left) * size.width
                        val h = (box.bottom - box.top) * size.height
                        val topLeft = Offset(l, t)
                        val rectSize = Size(w, h)
                        when (box.style) {
                            RedactionStyle.MOSAIC -> {
                                drawRect(optical.amberTint.copy(alpha = 0.72f), topLeft, rectSize)
                                drawRect(optical.amber, topLeft, rectSize, style = Stroke(1.5.dp.toPx()))
                            }
                            RedactionStyle.DARKROOM_BAR -> {
                                drawRect(Color(0xFF0B0B0D), topLeft, rectSize)
                                drawRect(optical.hairlineStrong, topLeft, rectSize, style = Stroke(1.dp.toPx()))
                            }
                            RedactionStyle.AMBER_BAR -> {
                                drawRect(optical.amber, topLeft, rectSize)
                            }
                        }
                    }
                }
            }
        }
    }
}
