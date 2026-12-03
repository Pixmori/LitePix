package com.example.litepix.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.litepix.ui.theme.LitePixTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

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
