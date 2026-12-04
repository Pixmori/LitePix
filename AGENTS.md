# AGENTS.md — LitePix Engineering & Verification Protocol

This repository houses **LitePix**, an offline-first Android image compression and EXIF privacy tool (`com.pixmori.litepix.app`). Any coding agent or contributor working in this codebase MUST follow the rules below.

---

## 1. Mandatory Pre-Task Verification Gate (READ BEFORE CODING)

**Before starting ANY task (feature, bugfix, refactor, or UI update), you MUST complete this check first:**

1. **Read Project State & Plan:**
   - Read `PLAN.md` and `design-system/litepix/MASTER.md` in full to understand current milestones, architecture decisions, and visual tokens.
2. **Audit Actual Codebase & Feature Completion Status (Never Trust Memory or Plans Alone):**
   - Inspect `git status` and `git log -10 --oneline` to verify recent changes and uncommitted work.
   - Directly inspect the actual Kotlin files under `app/src/main/kotlin/com/pixmori/litepix/app/`, `app/src/main/AndroidManifest.xml`, and `app/build.gradle.kts`.
   - Explicitly distinguish between **implemented production code**, **template/stub files**, and **design prototypes** (`design-system/litepix/prototype.html` is a browser mockup, not Android code).
   - If `PLAN.md` checkboxes are out of sync with the real files on disk, reconcile `PLAN.md` first before starting new implementation work.
3. **Verify Baseline Build Health:**
   - Before making edits on a new task, confirm the current project compiles and tests pass (`.\gradlew.bat --no-daemon --console=plain testDebugUnitTest`). If the baseline is already broken, diagnose and note it before layering new changes on top.
4. **Update `PLAN.md` Upon Completion:**
   - Every completed task must update the corresponding checklist items in `PLAN.md` to reflect actual implemented and verified status.

---

## 2. Hard Product & Google Play Compliance Constraints

- **Offline Permissions Policy:** The main manifest may declare `WRITE_EXTERNAL_STORAGE` with `maxSdkVersion=28` for Android 9 gallery export. Do not add network, read-storage, or broad media permissions.
  - Image picking must use Jetpack Photo Picker (`PickVisualMedia` / `PickMultipleVisualMedia`).
  - Gallery writes must use `MediaStore.Images.Media`, with scoped storage on API 29+ and a legacy Pictures path on API 28.
  - Temporary sharing must use `FileProvider` backed by `cacheDir/shared/` (`res/xml/file_paths.xml`).
- **No Network / Tracking SDKs:** Do not add analytics, crash-reporting, ad SDKs, or any library that pulls in `INTERNET` permission via manifest merger.
- **No Native `.so` Libraries:** Keep image processing on Android platform APIs (`BitmapFactory`, `Bitmap`, `Matrix`, `androidx.exifinterface`) so 16 KB memory page-size compatibility is guaranteed and APK/AAB size remains minimal.

---

## 3. Technical & UI Craft Standards

- **Image Processing Safety:**
  - Always inspect bounds with `inJustDecodeBounds = true` and compute `inSampleSize` before decoding `Bitmap`s to prevent OOM on high-resolution camera photos.
  - Always read EXIF `TAG_ORIENTATION` via `ExifInterface` and apply a rotation/flip `Matrix` **before** `Bitmap.compress()` so portrait photos are not saved sideways after EXIF removal.
  - Run batch operations sequentially on `Dispatchers.IO` and `recycle()` intermediate bitmaps promptly.
- **UI & Design System Fidelity (`design-system/litepix/MASTER.md`):**
  - Use `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes`, and `LocalDarkroomColors.current` from `ui/theme/`. Avoid ad-hoc hardcoded hex values inside screens.
  - Support both **Obsidian Dark** (`#000000` / `#0B0B0D` / `#E5A93C` amber / `#10B981` emerald) and **Gallery Light** (`#F6F6F8` / `#FFFFFF`) with >= 4.5:1 text contrast.
  - Use vector icons only (`material-icons-extended` or custom Compose `ImageVector`/`Canvas`); **never** use Emoji characters as UI icons.
  - Enforce `>= 48dp` touch targets, edge-to-edge safe-area insets (`Scaffold` / `WindowInsets`), and `FontFamily.Monospace` (`tabular-nums`) for file sizes, dimensions, and EXIF telemetry.

---

## 4. Verification Before Claiming Done

- After code changes, run:
  ```powershell
  .\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug
  ```
- Confirm all unit tests pass and APK compilation succeeds with zero errors before reporting task completion or committing changes.
