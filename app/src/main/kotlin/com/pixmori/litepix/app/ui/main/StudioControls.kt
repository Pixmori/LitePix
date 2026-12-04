package com.pixmori.litepix.app.ui.main

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.data.CompressionConfig
import com.pixmori.litepix.app.data.ImageMath
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.OutputFormat
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.data.ResolutionOption
import com.pixmori.litepix.app.data.TargetPreset
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.math.roundToInt

@Composable
internal fun StudioViewfinder(source: Bitmap, config: CompressionConfig, preparedUri: Uri?) {
    val context = LocalContext.current.applicationContext
    val after by produceState<Bitmap?>(null, source, config, preparedUri) {
        value = null
        if (preparedUri == null) {
            delay(160)
            value = ImageProcessor.compressionPreview(source, config)
        } else {
            value = try {
                ImageProcessor.loadOrientedPreview(context, preparedUri)
            } catch (_: IOException) {
                null
            }
        }
    }
    var split by rememberSaveable { mutableFloatStateOf(0.52f) }
    var loupe by rememberSaveable { mutableStateOf(false) }
    val accent = LocalDarkroomColors.current.amber
    val contentScale = if (loupe) ContentScale.None else ContentScale.Fit
    Box(Modifier.fillMaxSize()) {
        Image(remember(source) { source.asImageBitmap() }, "Original photo preview",
            Modifier.fillMaxSize(), contentScale = contentScale)
        after?.let { bitmap ->
            Image(remember(bitmap) { bitmap.asImageBitmap() }, "Compressed preview",
                Modifier.fillMaxSize().drawWithContent {
                    clipRect(left = size.width * split) { this@drawWithContent.drawContent() }
                }, contentScale = contentScale)
        }
        Canvas(Modifier.fillMaxSize().pointerInput(after != null) {
            if (after != null) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    split = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.12f, 0.88f)
                }
            }
        }) {
            val inset = 10.dp.toPx()
            val line = 12.dp.toPx()
            for (dx in listOf(1, -1)) {
                for (dy in listOf(1, -1)) {
                    val x = if (dx == 1) inset else size.width - inset
                    val y = if (dy == 1) inset else size.height - inset
                    drawLine(accent, Offset(x, y), Offset(x + line * dx, y), 1.5.dp.toPx())
                    drawLine(accent, Offset(x, y), Offset(x, y + line * dy), 1.5.dp.toPx())
                }
            }
            if (after != null) {
                val x = size.width * split
                drawLine(accent, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Surface(shape = MaterialTheme.shapes.small) { Text("Before", Modifier.padding(5.dp)) }
            Surface(shape = MaterialTheme.shapes.small) { Text("After", Modifier.padding(5.dp)) }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp)) {
            OpticalAction(onClick = { loupe = !loupe }, Modifier.align(Alignment.End)) {
                Text(if (loupe) "1:1 Active" else "1:1 Loupe")
            }
            OpticalSlider(split, { split = it }, 0.12f..0.88f, after != null, "Before and after split")
        }
    }
}

@Composable
internal fun StudioReadout(photo: QueuedPhoto, config: CompressionConfig, actualBytes: Long?) {
    val estimate = actualBytes ?: ImageMath.estimateOutputBytes(photo.sizeBytes, photo.width, photo.height, config)
    val savings = ImageMath.savingsPercent(photo.sizeBytes, estimate)
    DarkroomCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(if (actualBytes == null) "Estimated output" else "Measured output",
                    style = MaterialTheme.typography.labelMedium)
                Text(ImageMath.formatByteSize(estimate), fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.headlineMedium, color = LocalDarkroomColors.current.accentInk)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Space saved", style = MaterialTheme.typography.labelSmall)
                Text("${savings.roundToInt()}%", fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.titleLarge)
            }
        }
        val optical = LocalDarkroomColors.current
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val cell = size.width / 24
            repeat(24) { index ->
                drawLine(if (index < savings * 24 / 100) optical.emerald else optical.hairlineStrong,
                    Offset(cell * index, center.y), Offset(cell * (index + 0.76f), center.y), 4.dp.toPx())
            }
        }
        Text("${ImageMath.formatByteSize(photo.sizeBytes)}  ·  ${photo.width} × ${photo.height}",
            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun StudioSettings(config: CompressionConfig, enabled: Boolean, onChange: (CompressionConfig) -> Unit) {
    var chooseLimit by rememberSaveable { mutableStateOf(false) }
    var limitInput by rememberSaveable { mutableStateOf("") }
    DarkroomCard {
        Text("Compression", style = MaterialTheme.typography.titleMedium)
        TargetPreset.entries.chunked(2).forEach { presets ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                presets.forEach { preset ->
                    OpticalChoice(config.activePreset == preset, {
                        onChange(config.copy(quality = preset.quality, resolution = preset.resolution,
                            format = preset.format, activePreset = preset, keepCaptureDate = false,
                            maxOutputBytes = when (preset) {
                                TargetPreset.UNDER_200KB -> 200L * 1024
                                TargetPreset.UNDER_500KB -> 500L * 1024
                                else -> null
                            }))
                    }, preset.label, enabled, Modifier.weight(1f))
                }
            }
        }
        OpticalAction({
            limitInput = config.maxOutputBytes?.div(1024)?.toString().orEmpty()
            chooseLimit = true
        }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(config.maxOutputBytes?.let { "Per photo ≤ ${ImageMath.formatByteSize(it)}" } ?: "Set size limit")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Compression Quality")
            Text("${config.quality}%", fontFamily = FontFamily.Monospace)
        }
        OpticalSlider(config.quality.toFloat(), {
            onChange(config.copy(quality = it.roundToInt(), activePreset = null))
        }, 15f..100f, enabled && config.format != OutputFormat.PNG, "Compression quality")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ResolutionOption.entries.forEach { resolution ->
                OpticalChoice(config.resolution == resolution, {
                    onChange(config.copy(resolution = resolution, activePreset = null))
                }, resolution.label, enabled)
            }
        }
        if (config.resolution == ResolutionOption.ORIGINAL) {
            Text("Very large photos may be resized to fit available memory.",
                style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutputFormat.entries.forEach { format ->
                OpticalChoice(config.format == format, {
                    onChange(config.copy(format = format, activePreset = null,
                        keepCaptureDate = config.keepCaptureDate && format == OutputFormat.JPEG))
                }, format.label, enabled, Modifier.weight(1f))
            }
        }
        if (config.format == OutputFormat.JPEG) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(config.keepCaptureDate, {
                    onChange(config.copy(keepCaptureDate = it, activePreset = null))
                }, enabled = enabled)
                Text("Keep capture date")
            }
        }
    }
    if (chooseLimit) {
        val sizeKb = limitInput.toLongOrNull()?.takeIf { it in 1..102_400 }
        AlertDialog(
            onDismissRequest = { chooseLimit = false },
            shape = OpticalCut,
            title = { Text("Maximum size per photo") },
            text = {
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it.filter(Char::isDigit).take(6) },
                    label = { Text("Size in KB") },
                    supportingText = { Text("1–102400 KB") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                OpticalAction({
                    sizeKb?.let { onChange(config.copy(maxOutputBytes = it * 1024, activePreset = null)) }
                    chooseLimit = false
                }, enabled = sizeKb != null) { Text("Apply") }
            },
            dismissButton = {
                OpticalAction({
                    onChange(config.copy(maxOutputBytes = null, activePreset = null))
                    chooseLimit = false
                }) { Text("No limit") }
            }
        )
    }
}

@Composable
internal fun DarkroomCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = OpticalCut, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, LocalDarkroomColors.current.hairlineStrong)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpticalSlider(
    value: Float,
    change: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    label: String
) {
    val optical = LocalDarkroomColors.current
    val scheme = MaterialTheme.colorScheme
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Slider(value, change, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { contentDescription = label },
        enabled = enabled, valueRange = range,
        thumb = {
            Box(Modifier.width(14.dp).height(30.dp).clip(OpticalCut)
                .background(if (enabled) optical.action else scheme.outline)
                .border(1.dp, optical.hairlineStrong, OpticalCut))
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val active = if (enabled) optical.amber else scheme.outline
                repeat(21) { index ->
                    val x = size.width * index / 20
                    val tick = if (index % 5 == 0) 7.dp.toPx() else 4.dp.toPx()
                    drawLine(if (index / 20f <= fraction) active else scheme.outline,
                        Offset(x, center.y - tick), Offset(x, center.y + tick), 1.dp.toPx())
                }
                drawLine(scheme.outline, Offset(0f, center.y), Offset(size.width, center.y),
                    1.dp.toPx(), StrokeCap.Round)
                drawLine(active, Offset(0f, center.y), Offset(size.width * fraction, center.y),
                    2.dp.toPx(), StrokeCap.Round)
            }
        })
}
