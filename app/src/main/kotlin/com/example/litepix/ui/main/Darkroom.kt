package com.example.litepix.ui.main

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import com.example.litepix.data.*
import com.example.litepix.ui.theme.LitePixTheme
import com.example.litepix.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private enum class DarkroomTab { Studio, Privacy, Lab }

@Composable
fun Darkroom(studio: MainScreenViewModel = viewModel()) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("darkroom", Context.MODE_PRIVATE) }
    var theme by remember {
        mutableStateOf(ThemePreference.entries.firstOrNull { it.name == preferences.getString("theme", null) }
            ?: ThemePreference.DARK)
    }
    var records by remember {
        mutableStateOf(runCatching {
            Json.decodeFromString<List<ExportRecord>>(preferences.getString("exports", "[]") ?: "[]")
        }.getOrDefault(emptyList()))
    }
    val saveRecords: (List<ExportRecord>) -> Unit = {
        records = it
        preferences.edit().putString("exports", Json.encodeToString(it)).apply()
    }
    val onSaved: (ExportRecord) -> Unit = { saveRecords(listOf(it) + records) }
    var tab by rememberSaveable { mutableStateOf(DarkroomTab.Studio) }
    val stateHolder = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    var sharing by remember { mutableStateOf(false) }
    var privacyBusy by remember { mutableStateOf(false) }
    val dark = when (theme) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    LitePixTheme(darkTheme = dark) {
        Scaffold(
            snackbarHost = { SnackbarHost(messages) },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    DarkroomTab.entries.forEach { item ->
                        val icon = when (item) {
                            DarkroomTab.Studio -> Icons.Outlined.PhotoCamera
                            DarkroomTab.Privacy -> Icons.Outlined.Shield
                            DarkroomTab.Lab -> Icons.Outlined.History
                        }
                        NavigationBarItem(tab == item, { tab = item }, { Icon(icon, null) },
                            enabled = !privacyBusy || tab == item, label = { Text(item.name) })
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                stateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        DarkroomTab.Studio -> MainScreen(studio, onSaved) { item, config ->
                            if (!sharing) {
                                sharing = true
                                scope.launch {
                                    try {
                                        val result = ImageProcessor.compressAndExport(context.applicationContext,
                                            item.photo, config, saveToGallery = false)
                                        sharePhoto(context, result)
                                    } catch (exception: CancellationException) {
                                        throw exception
                                    } catch (_: Exception) {
                                        messages.showSnackbar("Couldn’t share this photo.")
                                    } finally {
                                        sharing = false
                                    }
                                }
                            }
                        }
                        DarkroomTab.Privacy -> PrivacyVault(onSaved) { privacyBusy = it }
                        DarkroomTab.Lab -> Lab(
                            records, theme,
                            onTheme = { theme = it; preferences.edit().putString("theme", it.name).apply() },
                            onClear = { saveRecords(emptyList()) },
                            onRecipe = { studio.setConfig(it); tab = DarkroomTab.Studio }
                        )
                    }
                }
            }
        }
    }
}

internal fun sharePhoto(context: Context, result: ExportOutcome) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = result.mimeType
        putExtra(Intent.EXTRA_STREAM, result.outputUri)
        clipData = ClipData.newUri(context.contentResolver, result.outputFileName, result.outputUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Lab(
    records: List<ExportRecord>,
    theme: ThemePreference,
    onTheme: (ThemePreference) -> Unit,
    onClear: () -> Unit,
    onRecipe: (CompressionConfig) -> Unit
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val saved = records.sumOf { (it.originalBytes - it.outputBytes).coerceAtLeast(0) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Lab") }, actions = {
            OutlinedButton({ confirmClear = true }, enabled = records.isNotEmpty(), modifier = Modifier.padding(end = 12.dp)) {
                Text("Clear Log")
            }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DarkroomCard {
                Text("Storage Reclaimed", style = MaterialTheme.typography.labelLarge)
                Text(ImageMath.formatByteSize(saved), fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.headlineLarge)
                Text("${records.size} exports", fontFamily = FontFamily.Monospace)
                if (saved > 0) {
                    val groups = records.groupBy { it.formatName }.mapValues { (_, group) ->
                        group.sumOf { (it.originalBytes - it.outputBytes).coerceAtLeast(0) }
                    }.filterValues { it > 0 }
                    val colors = LocalDarkroomColors.current
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        groups.forEach { (format, size) ->
                            val color = when (format) {
                                "WebP" -> colors.emerald
                                "JPEG" -> colors.amber
                                else -> MaterialTheme.colorScheme.outline
                            }
                            Surface(Modifier.weight(size.toFloat()).height(6.dp), color = color,
                                shape = MaterialTheme.shapes.small) {}
                        }
                    }
                    Text(groups.entries.joinToString("  ·  ") { "${it.key} ${it.value * 100 / saved}%" },
                        fontFamily = FontFamily.Monospace)
                }
            }
            Text("Saved Darkroom Recipes", style = MaterialTheme.typography.titleMedium)
            DarkroomCard {
                RecipeRow("Social & Messaging", "1440 px · WebP 78% · Strip EXIF") {
                    onRecipe(CompressionConfig(quality = 78, resolution = ResolutionOption.MAX_1440, activePreset = null))
                }
                HorizontalDivider()
                RecipeRow("Document / ID Scan", "1200 px · JPEG 70% · Keep Date") {
                    onRecipe(CompressionConfig(quality = 70, resolution = ResolutionOption.MAX_1200,
                        format = OutputFormat.JPEG, activePreset = null, keepCaptureDate = true))
                }
            }
            Text("Recent Exports", style = MaterialTheme.typography.titleMedium)
            DarkroomCard {
                if (records.isEmpty()) Text("No recent exports")
                records.take(20).forEach { record ->
                    ListItem(
                        headlineContent = { Text(record.fileName) },
                        supportingContent = {
                            Text("${ImageMath.formatByteSize(record.originalBytes)} → ${ImageMath.formatByteSize(record.outputBytes)}",
                                fontFamily = FontFamily.Monospace)
                        }
                    )
                }
            }
            Text("Theme Appearance", style = MaterialTheme.typography.titleMedium)
            DarkroomCard {
                ThemePreference.entries.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(item == theme, { onTheme(item) })
                        Text(item.label)
                    }
                }
            }
            DarkroomCard { Text("Photos are processed on this device.") }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear export history?") },
            text = { Text("Saved photos stay in your gallery.") },
            confirmButton = { TextButton({ onClear(); confirmClear = false }) { Text("Clear Log") } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RecipeRow(name: String, details: String, apply: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(details, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(apply, modifier = Modifier.heightIn(min = 48.dp)) { Text("Apply") }
    }
}
