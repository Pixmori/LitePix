package com.pixmori.litepix.app.ui.main

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.AlphaFlattenBackground
import com.pixmori.litepix.app.data.BatchNamingPattern
import com.pixmori.litepix.app.data.CompressionConfig
import com.pixmori.litepix.app.data.CropAspectRatio
import com.pixmori.litepix.app.data.ExifMetadataReport
import com.pixmori.litepix.app.data.ImageMath
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.MattingConfig
import com.pixmori.litepix.app.data.MattingStyle
import com.pixmori.litepix.app.data.NormalizedCropRect
import com.pixmori.litepix.app.data.OutputFormat
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.data.ResolutionOption
import com.pixmori.litepix.app.data.TargetPreset
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.math.roundToInt

private val previewSplitRange = 0.12f..0.88f
private val opticalThumbWidth = 14.dp

@Composable
internal fun StudioViewfinder(
    source: Bitmap,
    config: CompressionConfig,
    preparedUri: Uri?,
    exifReport: ExifMetadataReport = ExifMetadataReport(),
    onCompressedPreview: (Bitmap?) -> Unit = {}
) {
    val context = LocalContext.current.applicationContext
    val after by produceState<Bitmap?>(null, source, config, preparedUri, exifReport) {
        value = null
        if (preparedUri == null) {
            delay(160)
            value = ImageProcessor.compressionPreview(source, config, exifReport)
        } else {
            value = try {
                ImageProcessor.loadOrientedPreview(context, preparedUri)
            } catch (_: IOException) {
                null
            }
        }
    }
    LaunchedEffect(after) {
        onCompressedPreview(after)
    }
    var split by rememberSaveable { mutableFloatStateOf(0.52f) }
    var loupe by rememberSaveable { mutableStateOf(false) }
    val accent = LocalDarkroomColors.current.amber
    val contentScale = if (loupe) ContentScale.None else ContentScale.Fit
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The slider measures its range between thumb centers. Match those endpoints to the preview.
        val splitInset = (maxWidth * previewSplitRange.start - opticalThumbWidth / 2).coerceAtLeast(0.dp)
        Image(remember(source) { source.asImageBitmap() }, stringResource(R.string.studio_original_preview_cd),
            Modifier.fillMaxSize(), contentScale = contentScale)
        after?.let { bitmap ->
            Image(remember(bitmap) { bitmap.asImageBitmap() }, stringResource(R.string.studio_compressed_preview_cd),
                Modifier.fillMaxSize().drawWithContent {
                    clipRect(left = size.width * split) { this@drawWithContent.drawContent() }
                }, contentScale = contentScale)
        }
        Canvas(Modifier.fillMaxSize().pointerInput(after != null) {
            if (after != null) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    split = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(previewSplitRange)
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
            Surface(shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.studio_before), Modifier.padding(5.dp)) }
            Surface(shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.studio_after), Modifier.padding(5.dp)) }
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            OpticalAction(onClick = { loupe = !loupe }, Modifier.align(Alignment.End).padding(end = 12.dp)) {
                Text(stringResource(if (loupe) R.string.studio_loupe_active else R.string.studio_loupe))
            }
            // Before is physically on the left, even when the app layout is RTL.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OpticalSlider(split, { split = it }, previewSplitRange, after != null, stringResource(R.string.studio_split_cd),
                    modifier = Modifier.padding(horizontal = splitInset))
            }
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
                Text(
                    stringResource(if (actualBytes == null) R.string.studio_estimated_output else R.string.studio_measured_output),
                    style = MaterialTheme.typography.labelMedium
                )
                Text(ImageMath.formatByteSize(estimate), fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.headlineMedium, color = LocalDarkroomColors.current.accentInk)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.studio_space_saved), style = MaterialTheme.typography.labelSmall)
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
internal fun StudioPresetStrip(
    config: CompressionConfig,
    enabled: Boolean,
    onChange: (CompressionConfig) -> Unit
) {
    DarkroomCard {
        Text(stringResource(R.string.studio_compression), style = MaterialTheme.typography.titleMedium)
        TargetPreset.entries.chunked(2).forEach { presets ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                presets.forEach { preset ->
                    val presetLabel = stringResource(
                        when (preset) {
                            TargetPreset.UNDER_200KB -> R.string.preset_under_200kb
                            TargetPreset.UNDER_500KB -> R.string.preset_under_500kb
                            TargetPreset.BALANCED -> R.string.preset_balanced
                            TargetPreset.ARCHIVE -> R.string.preset_archive
                        }
                    )
                    OpticalChoice(config.activePreset == preset, {
                        onChange(config.copy(quality = preset.quality, resolution = preset.resolution,
                            format = preset.format, activePreset = preset, keepCaptureDate = false,
                            maxOutputBytes = when (preset) {
                                TargetPreset.UNDER_200KB -> 200L * 1024
                                TargetPreset.UNDER_500KB -> 500L * 1024
                                else -> null
                            }))
                    }, presetLabel, enabled, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun StudioSettings(
    config: CompressionConfig,
    enabled: Boolean,
    onChange: (CompressionConfig) -> Unit,
    onSaveRecipe: (String) -> Unit = {},
    previewBitmap: Bitmap? = null
) {
    var chooseLimit by rememberSaveable { mutableStateOf(false) }
    var limitInput by rememberSaveable { mutableStateOf("") }
    var saveRecipeDialog by rememberSaveable { mutableStateOf(false) }
    var recipeNameInput by rememberSaveable { mutableStateOf("") }
    var showCropDialog by rememberSaveable { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    StudioPresetStrip(config, enabled, onChange)
    DarkroomCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.studio_compression_quality))
            Text("${config.quality}%", fontFamily = FontFamily.Monospace)
        }
        OpticalSlider(config.quality.toFloat(), {
            onChange(config.copy(quality = it.roundToInt(), activePreset = null))
        }, 15f..100f, enabled && config.format != OutputFormat.PNG, stringResource(R.string.studio_quality_cd))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ResolutionOption.entries.forEach { resolution ->
                val resLabel = if (resolution == ResolutionOption.ORIGINAL) stringResource(R.string.resolution_orig)
                    else resolution.label
                OpticalChoice(config.resolution == resolution, {
                    onChange(config.copy(resolution = resolution, activePreset = null))
                }, resLabel, enabled)
            }
        }
        if (config.resolution == ResolutionOption.ORIGINAL) {
            Text(stringResource(R.string.studio_original_memory_hint),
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
                Text(stringResource(R.string.studio_keep_capture_date))
            }
        }
    }
    val advancedSummary = remember(config) {
        buildList {
            config.maxOutputBytes?.let { add("≤ ${ImageMath.formatByteSize(it)}") }
            if (config.cropAspect != CropAspectRatio.ORIGINAL) add(config.cropAspect.label)
            if (config.matting.style != MattingStyle.NONE) add(config.matting.style.label)
            if (config.alphaBackground != AlphaFlattenBackground.NONE) add(config.alphaBackground.label)
            if (config.namingPattern != BatchNamingPattern.SUFFIX_LITE) add(config.namingPattern.label)
        }.joinToString(" · ")
    }
    DarkroomCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.studio_advanced_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    advancedSummary.ifEmpty { stringResource(R.string.studio_advanced_default) },
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OpticalAction({ showAdvanced = !showAdvanced }) {
                Text(stringResource(if (showAdvanced) R.string.action_hide else R.string.action_show))
            }
        }
        if (showAdvanced) {
            HorizontalDivider()
            OpticalAction({
                limitInput = config.maxOutputBytes?.div(1024)?.toString().orEmpty()
                chooseLimit = true
            }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(
                    config.maxOutputBytes?.let {
                        stringResource(R.string.studio_per_photo_limit, ImageMath.formatByteSize(it))
                    } ?: stringResource(R.string.studio_set_size_limit)
                )
            }
            Text(stringResource(R.string.studio_aspect_crop), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CropAspectRatio.entries.forEach { aspect ->
                val aspectLabel = when (aspect) {
                    CropAspectRatio.ORIGINAL -> stringResource(R.string.crop_orig)
                    CropAspectRatio.FREE -> stringResource(R.string.crop_free)
                    else -> aspect.label
                }
                OpticalChoice(config.cropAspect == aspect, {
                    val nextRect = if (aspect == CropAspectRatio.ORIGINAL) null
                    else previewBitmap?.let { ImageMath.calculateCenteredCropRect(it.width, it.height, aspect.ratio) }
                    onChange(config.copy(cropAspect = aspect, customCropRect = nextRect, activePreset = null))
                }, aspectLabel, enabled)
            }
        }
        if (previewBitmap != null && config.cropAspect != CropAspectRatio.ORIGINAL) {
            OpticalAction(
                onClick = { showCropDialog = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    if (config.cropAspect == CropAspectRatio.FREE) stringResource(R.string.studio_select_crop_area)
                    else stringResource(R.string.studio_adjust_crop, config.cropAspect.label)
                )
            }
        }
        Text(stringResource(R.string.studio_darkroom_matting), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MattingStyle.entries.forEach { style ->
                val styleLabel = stringResource(
                    when (style) {
                        MattingStyle.NONE -> R.string.matting_off
                        MattingStyle.GALLERY_WHITE -> R.string.matting_white
                        MattingStyle.OBSIDIAN_BLACK -> R.string.matting_obsidian
                    }
                )
                OpticalChoice(config.matting.style == style, {
                    onChange(config.copy(matting = config.matting.copy(style = style), activePreset = null))
                }, styleLabel, enabled, Modifier.weight(1f))
            }
        }
        if (config.matting.style != MattingStyle.NONE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(config.matting.showDate, {
                    onChange(config.copy(matting = config.matting.copy(showDate = it), activePreset = null))
                }, enabled = enabled)
                Text(stringResource(R.string.studio_show_date_in_frame))
            }
            OutlinedTextField(
                value = config.matting.customSignature,
                onValueChange = {
                    onChange(
                        config.copy(
                            matting = config.matting.copy(customSignature = it.take(40)),
                            activePreset = null
                        )
                    )
                },
                enabled = enabled,
                label = { Text(stringResource(R.string.studio_frame_caption_label)) },
                placeholder = { Text(stringResource(R.string.studio_frame_caption_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(stringResource(R.string.studio_alpha_background), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AlphaFlattenBackground.entries.forEach { bg ->
                val bgLabel = stringResource(
                    when (bg) {
                        AlphaFlattenBackground.NONE -> R.string.alpha_none
                        AlphaFlattenBackground.BLACK -> R.string.alpha_black
                        AlphaFlattenBackground.WHITE -> R.string.alpha_white
                        AlphaFlattenBackground.DARKROOM -> R.string.alpha_darkroom
                    }
                )
                OpticalChoice(config.alphaBackground == bg, {
                    onChange(config.copy(alphaBackground = bg, activePreset = null))
                }, bgLabel, enabled)
            }
        }
        Text(stringResource(R.string.studio_output_naming), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BatchNamingPattern.entries.forEach { pattern ->
                OpticalChoice(config.namingPattern == pattern, {
                    onChange(config.copy(namingPattern = pattern, activePreset = null))
                }, pattern.label, enabled)
            }
        }
            OpticalAction({
                recipeNameInput = ""
                saveRecipeDialog = true
            }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.studio_save_recipe_cta))
            }
        }
    }
    if (saveRecipeDialog) {
        val trimmed = recipeNameInput.trim()
        AlertDialog(
            onDismissRequest = { saveRecipeDialog = false },
            shape = OpticalCut,
            title = { Text(stringResource(R.string.studio_save_recipe_title)) },
            text = {
                OutlinedTextField(
                    value = recipeNameInput,
                    onValueChange = { recipeNameInput = it.take(32) },
                    label = { Text(stringResource(R.string.studio_recipe_name_label)) },
                    placeholder = { Text(stringResource(R.string.studio_recipe_name_hint)) },
                    singleLine = true
                )
            },
            confirmButton = {
                OpticalAction({
                    if (trimmed.isNotEmpty()) {
                        onSaveRecipe(trimmed)
                        saveRecipeDialog = false
                    }
                }, enabled = trimmed.isNotEmpty(), primary = true) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                OpticalAction({ saveRecipeDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
    if (showCropDialog && previewBitmap != null) {
        CropAdjustDialog(
            bitmap = previewBitmap,
            aspect = config.cropAspect,
            initialRect = config.customCropRect
                ?: ImageMath.calculateCenteredCropRect(previewBitmap.width, previewBitmap.height, config.cropAspect.ratio),
            onDismiss = { showCropDialog = false },
            onApply = { rect ->
                onChange(config.copy(customCropRect = rect, activePreset = null))
                showCropDialog = false
            }
        )
    }
    if (chooseLimit) {
        val sizeKb = limitInput.toLongOrNull()?.takeIf { it in 1..102_400 }
        AlertDialog(
            onDismissRequest = { chooseLimit = false },
            shape = OpticalCut,
            title = { Text(stringResource(R.string.studio_max_size_title)) },
            text = {
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.studio_size_kb_label)) },
                    supportingText = { Text(stringResource(R.string.studio_size_kb_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                OpticalAction({
                    sizeKb?.let { onChange(config.copy(maxOutputBytes = it * 1024, activePreset = null)) }
                    chooseLimit = false
                }, enabled = sizeKb != null) { Text(stringResource(R.string.action_apply)) }
            },
            dismissButton = {
                OpticalAction({
                    onChange(config.copy(maxOutputBytes = null, activePreset = null))
                    chooseLimit = false
                }) { Text(stringResource(R.string.studio_no_limit)) }
            }
        )
    }
}

@Composable
internal fun StudioHistogramPanel(before: Bitmap, after: Bitmap?) {
    val beforeBins by produceState<List<Float>>(emptyList(), before) {
        value = ImageProcessor.computeLuminanceHistogram(before)
    }
    val afterBins by produceState<List<Float>>(emptyList(), after) {
        value = if (after != null) ImageProcessor.computeLuminanceHistogram(after) else emptyList()
    }
    val optical = LocalDarkroomColors.current
    val baseBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    DarkroomCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.studio_histogram_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.studio_histogram_expanded), style = MaterialTheme.typography.bodySmall)
        }
        if (beforeBins.isNotEmpty()) {
            Canvas(
                Modifier.fillMaxWidth().height(72.dp)
                    .background(MaterialTheme.colorScheme.surface, OpticalCut)
                    .border(1.dp, optical.hairline, OpticalCut)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val count = beforeBins.size.coerceAtLeast(1)
                val step = size.width / count
                val barW = (step * 0.72f).coerceAtLeast(1f)
                beforeBins.forEachIndexed { index, level ->
                    val h = (level * size.height).coerceAtLeast(1f)
                    drawRect(
                        color = baseBarColor,
                        topLeft = Offset(index * step, size.height - h),
                        size = Size(barW, h)
                    )
                }
                afterBins.forEachIndexed { index, level ->
                    val h = (level * size.height).coerceAtLeast(1f)
                    drawRect(
                        color = optical.amber.copy(alpha = 0.78f),
                        topLeft = Offset(index * step + step * 0.14f, size.height - h),
                        size = Size(barW * 0.7f, h)
                    )
                }
            }
        }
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
    label: String,
    modifier: Modifier = Modifier
) {
    val optical = LocalDarkroomColors.current
    val scheme = MaterialTheme.colorScheme
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Slider(value, change, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { contentDescription = label },
        enabled = enabled, valueRange = range,
        thumb = {
            Box(Modifier.width(opticalThumbWidth).height(30.dp).clip(OpticalCut)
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

@Composable
private fun CropAdjustDialog(
    bitmap: Bitmap,
    aspect: CropAspectRatio,
    initialRect: NormalizedCropRect,
    onDismiss: () -> Unit,
    onApply: (NormalizedCropRect) -> Unit
) {
    var rect by remember { mutableStateOf(initialRect.normalized()) }
    var freeStart by remember { mutableStateOf<Offset?>(null) }
    val optical = LocalDarkroomColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = OpticalCut,
        title = {
            Text(
                if (aspect == CropAspectRatio.FREE) stringResource(R.string.studio_select_crop_area)
                else stringResource(R.string.studio_position_crop, aspect.label)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (aspect == CropAspectRatio.FREE) stringResource(R.string.studio_crop_free_hint)
                    else stringResource(R.string.studio_crop_pan_hint, aspect.label),
                    style = MaterialTheme.typography.bodySmall
                )
                BoxWithConstraints(
                    Modifier.fillMaxWidth().height(240.dp),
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
                            bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                            contentDescription = stringResource(R.string.studio_crop_preview_cd),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )
                        Canvas(
                            Modifier.fillMaxSize().pointerInput(aspect) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        if (aspect == CropAspectRatio.FREE) {
                                            freeStart = start
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        if (aspect == CropAspectRatio.FREE) {
                                            val s = freeStart ?: change.position
                                            val e = change.position
                                            rect = NormalizedCropRect(
                                                left = s.x / w,
                                                top = s.y / h,
                                                right = e.x / w,
                                                bottom = e.y / h
                                            ).normalized()
                                        } else {
                                            val rw = rect.right - rect.left
                                            val rh = rect.bottom - rect.top
                                            val newL = (rect.left + dragAmount.x / w).coerceIn(0f, 1f - rw)
                                            val newT = (rect.top + dragAmount.y / h).coerceIn(0f, 1f - rh)
                                            rect = NormalizedCropRect(newL, newT, newL + rw, newT + rh)
                                        }
                                    },
                                    onDragEnd = { freeStart = null },
                                    onDragCancel = { freeStart = null }
                                )
                            }
                        ) {
                            val l = rect.left * size.width
                            val t = rect.top * size.height
                            val r = rect.right * size.width
                            val b = rect.bottom * size.height
                            val shade = Color.Black.copy(alpha = 0.52f)
                            drawRect(shade, Offset.Zero, Size(size.width, t))
                            drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                            drawRect(shade, Offset(0f, t), Size(l, b - t))
                            drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                            drawRect(optical.amber, Offset(l, t), Size(r - l, b - t), style = Stroke(1.5.dp.toPx()))
                        }
                    }
                }
            }
        },
        confirmButton = {
            OpticalAction({ onApply(rect) }, primary = true) { Text(stringResource(R.string.action_apply)) }
        },
        dismissButton = {
            OpticalAction({
                rect = ImageMath.calculateCenteredCropRect(bitmap.width, bitmap.height, aspect.ratio)
                onApply(rect)
            }) { Text(stringResource(R.string.action_reset)) }
        }
    )
}
