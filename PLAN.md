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
- [x] **Studio comparison:** Align the Before/After divider with the slider thumb for the full drag range.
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

### Post-launch maintenance (2026-12-30)

- [x] Initial distribution on APKPure and Uptodown (confirmed by the maintainer). Google Play remains a separate future distribution channel and is not a prerequisite for maintaining the published Android app.
- [ ] Verify that both store listings show the current signed APK, matching package ID `com.pixmori.litepix.app`, version, screenshots and privacy-policy link. Add the verified Uptodown URL to the README alongside APKPure.
- [ ] Prioritize regression testing on Android 9 and current Android versions: large-image and 20-photo batches, orientation, transparency, failed-export retry, EXIF/GPS removal, redaction and temporary-file cleanup.
- [ ] Compare store-provided feedback and download statistics; triage reproducible reports before adding new features. Preserve the offline, no-network-permission and no-analytics product constraints.
- [ ] For the next maintenance release, record the exact version and changelog, verify the signed APK, merged manifest and absence of native libraries, and update both distribution listings only after validation.


## 3. Next-Phase Tasks

### Phase 1 — Core Offline Image & EXIF Engine (`data/`)
- [x] **1.1 Image Models & Estimation Math (`data/ImageModels.kt`):**
  - Define `OutputFormat` (`WEBP`, `JPEG`, `PNG`), `ResolutionOption` (`ORIGINAL`, `MAX_1920`, `MAX_1080`, `MAX_1440`), `TargetPreset` (`UNDER_200KB`, `UNDER_500KB`, `BALANCED`, `ARCHIVE`), `QueuedPhoto`, `ExifMetadataReport`, `ScrubSelection`, `ExportRecord`, `DarkroomRecipe`, and `ThemePreference`.
  - Implement pure-Kotlin helper functions for `inSampleSize` calculation, scaled target dimensions, and estimated output byte calculation (fully unit-testable without Android Context).
- [x] **1.2 Image & EXIF Processor (`data/ImageProcessor.kt`):**
  - `inspectImage(context, uri)`: read file name/size via `ContentResolver`, bounds via `BitmapFactory.Options(inJustDecodeBounds = true)`, and EXIF fields (`GPS` lat/lng/altitude, camera make/model, lens/exposure, timestamp, `TAG_ORIENTATION`, total populated tag count).
  - `loadOrientedPreview(context, uri, maxEdge = 1080)`: decode downsampled `Bitmap` and normalize rotation using EXIF `Orientation` + `Matrix` so portrait photos never display or export rotated.
  - `compressAndExport(...)`: decode with `inSampleSize`, apply orientation `Matrix`, scale to max edge, compress (`WEBP_LOSSY` on API 30+, `WEBP` on API 29, `JPEG`, `PNG`) while stripping metadata cleanly, and write either to `MediaStore` (`Pictures/LitePix`) or `cacheDir/shared/` (`FileProvider` URI for Clean Share).
  - `scrubExifAndExport(...)`: granular metadata removal (`GPS & Altitude`, `Device & Lens`, `Timestamp`, optional `ICC/Full re-encode`) with verified clean copy output.
- [x] **1.3 Local Ledger & Preferences (`Darkroom.kt` SharedPreferences):**
  - [x] Persist gallery export history and appearance with SharedPreferences. Lab derives storage savings and format breakdown from actual exports.
  - [x] Persist `ExportRecord` list, total bytes reclaimed, format breakdown (WebP / JPEG / EXIF-only), custom/default `DarkroomRecipe` presets, and `ThemePreference` via `SharedPreferences` + `kotlinx.serialization.json`.

### Phase 2 — State & ViewModel Architecture (`ui/`)
- [x] **2.1 State & Actions (`MainScreenViewModel.kt`, `Darkroom.kt`, `PrivacyVault.kt`):**
  - [x] Manage bottom-dock tab navigation (`Studio`, `Privacy`, `Lab`) and single-photo handoff.
  - [x] Manage Studio batch queue, active preview index, `Before/After` split ratio, `1:1 Loupe` zoom toggle, preset selection, quality slider (`15..100`), resolution, format, and metadata controls.
  - [x] Manage Privacy Vault selected photo, parsed `ExifMetadataReport`, granular `Scrub` / `Keep` toggles, and clean confirmation state.
  - [x] Manage Lab ledger summary, recipe application (one-tap apply to Studio), history clearing, and live app theme switching (`System` / `Obsidian Dark` / `Gallery Light`).
  - [x] Expose UI events for `Clean Share` intent launching and snackbar feedback.

### Phase 3 — Optical Darkroom Compose UI (`ui/main/`)
- [x] **3.1 Shared Darkroom Components (`OpticalComponents.kt`, `StudioControls.kt`):**
  - [x] Compose viewfinder reticle, vernier tick marks, monospace readouts, and bottom navigation.
  - [x] Custom Compose controls across Studio, Privacy Vault, and Lab with chamfered actions, calibrated sliders, an instrument-grid empty state, and a custom dock.
- [x] **3.2 `MainScreen.kt` (Studio Tab):**
  - [x] System `PickMultipleVisualMedia` launcher (up to 20 photos), thumbnail filmstrip, oriented preview, and source dimensions and size.
  - [x] Keep provider-supplied filenames and replace synthetic Photo Picker IDs with readable names for display and export. Verified picker-to-gallery and original-name sharing on Motorola (Android 13).
  - [x] Sequential Balanced WebP export of the selected photo or batch to `Pictures/LitePix`, with progress and retry for unsaved photos.
  - [x] Encoded Before/After preview with drag divider, pixel-scale preview loupe, estimated size and savings, target presets, quality slider, and resolution/format selectors.
  - [x] Per-photo byte limit with 200 KB and 500 KB presets and custom input. Review measured outputs before saving or sharing. JPEG and WebP can lower quality and resize; PNG resizes while retaining its format.
  - [x] Share the prepared batch from temporary FileProvider copies. The review identifies failures and excludes them from the shared output.
- [x] **3.3 `PrivacyVault.kt` (Privacy Tab):**
  - [x] Single-photo picker, GPS radar, JPEG field controls, full re-encode when granular cleanup is unavailable, gallery save, and system share.
- [x] **3.4 `Darkroom.kt` (Lab Tab):**
  - [x] Storage reclaimed, format breakdown, built-in & custom recipes, recent exports, clear history, and persistent theme selection.
- [x] **3.5 App Wiring (`MainActivity.kt`, `Navigation.kt`, `Darkroom.kt`):**
  - [x] Connect theme preference into `LitePixTheme(darkTheme = ...)`, wire Clean Share `Intent.ACTION_SEND` / `ACTION_SEND_MULTIPLE` with `FLAG_GRANT_READ_URI_PERMISSION`, and clean up unused template stubs.

### Phase 4 — Verification & Google Play Release Prep
- [x] **4.1 Automated Tests:**
  - [x] First Studio workflow verified with `testDebugUnitTest assembleDebug assembleDebugAndroidTest` and 2 instrumentation tests on Android 16 (API 36). The system picker-to-gallery flow was also exercised on the emulator.
  - [x] Batch Studio verified with 3 instrumentation tests on Android 16 (API 36), including partial export failure and retry. Two photos were selected in the system picker, previewed in Studio, and saved in a single batch.
  - [x] Audit fixes verified with host unit tests (`ImageModelsTest`, `DarkroomRecordsTest`) and instrumentation tests (`ImageProcessorTest`, `MainScreenTest`, `StudioBatchTest`), including redaction state restoration, translucent mosaics, cache cleanup, transforms, and filename stability.
  - [x] Verify edge-touching free crop resizing, clockwise rotation after a flip, partial Privacy Vault imports, and EXIF camera owner and body serial display on Android 9 (API 28).
  - [x] Keep Studio save feedback beside the action, explain duplicate picks, and show why Privacy Vault actions are disabled when every field is kept.
  - [x] Run `.\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug` cleanly with 0 failures.
- [ ] **4.2 Release Hardening:**
  - [x] Configure local Release signing with a PKCS12 keystore and separate password properties in the Git-ignored project `signing/` directory.
  - [x] Enable `isMinifyEnabled = true` and `isShrinkResources = true` for `release` build in `app/build.gradle.kts`, verify `.\gradlew.bat bundleRelease` builds `.aab` cleanly.
  - [x] Confirm merged `AndroidManifest.xml` has zero unintended permissions.
  - [x] Confirm the Release APK and AAB contain no native libraries. R8 must discard the unused Graphics Path code before its JNI library is omitted.
  - Review AndroidX Core's app-scoped dynamic receiver permission against the release constraints.
  - [x] Prepare the English store description, 512×512 icon, 1024×500 feature graphic, and four 1080×1920 phone screenshots.
  - [x] Prepare Google Play listing text for English, Simplified Chinese, Latin American Spanish, and Indonesian.
  - [x] Add Lab settings with theme selection, version, offline Privacy Policy, and the LitePix MIT license.
  - [x] Refine the Lab settings and recipe actions, and bundle Instrument Sans as the interface font.
  - [x] Keep Settings in the Lab header and place Clear Log next to Recent Exports.
  - [x] Use outline-only secondary controls and choices in Studio and Privacy Vault, with amber reserved for primary actions and active choices.
  - [x] Resolve Android Auto Backup handling of export history: isolate export history into `darkroom_history` SharedPreferences excluded in `backup_rules.xml` & `data_extraction_rules.xml`, and align `privacy-policy.txt` / `docs/privacy/index.html`.
  - [x] Automatically clean up expired temporary files under `cacheDir/shared/litepix-*` on startup.
  - Publish the policy at a public URL with a privacy contact and complete the Play Console Data safety form.

---

## 4. Extended Feature Roadmap (Offline Native Capabilities)

### Milestone A — Quick Entry & Workflow Foundations
- [x] **A.1 Share-to-LitePix (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`):** Receive `image/*` shares from external apps in `MainActivity`, pass them into `Darkroom` / `Studio`, and support single-photo handoff to Privacy Vault.
- [x] **A.2 Custom Darkroom Recipes (`DarkroomRecipe`):** Save current Studio compression, crop aspect, and matting settings as named custom recipes, persist via `SharedPreferences` + `kotlinx.serialization`, localize recipe summaries, and apply or delete them from Lab.
- [x] **A.3 Alpha Flattening & Batch Naming:** Flatten transparent images onto a selectable background (`None`, `Black`, `White`, `Darkroom`) when encoding JPEG/WebP, and support batch output naming patterns (`{name}_lite`, `LitePix_{date}_{index}`, `{name}_compressed`).
- [x] Keep external shares pending while Studio or Privacy Vault is processing. Assign stable batch ordinals when photos enter the queue so adding photos after removal keeps prepared filenames distinct.
- [x] Cap Lab export history (`MAX_RECORDS = 200`), persist off the main thread, and support quick re-sharing of saved gallery exports directly from Lab.

### Milestone B — Privacy Vault Visual Redaction & Batch Scrub
- [x] **B.1 Optical Redaction:** Interactive touch/drag redaction regions in Privacy Vault supporting pixelation mosaic and solid darkroom/amber bars, applied during the single clean export pass.
- [x] Restore redaction regions with the selected photo after tab changes and activity recreation. Use the same image-relative mosaic grid in preview and export, and replace translucent pixels inside each mosaic region.
- [x] **B.2 Batch EXIF Scrub, Full Metadata Inspector & Precision Redaction:** Support multi-photo sequential EXIF scrubbing & sharing in Privacy Vault, expandable full detected EXIF tag inspector, explicit XMP notice, 2× zoom/pan redaction viewport, per-mark removal chips, and PNG preservation on re-encode.
- [x] Keep unreadable selections in the batch total, identify their selection positions, report partial outputs, and show the EXIF fields covered by granular scrubbing.
- [x] Preview the selected photo in a batch. When only one photo can be opened, keep its redaction editor available and include the original selection count in export feedback.

### Milestone C — Studio Transform, Crop & EXIF Matting Frame
- [x] **C.1 Aspect Ratio Crop & Transform:** Free (corner-resizable & movable), `1:1`, `4:5`, `16:9`, and `9:16` normalized crop rects plus manual 90° clockwise rotation and horizontal flip applied before resizing/encoding, reflected in size estimates.
- [x] Use a shared minimum size when drawing and resizing free crops. Apply rotation clockwise to the current preview, including after a horizontal flip.
- [x] **C.2 Darkroom Matting Frame:** Optional minimalist white/obsidian border displaying camera make/model and exposure telemetry (with optional date/location hiding) before stripping file EXIF.
- [x] Recalculate fixed-ratio crop sizes for each photo while retaining the adjusted center. Measure and ellipsize frame captions and telemetry within their available widths.

### Milestone D — Optical Telemetry & Loupe
- [x] **D.1 Luminance Histogram & 1:1 Loupe Pan:** Collapsible Studio preview histogram comparing original vs. compressed tonal distribution, and drag-to-pan inspection in 1:1 Loupe mode.
