package com.pixmori.litepix.app.ui.main

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.pixmori.litepix.app.R
import com.pixmori.litepix.app.data.CompressionConfig
import com.pixmori.litepix.app.data.CropAspectRatio
import com.pixmori.litepix.app.data.ExifMetadataReport
import com.pixmori.litepix.app.data.ExportOutcome
import com.pixmori.litepix.app.data.ExportRecord
import com.pixmori.litepix.app.data.QueuedPhoto
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import java.io.File
import org.junit.Assert.assertEquals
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
  fun privacyVaultMetadataInspectorZoomModeAndChipRemovalWork() {
    val context = composeTestRule.activity
    val shared = File(context.cacheDir, "shared").apply { mkdirs() }
    val photo = File.createTempFile("vault-meta-", ".jpg", shared)
    try {
      val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
      try {
        photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
      } finally {
        bitmap.recycle()
      }
      ExifInterface(photo).apply {
        setLatLong(35.6762, 139.6503)
        setAttribute(ExifInterface.TAG_MODEL, "LitePix Emulator Cam")
        setAttribute(ExifInterface.TAG_CAMERA_OWNER_NAME, "Test Photo Owner")
        setAttribute(ExifInterface.TAG_BODY_SERIAL_NUMBER, "BODY-12345")
        setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:07 10:30:00")
        saveAttributes()
      }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
      val handoff = mutableStateOf<String?>(uri.toString())
      composeTestRule.setContent {
        LitePixTheme {
          PrivacyVault(onSaved = {}, handoffUri = handoff.value, onConsumeHandoff = { handoff.value = null }) {}
        }
      }
      val preview = text(R.string.privacy_redaction_preview_cd)
      composeTestRule.waitUntil(10_000) {
        composeTestRule.onAllNodes(hasContentDescription(preview)).fetchSemanticsNodes().isNotEmpty()
      }

      // The inspector includes device identifiers that the summary leaves out.
      composeTestRule.onNodeWithText(text(R.string.action_show)).performScrollTo().performClick()
      composeTestRule.onAllNodesWithText("LitePix Emulator Cam", substring = true).assertCountEquals(2)
      composeTestRule.onNodeWithText("Test Photo Owner").assertExists()
      composeTestRule.onNodeWithText("BODY-12345").assertExists()

      // Draw a redaction box, toggle 2x Pan zoom mode + Reset, then remove via per-box delete chip
      composeTestRule.onNodeWithContentDescription(preview).performScrollTo().performTouchInput {
        swipe(Offset(width * 0.2f, height * 0.2f), Offset(width * 0.7f, height * 0.7f))
      }
      val marked = context.getString(R.string.privacy_redaction_count, 1)
      composeTestRule.onNodeWithText(marked).assertExists()

      composeTestRule.onNodeWithText(text(R.string.privacy_redaction_mode_zoom)).performScrollTo().performClick()
      composeTestRule.onNodeWithText(text(R.string.action_reset)).performScrollTo().performClick()

      composeTestRule.onNodeWithText(text(R.string.action_undo)).performScrollTo()
      val removeFirstCd = context.getString(R.string.privacy_redaction_remove_cd, 1)
      composeTestRule.onNodeWithContentDescription(removeFirstCd).performClick()
      composeTestRule.onNodeWithText(text(R.string.privacy_redaction_hint)).assertExists()

      repeat(3) {
        composeTestRule.onAllNodesWithText(text(R.string.privacy_scrub))[0].performScrollTo().performClick()
      }
      composeTestRule.onNodeWithText(text(R.string.privacy_scrub_save)).assertIsNotEnabled()
      composeTestRule.onNodeWithText(text(R.string.privacy_choose_scrub_action)).assertIsDisplayed()
    } finally {
      photo.delete()
    }
  }

  @Test
  fun privacyBatchKeepsUnreadablePhotosInItsSelectionCount() {
    val context = composeTestRule.activity
    val shared = File(context.cacheDir, "shared").apply { mkdirs() }
    val readable = File.createTempFile("vault-batch-", ".jpg", shared)
    val corrupt = File.createTempFile("vault-batch-corrupt-", ".jpg", shared)
    try {
      val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
      try {
        readable.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
      } finally {
        bitmap.recycle()
      }
      corrupt.writeText("not a photo")
      val picked = listOf(readable, File(shared, "missing-${readable.name}"), corrupt).map {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
      }
      val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
          override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
          ) {
            dispatchResult(requestCode, picked)
          }
        }
      }
      composeTestRule.setContent {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
          LitePixTheme { PrivacyVault(onSaved = {}) {} }
        }
      }
      composeTestRule.onNodeWithText(text(R.string.privacy_choose_photos)).performClick()
      val batchSave = text(R.string.privacy_scrub_save_batch)
      val skipped = context.getString(R.string.privacy_batch_unreadable, "2, 3")
      composeTestRule.waitUntil(10_000) {
        composeTestRule.onAllNodesWithText(skipped).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithText(batchSave).assertExists()
      composeTestRule.onNodeWithText(context.getString(R.string.privacy_batch_count, 3, 0)).assertExists()
      val preview = text(R.string.privacy_redaction_preview_cd)
      composeTestRule.waitUntil(5_000) {
        composeTestRule.onAllNodes(hasContentDescription(preview)).fetchSemanticsNodes().isNotEmpty()
      }

      readable.copyTo(corrupt, overwrite = true)
      composeTestRule.onNodeWithText(text(R.string.privacy_change_photo)).performClick()
      composeTestRule.waitUntil(5_000) {
        composeTestRule.onAllNodes(hasContentDescription(readable.name)).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithText(corrupt.name).performClick()
      composeTestRule.waitUntil(5_000) {
        composeTestRule.onAllNodes(hasContentDescription(corrupt.name)).fetchSemanticsNodes().isNotEmpty()
      }
    } finally {
      readable.delete()
      corrupt.delete()
    }
  }

  @Test
  fun studioResizesNarrowFreeCropTouchingTopEdge() {
    val bitmap = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
    val config = CompressionConfig(cropAspect = CropAspectRatio.FREE)
    var applied: CompressionConfig? = null
    composeTestRule.setContent {
      LitePixTheme {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          StudioSettings(config, true, { applied = it }, previewBitmap = bitmap)
        }
      }
    }
    composeTestRule.onNodeWithText(text(R.string.action_show)).performClick()
    composeTestRule.onNodeWithText(text(R.string.studio_select_crop_area)).performScrollTo().performClick()
    val crop = composeTestRule.onNodeWithContentDescription(text(R.string.studio_crop_preview_cd))
    crop.performTouchInput {
      swipe(Offset(width * 0.35f, height * 0.01f), Offset(width * 0.68f, height * 0.067f))
    }
    crop.performTouchInput {
      swipe(Offset(width * 0.35f, height * 0.01f), Offset(width * 0.50f, height * 0.01f))
    }
    composeTestRule.onNodeWithText(text(R.string.action_apply)).performClick()
    composeTestRule.runOnIdle { assertTrue(checkNotNull(applied?.customCropRect).left > 0.45f) }
  }

  @Test
  fun studioRotateFlipAndSaveRecipeFlowWorks() {
    val context = composeTestRule.activity
    val shared = File(context.cacheDir, "shared").apply { mkdirs() }
    val photo = File.createTempFile("studio-ui-", ".jpg", shared)
    try {
      val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
      try {
        photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
      } finally {
        bitmap.recycle()
      }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
      val vm = MainScreenViewModel()
      var savedName: String? = null
      var savedConfig: CompressionConfig? = null
      composeTestRule.setContent {
        LitePixTheme {
          MainScreen(
            viewModel = vm,
            onSaveRecipe = { name, config ->
              savedName = name
              savedConfig = config
            }
          )
        }
      }
      composeTestRule.runOnUiThread { vm.selectPhotos(context, listOf(uri)) }
      composeTestRule.waitUntil(10_000) {
        !vm.uiState.value.busy && vm.uiState.value.photos.isNotEmpty()
      }
      composeTestRule.runOnUiThread { vm.selectPhotos(context, listOf(uri), append = true) }
      composeTestRule.onNodeWithText(text(R.string.studio_already_in_queue)).assertIsDisplayed()

      // Expand Advanced Options, rotate 90° and flip horizontally
      composeTestRule.onNodeWithText(text(R.string.action_show)).performScrollTo().performClick()
      composeTestRule.onNodeWithText(text(R.string.studio_rotate_90)).performScrollTo().performClick()
      composeTestRule.onNodeWithText(text(R.string.studio_flip_h)).performScrollTo().performClick()
      composeTestRule.runOnIdle {
        assertEquals(90, vm.uiState.value.config.normalizedRotation)
        assertTrue(vm.uiState.value.config.flipHorizontal)
      }

      // Save as Darkroom Recipe
      composeTestRule.onNodeWithText(text(R.string.studio_save_recipe_cta)).performScrollTo().performClick()
      composeTestRule.onNodeWithText(text(R.string.studio_recipe_name_label)).performTextInput("Emulator Recipe")
      composeTestRule.onNodeWithText(text(R.string.action_save)).performClick()
      composeTestRule.runOnIdle {
        assertEquals("Emulator Recipe", savedName)
        assertEquals(90, savedConfig?.normalizedRotation)
      }
    } finally {
      composeTestRule.runOnUiThread { /* ViewModel clears temp shared cache if needed */ }
      photo.delete()
    }
  }

  @Test
  fun studioShowsSaveConfirmationBesideTheSaveButton() {
    val photo = QueuedPhoto("content://litepix/qa", "qa.jpg", 2048, 80, 80, ExifMetadataReport())
    val thumbnail = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
    val output = ExportOutcome(
      Uri.EMPTY, "qa_lite.webp", 1024, "image/webp",
      ExportRecord("qa", "qa_lite.webp", 2048, 1024, "WebP", true, 0)
    )
    val state = mutableStateOf(MainScreenUiState(photos = listOf(StudioPhoto(photo, thumbnail, 1))))
    composeTestRule.setContent {
      LitePixTheme {
        StudioContent(state.value, onPick = {}, onSelect = {}, onSave = {
          state.value = state.value.copy(exports = mapOf(photo.uriString to output))
        })
      }
    }
    composeTestRule.onNodeWithText(text(R.string.studio_save)).performClick()
    val saved = composeTestRule.activity.getString(R.string.studio_saved, "qa_lite.webp", "1 KB")
    composeTestRule.onNodeWithText(saved).assertIsDisplayed()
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
