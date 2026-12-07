package com.pixmori.litepix.app.ui.main

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.app.Activity
import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.view.WindowCompat
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.*
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class DarkroomTab { Studio, Privacy, Lab }

@OptIn(ExperimentalCoroutinesApi::class)
private val prefsWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

@Composable
fun Darkroom(
    studio: MainScreenViewModel = viewModel(),
    incomingUris: List<Uri> = emptyList(),
    incomingVersion: Int = 0,
    onConsumeIncoming: () -> Unit = {}
) {
    val context = LocalContext.current
    val studioState by studio.uiState.collectAsStateWithLifecycle()
    val preferences = remember(context) { context.getSharedPreferences("darkroom", Context.MODE_PRIVATE) }
    val historyPrefs = remember(context) { context.getSharedPreferences("darkroom_history", Context.MODE_PRIVATE) }
    var theme by remember {
        mutableStateOf(ThemePreference.entries.firstOrNull { it.name == preferences.getString("theme", null) }
            ?: ThemePreference.DARK)
    }
    var language by remember {
        mutableStateOf(LanguagePreference.entries.firstOrNull { it.name == preferences.getString("language", null) }
            ?: LanguagePreference.SYSTEM)
    }
    var records by remember {
        val currentRaw = historyPrefs.getString("exports", null)
        val initialRaw = if (currentRaw != null) {
            currentRaw
        } else {
            val legacy = preferences.getString("exports", null)
            if (legacy != null) {
                historyPrefs.edit().putString("exports", legacy).apply()
                preferences.edit().remove("exports").apply()
            }
            legacy
        }
        mutableStateOf(DarkroomRecords.decodeRecords(initialRaw))
    }
    var customRecipes by remember {
        mutableStateOf(DarkroomRecords.decodeRecipes(preferences.getString("recipes", null)))
    }
    val scope = rememberCoroutineScope()
    val saveRecords: (List<ExportRecord>) -> Unit = { updated ->
        val capped = updated.take(DarkroomRecords.MAX_RECORDS)
        records = capped
        scope.launch(prefsWriteDispatcher) {
            historyPrefs.edit().putString("exports", DarkroomRecords.encodeRecords(capped)).apply()
        }
    }
    val saveRecipes: (List<DarkroomRecipe>) -> Unit = { updated ->
        customRecipes = updated
        scope.launch(prefsWriteDispatcher) {
            preferences.edit().putString("recipes", DarkroomRecords.encodeRecipes(updated)).apply()
        }
    }
    val onSaved: (ExportRecord) -> Unit = { saveRecords(DarkroomRecords.appendRecord(records, it)) }
    var tab by rememberSaveable { mutableStateOf(DarkroomTab.Studio) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val messages = remember { SnackbarHostState() }
    var privacyBusy by remember { mutableStateOf(false) }
    var privacyHandoffUri by remember { mutableStateOf<String?>(null) }
    var privacyHandoffVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(incomingVersion, privacyBusy) {
        if (incomingUris.isEmpty() || privacyBusy) return@LaunchedEffect
        while (studio.uiState.value.busy) {
            studio.uiState.first { !it.busy }
        }
        if (privacyBusy) return@LaunchedEffect
        settingsPage = null
        tab = DarkroomTab.Studio
        studio.selectPhotos(context.applicationContext, incomingUris, append = false)
        onConsumeIncoming()
    }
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
                page = page,
                theme = theme,
                language = language,
                onTheme = { theme = it; preferences.edit().putString("theme", it.name).apply() },
                onLanguage = {
                    if (it != language) {
                        language = it
                        preferences.edit().putString("language", it.name).commit()
                        (context as? Activity)?.recreate()
                    }
                },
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
                        val tabLabel = stringResource(
                            when (item) {
                                DarkroomTab.Studio -> R.string.tab_studio
                                DarkroomTab.Privacy -> R.string.tab_privacy
                                DarkroomTab.Lab -> R.string.tab_lab
                            }
                        )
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
                            Text(tabLabel, color = ink, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        ) { padding ->
            val dockInsets = PaddingValues(bottom = padding.calculateBottomPadding())
            Box(Modifier.fillMaxSize().padding(dockInsets).consumeWindowInsets(dockInsets)) {
                stateHolder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        DarkroomTab.Studio -> MainScreen(
                            viewModel = studio,
                            onSaved = onSaved,
                            onSaveRecipe = { name, config ->
                                val recipe = DarkroomRecipe.fromConfig(UUID.randomUUID().toString(), name, config)
                                saveRecipes(listOf(recipe) + customRecipes)
                                scope.launch { messages.showSnackbar(context.getString(R.string.studio_recipe_saved, name)) }
                            },
                            onOpenInPrivacy = { uriString ->
                                if (!privacyBusy) {
                                    privacyHandoffUri = uriString
                                    privacyHandoffVersion += 1
                                    tab = DarkroomTab.Privacy
                                }
                            }
                        ) { outputs ->
                            try {
                                sharePhotos(context, outputs)
                            } catch (_: Exception) {
                                scope.launch { messages.showSnackbar(context.getString(R.string.share_panel_failed)) }
                            }
                        }
                        DarkroomTab.Privacy -> PrivacyVault(
                            onSaved = onSaved,
                            studioActivePhoto = studioState.activePhoto?.photo,
                            handoffUri = privacyHandoffUri,
                            handoffVersion = privacyHandoffVersion,
                            onConsumeHandoff = { privacyHandoffUri = null }
                        ) { privacyBusy = it }
                        DarkroomTab.Lab -> Lab(
                            records = records,
                            customRecipes = customRecipes,
                            recipesEnabled = !studioState.busy,
                            onSettings = { settingsPage = SettingsPage.Main },
                            onClear = { saveRecords(emptyList()) },
                            onDeleteRecipe = { id -> saveRecipes(customRecipes.filterNot { it.id == id }) },
                            onShareRecord = { record ->
                                scope.launch {
                                    val uriStr = record.outputUri ?: return@launch
                                    val uri = Uri.parse(uriStr)
                                    val available = withContext(Dispatchers.IO) {
                                        runCatching {
                                            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                                        }.getOrDefault(false)
                                    }
                                    if (!available) {
                                        messages.showSnackbar(context.getString(R.string.lab_export_missing))
                                        return@launch
                                    }
                                    try {
                                        val mime = record.mimeType ?: context.contentResolver.getType(uri) ?: "image/*"
                                        sharePhotos(
                                            context,
                                            listOf(ExportOutcome(uri, record.fileName, record.outputBytes, mime, record))
                                        )
                                    } catch (_: Exception) {
                                        messages.showSnackbar(context.getString(R.string.share_panel_failed))
                                    }
                                }
                            },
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

internal fun sharePhotos(context: Context, outputs: List<ExportOutcome>) {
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
    customRecipes: List<DarkroomRecipe>,
    recipesEnabled: Boolean,
    onSettings: () -> Unit,
    onClear: () -> Unit,
    onDeleteRecipe: (String) -> Unit,
    onShareRecord: (ExportRecord) -> Unit,
    onRecipe: (CompressionConfig) -> Unit
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val saved = DarkroomRecords.totalSavedBytes(records)
    Scaffold(topBar = {
        OpticalHeader(stringResource(R.string.tab_lab), stringResource(R.string.lab_exports_note, records.size)) {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            IconButton(onSettings, modifier = Modifier.size(48.dp), interactionSource = interaction) {
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.settings_title),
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
                        Text(stringResource(R.string.lab_total_reduction), style = MaterialTheme.typography.labelLarge)
                        Text(ImageMath.formatByteSize(saved), fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.headlineLarge)
                    }
                    Text(stringResource(R.string.lab_exports_count, records.size), fontFamily = FontFamily.Monospace,
                        color = LocalDarkroomColors.current.accentInk)
                }
                if (saved > 0) {
                    val groups = DarkroomRecords.savingsByFormat(records)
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
            Text(stringResource(R.string.lab_saved_recipes), style = MaterialTheme.typography.titleMedium)
            DarkroomCard {
                val origLabel = stringResource(R.string.resolution_orig)
                val keepDateLabel = stringResource(R.string.lab_recipe_keep_date)
                val stripExifLabel = stringResource(R.string.lab_recipe_strip_exif)
                customRecipes.forEach { recipe ->
                    val cropLabel = when (val aspect = recipe.resolveCropAspect()) {
                        CropAspectRatio.ORIGINAL -> null
                        CropAspectRatio.FREE -> stringResource(R.string.crop_free)
                        else -> aspect.label
                    }
                    val mattingLabel = when (recipe.resolveMattingStyle()) {
                        MattingStyle.NONE -> null
                        MattingStyle.GALLERY_WHITE -> stringResource(R.string.matting_white)
                        MattingStyle.OBSIDIAN_BLACK -> stringResource(R.string.matting_obsidian)
                    }
                    RecipeRow(
                        name = recipe.name,
                        details = recipe.summaryLine(
                            origLabel = origLabel,
                            keepDateLabel = keepDateLabel,
                            stripExifLabel = stripExifLabel,
                            cropLabel = cropLabel,
                            mattingLabel = mattingLabel
                        ),
                        enabled = recipesEnabled,
                        onDelete = { onDeleteRecipe(recipe.id) },
                        apply = { onRecipe(recipe.toCompressionConfig()) }
                    )
                    HorizontalDivider()
                }
                RecipeRow(
                    stringResource(R.string.lab_recipe_social),
                    stringResource(R.string.lab_recipe_social_desc),
                    recipesEnabled
                ) {
                    onRecipe(CompressionConfig(quality = 78, resolution = ResolutionOption.MAX_1440, activePreset = null))
                }
                HorizontalDivider()
                RecipeRow(
                    stringResource(R.string.lab_recipe_document),
                    stringResource(R.string.lab_recipe_document_desc),
                    recipesEnabled
                ) {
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
                    stringResource(R.string.lab_recent_exports),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(
                    onClick = { confirmClear = true },
                    enabled = records.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.lab_clear_log)) }
            }
            DarkroomCard {
                if (records.isEmpty()) Text(stringResource(R.string.lab_no_recent_exports))
                records.take(20).forEach { record ->
                    ListItem(
                        headlineContent = { Text(record.fileName) },
                        supportingContent = {
                            Text("${ImageMath.formatByteSize(record.originalBytes)} → ${ImageMath.formatByteSize(record.outputBytes)}",
                                fontFamily = FontFamily.Monospace)
                        },
                        trailingContent = if (record.outputUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            {
                                IconButton(
                                    onClick = { onShareRecord(record) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Share,
                                        contentDescription = stringResource(R.string.lab_share_export_cd, record.fileName),
                                        tint = LocalDarkroomColors.current.accentInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null
                    )
                }
            }
            DarkroomCard { Text(stringResource(R.string.lab_offline_guarantee)) }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = OpticalCut,
            title = { Text(stringResource(R.string.lab_clear_history_title)) },
            text = { Text(stringResource(R.string.lab_clear_history_body)) },
            confirmButton = {
                OpticalAction({ onClear(); confirmClear = false }, primary = true) {
                    Text(stringResource(R.string.lab_clear_log))
                }
            },
            dismissButton = {
                OpticalAction({ confirmClear = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun RecipeRow(
    name: String,
    details: String,
    enabled: Boolean,
    onDelete: (() -> Unit)? = null,
    apply: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(details, style = MaterialTheme.typography.bodySmall)
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.lab_delete_recipe_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        TextButton(
            onClick = apply,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = LocalDarkroomColors.current.accentInk)
        ) {
            Text(stringResource(R.string.action_apply))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
