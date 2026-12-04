package com.pixmori.litepix.app.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun labSettingsOpensOfflinePrivacyPolicyAndLicense() {
    composeTestRule.setContent { Darkroom() }

    composeTestRule.onNodeWithText("Lab").performClick()
    composeTestRule.onNodeWithContentDescription("Settings").performClick()
    composeTestRule.onNodeWithText("Theme Appearance").assertExists()
    composeTestRule.onNodeWithText("Privacy Policy").performClick()
    composeTestRule.onNodeWithText("LitePix Privacy Policy", substring = true).assertExists()
    composeTestRule.onNodeWithText("Back").performClick()
    composeTestRule.onNodeWithText("Open Source License").performClick()
    composeTestRule.onNodeWithText("MIT License", substring = true).assertExists()
    composeTestRule.runOnUiThread { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeTestRule.onNodeWithText("Back").performClick()
    composeTestRule.onNodeWithContentDescription("Settings").assertExists()
  }

  @Test
  fun emptyStudioOffersPhotoSelectionBeforeSave() {
    var pickerRequested = false
    composeTestRule.setContent {
      LitePixTheme {
        StudioContent(MainScreenUiState(), onPick = { pickerRequested = true }, onSelect = {}, onSave = {})
      }
    }
    composeTestRule.onNodeWithText("Compress and save").assertDoesNotExist()
    composeTestRule.onNodeWithText("Choose photos").performClick()
    composeTestRule.runOnIdle { assertTrue(pickerRequested) }
  }
}
