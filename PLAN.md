# LitePix Development Plan

**Repository:** `https://github.com/Pixmori/LitePix`  
**Package:** `com.example.litepix`  
**Target Platform:** Android (`minSdk = 29`, `compileSdk = 36`, `targetSdk = 36`)  
**Visual System:** Obsidian Darkroom × Swiss Minimalism (`design-system/litepix/MASTER.md` & `design-system/litepix/prototype.html`)

---

## 1. Core Product Constraints (Non-Negotiable)

- **100% Offline & Zero Permissions:** `AndroidManifest.xml` must declare **zero** `<uses-permission>` entries (no `INTERNET`, no `READ_MEDIA_IMAGES`, no `MANAGE_EXTERNAL_STORAGE`).
- **System-Native Media Access:** Read images via Jetpack Photo Picker (`PickVisualMedia` / `PickMultipleVisualMedia`); export to gallery via `MediaStore.Images.Media` (`Pictures/LitePix`); share without gallery clutter via `FileProvider` (`cacheDir/shared/`).
- **Zero Native `.so` Dependencies:** Use Android built-in `BitmapFactory`, `Bitmap.compress`, `Matrix`, and `androidx.exifinterface:exifinterface` to avoid 16 KB page-size issues and keep binary size small.

---

## 2. Current Progress (Verified Baseline)

Overall completion: **~20–25%** (Foundation, compliance setup, design system, prototype, and open-source repo ready; core Kotlin business logic and UI screens not yet implemented).

### Completed
- [x] **Project & SDK Configuration:** `app/build.gradle.kts` & `gradle/libs.versions.toml` configured with Kotlin `2.3.20`, Compose BOM `2026.03.01`, Material 3, Navigation 3, `androidx.exifinterface:1.4.0`, `material-icons-extended`, and `kotlinx-serialization-json:1.8.0`.
- [x] **Zero-Permission Manifest & FileProvider:** `app/src/main/AndroidManifest.xml` (no permissions) + `app/src/main/res/xml/file_paths.xml`.
- [x] **Design System & Interactive Prototype:** `design-system/litepix/MASTER.md` and `design-system/litepix/prototype.html` covering 3 screens (`Darkroom Studio`, `Privacy Vault`, `Darkroom Lab`) in both Obsidian Dark and Gallery Light modes.
- [x] **Compose Theme Tokens:** `ui/theme/Color.kt`, `ui/theme/Type.kt`, `ui/theme/Theme.kt` (including `LocalDarkroomColors` for `amber`, `emerald`, `alert`, `hairline`, `topSheen`).
- [x] **Open-Source Setup & Build Verification:** `README.md`, `LICENSE` (MIT), 6 atomic commits pushed to `Pixmori/LitePix` (`main`), `.\gradlew.bat testDebugUnitTest assembleDebug` passes.

### Still Template / Stubs (Not Yet Implemented)
- [ ] `app/src/main/kotlin/com/example/litepix/ui/main/MainScreen.kt` (currently template `"Hello Android !"` placeholder)
- [ ] `app/src/main/kotlin/com/example/litepix/ui/main/MainScreenViewModel.kt` (currently emits static `["Android"]`)
- [ ] `app/src/main/kotlin/com/example/litepix/data/DataRepository.kt` (currently stub flow)
- [ ] `app/src/main/kotlin/com/example/litepix/Navigation.kt` & `NavigationKeys.kt` (single `Main` route only)

---

## 3. Next-Phase Tasks

### Phase 1 — Core Offline Image & EXIF Engine (`data/`)
- [ ] **1.1 Image Models & Estimation Math (`data/ImageModels.kt`):**
  - Define `OutputFormat` (`WEBP`, `JPEG`, `PNG`), `ResolutionOption` (`ORIGINAL`, `MAX_1920`, `MAX_1080`, `MAX_1440`), `TargetPreset` (`UNDER_200KB`, `UNDER_500KB`, `BALANCED`, `ARCHIVE`), `QueuedPhoto`, `ExifMetadataReport`, `ScrubSelection`, `ExportRecord`, `DarkroomRecipe`, and `ThemePreference`.
  - Implement pure-Kotlin helper functions for `inSampleSize` calculation, scaled target dimensions, and estimated output byte calculation (fully unit-testable without Android Context).
- [ ] **1.2 Image & EXIF Processor (`data/ImageProcessor.kt`):**
  - `inspectImage(context, uri)`: read file name/size via `ContentResolver`, bounds via `BitmapFactory.Options(inJustDecodeBounds = true)`, and EXIF fields (`GPS` lat/lng/altitude, camera make/model, lens/exposure, timestamp, `TAG_ORIENTATION`, total populated tag count).
  - `loadOrientedPreview(context, uri, maxEdge = 1080)`: decode downsampled `Bitmap` and normalize rotation using EXIF `Orientation` + `Matrix` so portrait photos never display or export rotated.
  - `compressAndExport(...)`: decode with `inSampleSize`, apply orientation `Matrix`, scale to max edge, compress (`WEBP_LOSSY` on API 30+, `WEBP` on API 29, `JPEG`, `PNG`) while stripping metadata cleanly, and write either to `MediaStore` (`Pictures/LitePix`) or `cacheDir/shared/` (`FileProvider` URI for Clean Share).
  - `scrubExifAndExport(...)`: granular metadata removal (`GPS & Altitude`, `Device & Lens`, `Timestamp`, optional `ICC/Full re-encode`) with verified clean copy output.
- [ ] **1.3 Local Ledger & Preferences Store (`data/RecordsStore.kt`):**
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
  - Corner-reticle viewfinder frame, Vernier tick-scale quality slider, segmented pill groups, `tabular-nums` metric readouts, and bottom precision navigation dock (`>= 48dp` touch targets, edge-to-edge safe-area padding, zero Emoji icons).
- [ ] **3.2 `StudioScreen.kt` (Tab 01):**
  - System `PickMultipleVisualMedia` launcher, interactive Before/After split-drag viewfinder with `1:1 Loupe` toggle, horizontal batch filmstrip, estimated size & savings progress bar, target presets, Vernier quality slider, resolution/format selectors, `Export Batch` + `Share` CTAs.
- [ ] **3.3 `PrivacyVaultScreen.kt` (Tab 02):**
  - Single-photo `PickVisualMedia` launcher, GPS exposure radar card (`EXPOSED` vs `REDACTED · NO GPS`), granular metadata toggle rows (`Scrub` / `Keep`), `Scrub Selected & Save` + `Clean Share` CTAs.
- [ ] **3.4 `LabScreen.kt` (Tab 03):**
  - Storage Reclaimed summary with 3-segment breakdown bar (`WebP` / `JPEG` / `EXIF`), Saved Darkroom Recipes (tap to apply), Recent Exports list with `Clear Log`, Theme Appearance selector, and Zero-Permission Offline Guarantee card.
- [ ] **3.5 App Wiring (`MainActivity.kt`, `Navigation.kt`, `res/values/strings.xml`):**
  - Connect `LitePixViewModel` theme preference into `LitePixTheme(darkTheme = ...)`, wire Clean Share `Intent.ACTION_SEND` with `FLAG_GRANT_READ_URI_PERMISSION`, and clean up unused template stubs.

### Phase 4 — Verification & Google Play Release Prep
- [ ] **4.1 Automated Tests:**
  - Unit tests for `ImageModels` math (`inSampleSize`, target dimensions, size estimation), `RecordsStore` serialization/totals, and `LitePixViewModel` state transitions.
  - Run `.\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug` cleanly with 0 failures.
- [ ] **4.2 Release Hardening:**
  - Enable `isMinifyEnabled = true` and `isShrinkResources = true` for `release` build in `app/build.gradle.kts`, verify `.\gradlew.bat bundleRelease` builds `.aab` cleanly.
  - Confirm merged `AndroidManifest.xml` has zero unintended permissions.
  - Prepare store listing assets (512×512 icon, 1024×500 feature graphic, dark/light screenshots) and static Privacy Policy HTML.
