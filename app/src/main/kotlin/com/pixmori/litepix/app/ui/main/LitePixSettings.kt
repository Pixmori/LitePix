package com.pixmori.litepix.app.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.LanguagePreference
import com.pixmori.litepix.app.data.ThemePreference

internal enum class SettingsPage(val titleRes: Int, val asset: String? = null) {
    Main(R.string.settings_title),
    Privacy(R.string.settings_privacy_policy, "privacy-policy.txt"),
    License(R.string.settings_license, "litepix-license.txt")
}

@Composable
internal fun LitePixSettings(
    page: SettingsPage,
    theme: ThemePreference,
    language: LanguagePreference,
    onTheme: (ThemePreference) -> Unit,
    onLanguage: (LanguagePreference) -> Unit,
    onOpen: (SettingsPage) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    Scaffold(topBar = {
        OpticalHeader(stringResource(page.titleRes)) {
            OpticalAction(onBack) { Text(stringResource(R.string.action_back)) }
        }
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val asset = page.asset
            if (asset != null) {
                val content = remember(context, asset) {
                    val text = context.assets.open(asset).bufferedReader().use { it.readText() }
                    if (page == SettingsPage.License) {
                        val fontLicense = context.assets.open("instrument-sans-license.txt")
                            .bufferedReader().use { it.readText() }
                        "$text\n\nInstrument Sans\n\n$fontLicense"
                    } else {
                        text
                    }
                }
                SelectionContainer { Text(content, style = MaterialTheme.typography.bodyMedium) }
            } else {
                Text(stringResource(R.string.settings_theme_appearance), style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    ThemePreference.entries.forEach { item ->
                        val label = stringResource(
                            when (item) {
                                ThemePreference.SYSTEM -> R.string.theme_system
                                ThemePreference.DARK -> R.string.theme_dark
                                ThemePreference.LIGHT -> R.string.theme_light
                            }
                        )
                        OpticalChoice(item == theme, { onTheme(item) }, label, modifier = Modifier.fillMaxWidth())
                    }
                }
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    LanguagePreference.entries.forEach { item ->
                        val label = if (item == LanguagePreference.SYSTEM) stringResource(R.string.language_system)
                            else item.nativeLabel
                        OpticalChoice(item == language, { onLanguage(item) }, label, modifier = Modifier.fillMaxWidth())
                    }
                }
                OpticalAction({ onOpen(SettingsPage.Privacy) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(SettingsPage.Privacy.titleRes))
                }
                OpticalAction({ onOpen(SettingsPage.License) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(SettingsPage.License.titleRes))
                }
                Text("${stringResource(R.string.app_name)} $version", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
