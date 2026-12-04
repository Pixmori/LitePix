# LitePix Development Plan

**Repository:** `https://github.com/Pixmori/LitePix`  
**Package:** `com.pixmori.litepix.app`\
**Target Platform:** Android (`minSdk = 28`, `compileSdk = 36`, `targetSdk = 36`)
**Visual System:** Obsidian Darkroom × Swiss Minimalism (`design-system/litepix/MASTER.md` & `design-system/litepix/prototype.html`)

---

## 1. Core Product Constraints (Non-Negotiable)

- **Offline & Scoped Permissions:** Gallery export on Android 9 requires `WRITE_EXTERNAL_STORAGE` with `maxSdkVersion=28`. Android 10 and later use scoped storage. Keep network and broad media permissions out of the manifest.
- **System-Native Media Access:** Read images via Jetpack Photo Picker (`PickVisualMedia` / `PickMultipleVisualMedia`); export to gallery via `MediaStore.Images.Media` (`Pictures/LitePix`); share without gallery clutter via `FileProvider` (`cacheDir/shared/`).
- **Zero Native `.so` Dependencies:** Use Android built-in `BitmapFactory`, `Bitmap.compress`, `Matrix`, and `androidx.exifinterface:exifinterface` to avoid 16 KB page-size issues and keep binary size small.

---

## 2. Current Progress (Verified Baseline)

The Compose app has Studio, Privacy Vault, and Lab destinations based on the browser prototype. Studio uses real selected photos, Privacy Vault uses the photo's available metadata, and Lab reads the locally saved export history.

### Completed
- [x] **Launch screen:** Use the LitePix viewfinder on a black background through the Android 12+ system splash screen and the Android 9–11 starting window.
- [x] **Workflow audit fixes:** Verify GPS removal from granular JPEG exports, bound Studio export decode memory, label Lab's cumulative output size reduction, and disable recipe application during Studio processing.
- [x] **Android App Identity:** Use `com.pixmori.litepix.app` for the application ID, namespace, and Kotlin source and test packages. FileProvider derives its authority from the application ID.
- [x] **Launcher Icon:** Obsidian adaptive icon with an amber viewfinder, shared by the standard and round launcher entries.
- [x] **Project & SDK Configuration:** `app/build.gradle.kts` & `gradle/libs.versions.toml` configured with Kotlin `2.3.20`, Compose BOM `2026.03.01`, Material 3, Navigation 3, `androidx.exifinterface:1.4.0`, `material-icons-extended`, and `kotlinx-serialization-json:1.8.0`.
- [x] **Version-limited Storage Permission & FileProvider:** `app/src/main/AndroidManifest.xml` + `app/src/main/res/xml/file_paths.xml`.
- [x] **Design System & Interactive Prototype:** `design-system/litepix/MASTER.md` and `design-system/litepix/prototype.html` covering 3 screens (`Darkroom Studio`, `Privacy Vault`, `Darkroom Lab`) in both Obsidian Dark and Gallery Light modes.
- [x] **Compose Theme Tokens:** `ui/theme/Color.kt`, `ui/theme/Type.kt`, `ui/theme/Theme.kt` (including `LocalDarkroomColors` for `amber`, `emerald`, `alert`, `hairline`, `topSheen`).
- [x] **Open-Source Setup & Build Verification:** `README.md`, `LICENSE` (MIT), 6 atomic commits pushed to `Pixmori/LitePix` (`main`), `.\gradlew.bat testDebugUnitTest assembleDebug` passes.

### Current Android Entry Point
- [x] The single `Main` route opens the first Studio workflow through `MainScreen` and `MainScreenViewModel`.
- [x] Verified on Android 9 (API 28): cold launch, system document picker, rotated preview, runtime storage permission, and WebP export to `Pictures/LitePix`.
- [x] Connect Studio, Privacy Vault, and Lab through the bottom navigation dock.

---

## 3. Next-Phase Tasks

### Phase 1 — Core Offline Image & EXIF Engine (`data/`)
- [x] **1.1 Image Models & Estimation Math (`data/ImageModels.kt`):**
  - Define `OutputFormat` (`WEBP`, `JPEG`, `PNG`), `ResolutionOption` (`ORIGINAL`, `MAX_1920`, `MAX_1080`, `MAX_1440`), `TargetPreset` (`UNDER_200KB`, `UNDER_500KB`, `BALANCED`, `ARCHIVE`), `QueuedPhoto`, `ExifMetadataReport`, `ScrubSelection`, `ExportRecord`, `DarkroomRecipe`, and `ThemePreference`.
  - Implement pure-Kotlin helper functions for `inSampleSize` calculation, scaled target dimensions, and estimated output byte calculation (fully unit-testable without Android Context).
- [ ] **1.2 Image & EXIF Processor (`data/ImageProcessor.kt`) — Studio WebP path verified on API 36:**
  - `inspectImage(context, uri)`: read file name/size via `ContentResolver`, bounds via `BitmapFactory.Options(inJustDecodeBounds = true)`, and EXIF fields (`GPS` lat/lng/altitude, camera make/model, lens/exposure, timestamp, `TAG_ORIENTATION`, total populated tag count).
  - `loadOrientedPreview(context, uri, maxEdge = 1080)`: decode downsampled `Bitmap` and normalize rotation using EXIF `Orientation` + `Matrix` so portrait photos never display or export rotated.
  - `compressAndExport(...)`: decode with `inSampleSize`, apply orientation `Matrix`, scale to max edge, compress (`WEBP_LOSSY` on API 30+, `WEBP` on API 29, `JPEG`, `PNG`) while stripping metadata cleanly, and write either to `MediaStore` (`Pictures/LitePix`) or `cacheDir/shared/` (`FileProvider` URI for Clean Share).
  - `scrubExifAndExport(...)`: granular metadata removal (`GPS & Altitude`, `Device & Lens`, `Timestamp`, optional `ICC/Full re-encode`) with verified clean copy output.
- [ ] **1.3 Local Ledger & Preferences Store (`data/RecordsStore.kt`):**
  - [x] Persist gallery export history and appearance with SharedPreferences. Lab derives storage savings and format breakdown from actual exports.
  - Persist `ExportRecord` list, total bytes reclaimed, format breakdown (WebP / JPEG / EXIF-only), custom/default `DarkroomRecipe` presets, and user preferences (`ThemePreference`, default quality/format) via `SharedPreferences` + `kotlinx.serialization.json`.

### Phase 2 — State & ViewModel Architecture (`ui/`)
- [ ] **2.1 Unified State & Actions (`ui/LitePixViewModel.kt`):**
  - Manage bottom-dock tab navigation (`Studio`, `Privacy`, `Lab`).
  - Manage Studio batch queue, active preview index, `Before/After` split ratio, `1:1 Loupe` zoom toggle, preset selection, quality slider (`15..100`), resolution, format, and `Strip EXIF` toggle.
  - Manage Privacy Vault selected photo, parsed `ExifMetadataReport`, granular `Scrub` / `Keep` toggles, and clean confirmation state.
  - Manage Lab ledger summary, recipe application (one-tap apply to Studio), history clearing, and live app theme switching (`System` / `Obsidian Dark` / `Gallery Light`).
  - Expose one-shot UI events for `Clean Share` intent launching and snackbar feedback.

### Phase 3 — Optical Darkroom Compose UI (`ui/screens/`)
- [ ] **3.1 Shared Darkroom Components (`ui/components/`):**
  - [x] Compose viewfinder reticle, vernier tick marks, monospace readouts, and bottom navigation.
  - [x] Custom Compose controls across Studio, Privacy Vault, and Lab with chamfered actions, calibrated sliders, an instrument-grid empty state, and a custom dock.
  - Corner-reticle viewfinder frame, Vernier tick-scale quality slider, segmented pill groups, `tabular-nums` metric readouts, and bottom precision navigation dock (`>= 48dp` touch targets, edge-to-edge safe-area padding, zero Emoji icons).
- [ ] **3.2 `StudioScreen.kt` (Tab 01):**
  - [x] System `PickMultipleVisualMedia` launcher (up to 20 photos), thumbnail filmstrip, oriented preview, and source dimensions and size.
  - [x] Sequential Balanced WebP export of the selected photo or batch to `Pictures/LitePix`, with progress and retry for unsaved photos.
  - [x] Encoded Before/After preview with drag divider, pixel-scale preview loupe, estimated size and savings, target presets, quality slider, and resolution/format selectors.
  - [x] Per-photo byte limit with 200 KB and 500 KB presets and custom input. Review measured outputs before saving or sharing. JPEG and WebP can lower quality and resize; PNG resizes while retaining its format.
  - [x] Share the prepared batch from temporary FileProvider copies. The review identifies failures and excludes them from the shared output.
- [ ] **3.3 `PrivacyVaultScreen.kt` (Tab 02):**
  - [x] Single-photo picker, GPS radar, JPEG field controls, full re-encode when granular cleanup is unavailable, gallery save, and system share.
  - Single-photo `PickVisualMedia` launcher, GPS exposure radar card (`EXPOSED` vs `REDACTED · NO GPS`), granular metadata toggle rows (`Scrub` / `Keep`), `Scrub Selected & Save` + `Clean Share` CTAs.
- [ ] **3.4 `LabScreen.kt` (Tab 03):**
  - [x] Storage reclaimed, format breakdown, built-in recipes, recent exports, clear history, and persistent theme selection.
  - Storage Reclaimed summary with 3-segment breakdown bar (`WebP` / `JPEG` / `EXIF`), Saved Darkroom Recipes (tap to apply), Recent Exports list with `Clear Log`, Theme Appearance selector, and Zero-Permission Offline Guarantee card.
- [ ] **3.5 App Wiring (`MainActivity.kt`, `Navigation.kt`, `res/values/strings.xml`):**
  - Connect `LitePixViewModel` theme preference into `LitePixTheme(darkTheme = ...)`, wire Clean Share `Intent.ACTION_SEND` with `FLAG_GRANT_READ_URI_PERMISSION`, and clean up unused template stubs.

### Phase 4 — Verification & Google Play Release Prep
- [ ] **4.1 Automated Tests:**
  - [x] First Studio workflow verified with `testDebugUnitTest assembleDebug assembleDebugAndroidTest` and 2 instrumentation tests on Android 16 (API 36). The system picker-to-gallery flow was also exercised on the emulator.
  - [x] Batch Studio verified with 3 instrumentation tests on Android 16 (API 36), including partial export failure and retry. Two photos were selected in the system picker, previewed in Studio, and saved in a single batch.
  - Unit tests for `ImageModels` math (`inSampleSize`, target dimensions, size estimation), `RecordsStore` serialization/totals, and `LitePixViewModel` state transitions.
  - Run `.\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug` cleanly with 0 failures.
- [ ] **4.2 Release Hardening:**
  - [x] Configure local Release signing with a PKCS12 keystore and separate password properties in the Git-ignored project `signing/` directory.
  - Enable `isMinifyEnabled = true` and `isShrinkResources = true` for `release` build in `app/build.gradle.kts`, verify `.\gradlew.bat bundleRelease` builds `.aab` cleanly.
  - Confirm merged `AndroidManifest.xml` has zero unintended permissions.
  - Review the current Compose dependency's `libandroidx.graphics.path.so` and AndroidX Core's app-scoped dynamic receiver permission against the release constraints.
  - Prepare store listing assets (512×512 icon, 1024×500 feature graphic, dark/light screenshots) and static Privacy Policy HTML.
  - [x] Add Lab settings with theme selection, version, offline Privacy Policy, and the LitePix MIT license.
  - [x] Refine the Lab settings and recipe actions, and bundle Instrument Sans as the interface font.
  - [x] Keep Settings in the Lab header and place Clear Log next to Recent Exports.
  - [x] Use outline-only secondary controls and choices in Studio and Privacy Vault, with amber reserved for primary actions and active choices.
  - Publish the policy at a public URL with a privacy contact and complete the Play Console Data safety form. Resolve Android Auto Backup handling of export history before finalizing those disclosures.
