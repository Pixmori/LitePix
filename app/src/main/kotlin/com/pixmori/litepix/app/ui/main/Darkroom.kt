package com.pixmori.litepix.app.ui.main

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.view.WindowCompat
import com.pixmori.litepix.app.data.*
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private enum class DarkroomTab { Studio, Privacy, Lab }

@Composable
fun Darkroom(studio: MainScreenViewModel = viewModel()) {
    val context = LocalContext.current
    val studioState by studio.uiState.collectAsStateWithLifecycle()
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
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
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
        val page = settingsPage
        if (page != null) {
            val goBack = {
                settingsPage = if (page == SettingsPage.Main) null else SettingsPage.Main
            }
            BackHandler(onBack = goBack)
            LitePixSettings(
                page, theme,
                onTheme = { theme = it; preferences.edit().putString("theme", it.name).apply() },
                onOpen = { settingsPage = it },
                onBack = goBack
            )
            return@LitePixTheme
        }
        Scaffold(
            snackbarHost = { SnackbarHost(messages) },
            bottomBar = {
                val optical = LocalDarkroomColors.current
                val scheme = MaterialTheme.colorScheme
                Row(
                    Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DarkroomTab.entries.forEach { item ->
                        val icon = when (item) {
                            DarkroomTab.Studio -> Icons.Outlined.PhotoCamera
                            DarkroomTab.Privacy -> Icons.Outlined.Shield
                            DarkroomTab.Lab -> Icons.Outlined.History
                        }
                        val selected = tab == item
                        val ink = if (selected) optical.accentInk else scheme.onSurfaceVariant
                        Row(
                            Modifier.weight(1f).heightIn(min = 56.dp).clip(OpticalCut)
                                .background(if (selected) optical.amberTint else scheme.surface)
                                .border(1.dp, if (selected) optical.amber else optical.hairlineStrong, OpticalCut)
                                .selectable(selected, !privacyBusy || selected, Role.Tab) { tab = item }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = ink, modifier = Modifier.size(15.dp))
                            Text(item.name, color = ink, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        ) { padding ->
            val dockInsets = PaddingValues(bottom = padding.calculateBottomPadding())
            Box(Modifier.fillMaxSize().padding(dockInsets).consumeWindowInsets(dockInsets)) {
                stateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        DarkroomTab.Studio -> MainScreen(studio, onSaved) { outputs ->
                            try {
                                sharePhotos(context, outputs)
                            } catch (_: Exception) {
                                scope.launch { messages.showSnackbar("Couldn’t open the share panel.") }
                            }
                        }
                        DarkroomTab.Privacy -> PrivacyVault(onSaved) { privacyBusy = it }
                        DarkroomTab.Lab -> Lab(
                            records, recipesEnabled = !studioState.busy,
                            onSettings = { settingsPage = SettingsPage.Main },
                            onClear = { saveRecords(emptyList()) },
                            onRecipe = {
                                if (!studio.uiState.value.busy) {
                                    studio.setConfig(context.applicationContext, it)
                                    tab = DarkroomTab.Studio
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

internal fun sharePhoto(context: Context, result: ExportOutcome) {
    sharePhotos(context, listOf(result))
}

private fun sharePhotos(context: Context, outputs: List<ExportOutcome>) {
    if (outputs.isEmpty()) return
    val first = outputs.first()
    val multiple = outputs.size > 1
    val send = Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = outputs.map { it.mimeType }.distinct().singleOrNull() ?: "image/*"
        if (multiple) {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(outputs.map { it.outputUri }))
        } else {
            putExtra(Intent.EXTRA_STREAM, first.outputUri)
        }
        clipData = ClipData.newUri(context.contentResolver, first.outputFileName, first.outputUri).apply {
            outputs.drop(1).forEach { addItem(ClipData.Item(it.outputUri)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Lab(
    records: List<ExportRecord>,
    recipesEnabled: Boolean,
    onSettings: () -> Unit,
    onClear: () -> Unit,
    onRecipe: (CompressionConfig) -> Unit
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val saved = records.sumOf { (it.originalBytes - it.outputBytes).coerceAtLeast(0) }
    Scaffold(topBar = {
        OpticalHeader("Lab", "${records.size} EXPORTS") {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            IconButton(onSettings, modifier = Modifier.size(48.dp), interactionSource = interaction) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = if (pressed) LocalDarkroomColors.current.accentInk
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DarkroomCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Total Output Size Reduction", style = MaterialTheme.typography.labelLarge)
                        Text(ImageMath.formatByteSize(saved), fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.headlineLarge)
                    }
                    Text("${records.size} exports", fontFamily = FontFamily.Monospace,
                        color = LocalDarkroomColors.current.accentInk)
                }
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
                RecipeRow("Social & Messaging", "1440 px · WebP 78% · Strip EXIF", recipesEnabled) {
                    onRecipe(CompressionConfig(quality = 78, resolution = ResolutionOption.MAX_1440, activePreset = null))
                }
                HorizontalDivider()
                RecipeRow("Document / ID Scan", "1200 px · JPEG 70% · Keep Date", recipesEnabled) {
                    onRecipe(CompressionConfig(quality = 70, resolution = ResolutionOption.MAX_1200,
                        format = OutputFormat.JPEG, activePreset = null, keepCaptureDate = true))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Recent Exports",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(
                    onClick = { confirmClear = true },
                    enabled = records.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Clear Log") }
            }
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
            DarkroomCard { Text("Photos are processed on this device.") }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = OpticalCut,
            title = { Text("Clear export history?") },
            text = { Text("Saved photos stay in your gallery.") },
            confirmButton = { OpticalAction({ onClear(); confirmClear = false }, primary = true) { Text("Clear Log") } },
            dismissButton = { OpticalAction({ confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RecipeRow(name: String, details: String, enabled: Boolean, apply: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(details, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(
            onClick = apply,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = LocalDarkroomColors.current.accentInk)
        ) {
            Text("Apply")
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
