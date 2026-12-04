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
import androidx.compose.ui.unit.dp
import com.pixmori.litepix.app.data.ThemePreference

internal enum class SettingsPage(val title: String, val asset: String? = null) {
    Main("Settings"),
    Privacy("Privacy Policy", "privacy-policy.txt"),
    License("Open Source License", "litepix-license.txt")
}

@Composable
internal fun LitePixSettings(
    page: SettingsPage,
    theme: ThemePreference,
    onTheme: (ThemePreference) -> Unit,
    onOpen: (SettingsPage) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    Scaffold(topBar = {
        OpticalHeader(page.title) {
            OpticalAction(onBack) { Text("Back") }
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
                Text("Theme Appearance", style = MaterialTheme.typography.titleMedium)
                DarkroomCard {
                    ThemePreference.entries.forEach { item ->
                        OpticalChoice(item == theme, { onTheme(item) }, item.label, modifier = Modifier.fillMaxWidth())
                    }
                }
                OpticalAction({ onOpen(SettingsPage.Privacy) }, modifier = Modifier.fillMaxWidth()) {
                    Text(SettingsPage.Privacy.title)
                }
                OpticalAction({ onOpen(SettingsPage.License) }, modifier = Modifier.fillMaxWidth()) {
                    Text(SettingsPage.License.title)
                }
                Text("LitePix $version", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
