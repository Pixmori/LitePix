package com.example.litepix.ui.main

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.litepix.data.CompressionConfig
import com.example.litepix.data.ImageMath
import com.example.litepix.data.ImageProcessor
import com.example.litepix.data.OutputFormat
import com.example.litepix.data.QueuedPhoto
import com.example.litepix.data.ResolutionOption
import com.example.litepix.data.TargetPreset
import com.example.litepix.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun StudioViewfinder(source: Bitmap, config: CompressionConfig) {
    val after by produceState<Bitmap?>(null, source, config) {
        value = null
        delay(160)
        value = ImageProcessor.compressionPreview(source, config)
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
            FilledTonalButton(onClick = { loupe = !loupe }, Modifier.align(Alignment.End)) {
                Text(if (loupe) "1:1 Active" else "1:1 Loupe")
            }
            Slider(
                value = split, onValueChange = { split = it }, valueRange = 0.12f..0.88f,
                modifier = Modifier.semantics { contentDescription = "Before and after split" }
            )
        }
    }
}

@Composable
internal fun StudioReadout(photo: QueuedPhoto, config: CompressionConfig) {
    val estimate = ImageMath.estimateOutputBytes(photo.sizeBytes, photo.width, photo.height, config)
    val savings = ImageMath.savingsPercent(photo.sizeBytes, estimate)
    DarkroomCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Estimated output", style = MaterialTheme.typography.labelMedium)
                Text(ImageMath.formatByteSize(estimate), fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.headlineMedium)
            }
            Text("−${savings.roundToInt()}%", fontFamily = FontFamily.Monospace)
        }
        LinearProgressIndicator(progress = { 1f - savings / 100f }, modifier = Modifier.fillMaxWidth(),
            color = LocalDarkroomColors.current.emerald)
        Text("${ImageMath.formatByteSize(photo.sizeBytes)}  ·  ${photo.width} × ${photo.height}",
            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun StudioSettings(config: CompressionConfig, enabled: Boolean, onChange: (CompressionConfig) -> Unit) {
    DarkroomCard {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TargetPreset.entries.forEach { preset ->
                FilterChip(config.activePreset == preset, {
                    onChange(config.copy(quality = preset.quality, resolution = preset.resolution,
                        format = preset.format, activePreset = preset, keepCaptureDate = false))
                }, { Text(preset.label) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Compression Quality")
            Text("${config.quality}%", fontFamily = FontFamily.Monospace)
        }
        val ticks = LocalDarkroomColors.current.hairlineStrong
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            repeat(21) { index ->
                val x = size.width * index / 20
                drawLine(ticks, Offset(x, if (index % 5 == 0) 0f else size.height / 2), Offset(x, size.height))
            }
        }
        Slider(config.quality.toFloat(), {
            onChange(config.copy(quality = it.roundToInt(), activePreset = null))
        }, valueRange = 15f..100f, enabled = enabled && config.format != OutputFormat.PNG,
            modifier = Modifier.semantics { contentDescription = "Compression quality" })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ResolutionOption.entries.forEach { resolution ->
                FilterChip(config.resolution == resolution, {
                    onChange(config.copy(resolution = resolution, activePreset = null))
                }, { Text(resolution.label) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutputFormat.entries.forEach { format ->
                FilterChip(config.format == format, {
                    onChange(config.copy(format = format, activePreset = null,
                        keepCaptureDate = config.keepCaptureDate && format == OutputFormat.JPEG))
                }, { Text(format.label) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp))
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
}

@Composable
internal fun DarkroomCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}
