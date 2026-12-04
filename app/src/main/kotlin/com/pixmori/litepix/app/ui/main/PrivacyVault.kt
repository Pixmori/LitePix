package com.pixmori.litepix.app.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.data.ExportRecord
import com.pixmori.litepix.app.data.ImageMath
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.data.ScrubSelection
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivacyVault(onSaved: (ExportRecord) -> Unit, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current
    var uri by rememberSaveable { mutableStateOf<String?>(null) }
    var gps by rememberSaveable { mutableStateOf(true) }
    var device by rememberSaveable { mutableStateOf(true) }
    var time by rememberSaveable { mutableStateOf(true) }
    var keepProfile by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { picked ->
        picked?.let { uri = it.toString(); status = null }
    }
    val photo by produceState<QueuedPhoto?>(null, uri) {
        value = null
        val selected = uri ?: return@produceState
        try {
            value = ImageProcessor.inspectImage(context.applicationContext, Uri.parse(selected))
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            status = "Couldn’t open this photo."
        }
    }
    val jpeg = photo?.let {
        context.contentResolver.getType(Uri.parse(it.uriString)) == "image/jpeg" ||
            it.displayName.endsWith(".jpg", true) || it.displayName.endsWith(".jpeg", true)
    } == true
    val canPreserveProfile = jpeg && photo?.exifReport?.hasXmp == false
    val granular = canPreserveProfile && keepProfile
    val export: (Boolean) -> Unit = { gallery ->
        val selected = photo
        if (!busy && selected != null) {
            busy = true
            onBusy(true)
            status = null
            val selection = if (granular) ScrubSelection(gps, device, time, true)
                else ScrubSelection(preserveColorProfile = false)
            scope.launch {
                try {
                    val result = ImageProcessor.scrubExifAndExport(context.applicationContext, selected, selection, gallery)
                    if (gallery) {
                        onSaved(result.record)
                        status = "Saved to Pictures/LitePix"
                    } else {
                        sharePhoto(context, result)
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    status = "Couldn’t export this photo."
                } finally {
                    busy = false
                    onBusy(false)
                }
            }
        }
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) export(true) else status = "Allow storage access to save photos on Android 9."
    }
    Scaffold(topBar = {
        OpticalHeader("Privacy Vault") {
            if (photo != null) {
                OpticalAction({
                    gps = true; device = true; time = true; keepProfile = true
                    status = null
                }, enabled = !busy) { Text("Reset") }
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (photo == null) {
                Surface(shape = OpticalCut, color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxWidth().height(240.dp)) {
                        EmptyViewfinder({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                            !busy, "Choose photo", "Inspect photo metadata")
                    }
                }
            }
            photo?.let { selected ->
                val report = selected.exifReport
                val radar = if (report.hasGps) LocalDarkroomColors.current.alert else LocalDarkroomColors.current.emerald
                DarkroomCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(selected.displayName, style = MaterialTheme.typography.titleMedium)
                            Text("${report.populatedTagCount} metadata tags · ${ImageMath.formatByteSize(selected.sizeBytes)}",
                                fontFamily = FontFamily.Monospace)
                            Text(if (report.hasGps) "EXPOSED" else "NO GPS FOUND", style = MaterialTheme.typography.labelLarge)
                            report.formattedCoordinates?.let { Text(it, fontFamily = FontFamily.Monospace) }
                            report.altitudeMeters?.let { Text("Altitude ${it.toInt()} m") }
                        }
                        Canvas(Modifier.size(74.dp)) {
                            for (part in 1..3) drawCircle(radar, radius = size.minDimension * part / 7, style = Stroke(1.dp.toPx()))
                            drawLine(radar, Offset(center.x, 0f), Offset(center.x, size.height))
                            drawLine(radar, Offset(0f, center.y), Offset(size.width, center.y))
                            if (report.hasGps) drawCircle(radar, 3.dp.toPx(), center + Offset(8.dp.toPx(), -6.dp.toPx()))
                        }
                    }
                }
                Text("Select Fields to Scrub", style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    ScrubRow("GPS & Altitude", report.formattedCoordinates, gps || !granular, granular && !busy) { gps = !gps }
                    HorizontalDivider()
                    ScrubRow("Device & Lens ID", listOfNotNull(report.deviceSummary, report.exposureSummary).joinToString(" · "),
                        device || !granular, granular && !busy) { device = !device }
                    HorizontalDivider()
                    ScrubRow("Capture Timestamp", report.captureTimestamp, time || !granular, granular && !busy) { time = !time }
                    HorizontalDivider()
                    ScrubRow("Color Profile (ICC)", report.colorSpace, !granular, canPreserveProfile && !busy) { keepProfile = !keepProfile }
                }
                if (!granular) Text("Full re-encode removes metadata and limits the longest edge to 4096 px.",
                    style = MaterialTheme.typography.bodySmall)
                val canExport = !busy && (!granular || gps || device || time)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpticalAction({
                        if (Build.VERSION.SDK_INT < 29 &&
                            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else export(true)
                    }, enabled = canExport, modifier = Modifier.weight(1f), primary = true) { Text("Scrub & Save") }
                    OpticalAction({ export(false) }, enabled = canExport) {
                        Text("Clean Share")
                    }
                }
                OpticalAction({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, enabled = !busy) {
                    Text("Change photo")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it) }
        }
    }
}

@Composable
private fun ScrubRow(title: String, detail: String?, scrub: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail?.takeIf { it.isNotBlank() } ?: "Not reported", style = MaterialTheme.typography.bodySmall)
        }
        OpticalChoice(scrub, onToggle, if (scrub) "Scrub" else "Keep", enabled)
    }
}
