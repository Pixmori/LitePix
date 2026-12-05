package com.pixmori.litepix.app.ui.main

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.content.FileProvider
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private fun text(id: Int) = composeTestRule.activity.getString(id)

  @Test
  fun privacyRedactionsSurviveStateRestoration() {
    val context = composeTestRule.activity
    val shared = File(context.cacheDir, "shared").apply { mkdirs() }
    val photo = File.createTempFile("vault-restore-", ".jpg", shared)
    try {
      val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
      try {
        photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
      } finally {
        bitmap.recycle()
      }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
      val handoff = mutableStateOf<String?>(uri.toString())
      val restoration = StateRestorationTester(composeTestRule)
      restoration.setContent {
        LitePixTheme {
          PrivacyVault(onSaved = {}, handoffUri = handoff.value, onConsumeHandoff = { handoff.value = null }) {}
        }
      }
      val preview = text(R.string.privacy_redaction_preview_cd)
      composeTestRule.waitUntil(10_000) {
        composeTestRule.onAllNodes(hasContentDescription(preview)).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithContentDescription(preview).performScrollTo().performTouchInput {
        swipe(Offset(width * 0.2f, height * 0.2f), Offset(width * 0.75f, height * 0.65f))
      }
      val marked = context.getString(R.string.privacy_redaction_count, 1)
      composeTestRule.onNodeWithText(marked).assertExists()

      restoration.emulateSavedInstanceStateRestore()
      composeTestRule.waitUntil(10_000) {
        composeTestRule.onAllNodes(hasContentDescription(preview)).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithText(marked).assertExists()
    } finally {
      photo.delete()
    }
  }

  @Test
  fun labSettingsOpensOfflinePrivacyPolicyAndLicense() {
    composeTestRule.setContent { Darkroom() }

    composeTestRule.onNodeWithText(text(R.string.tab_lab)).performClick()
    composeTestRule.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
    composeTestRule.onNodeWithText(text(R.string.settings_theme_appearance)).assertExists()
    composeTestRule.onNodeWithText(text(R.string.settings_privacy_policy)).performClick()
    composeTestRule.onNodeWithText("LitePix Privacy Policy", substring = true).assertExists()
    composeTestRule.onNodeWithText(text(R.string.action_back)).performClick()
    composeTestRule.onNodeWithText(text(R.string.settings_license)).performClick()
    composeTestRule.onNodeWithText("MIT License", substring = true).assertExists()
    composeTestRule.runOnUiThread { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
    composeTestRule.onNodeWithText(text(R.string.action_back)).performClick()
    composeTestRule.onNodeWithContentDescription(text(R.string.settings_title)).assertExists()
  }

  @Test
  fun emptyStudioOffersPhotoSelectionBeforeSave() {
    var pickerRequested = false
    composeTestRule.setContent {
      LitePixTheme {
        StudioContent(MainScreenUiState(), onPick = { pickerRequested = true }, onSelect = {}, onSave = {})
      }
    }
    composeTestRule.onNodeWithText(text(R.string.studio_save)).assertDoesNotExist()
    composeTestRule.onNodeWithText(text(R.string.studio_choose)).performClick()
    composeTestRule.runOnIdle { assertTrue(pickerRequested) }
  }
}
