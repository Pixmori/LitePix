# LitePix

![LitePix Feature Graphic](store-listing/google-play/en-US/feature-graphic-1024x500.png)

Offline-first Android image compression and EXIF privacy scrubber built with Kotlin and Jetpack Compose, designed around an **Obsidian Darkroom × Swiss Minimalism** visual system.

[![Download on APKPure](https://img.shields.io/badge/Android-Download%20on%20APKPure-3DDC84?logo=android&logoColor=white)](https://apkpure.com/p/com.pixmori.litepix.app)

## Screenshots

| Studio Comparison | Compression Controls | Privacy Vault | Darkroom Lab |
| :---: | :---: | :---: | :---: |
| <img src="store-listing/google-play/en-US/screenshots/01-Studio-Comparison.png" alt="Studio before-and-after comparison" width="220" /> | <img src="store-listing/google-play/en-US/screenshots/02-Compression-Controls.png" alt="Studio compression controls" width="220" /> | <img src="store-listing/google-play/en-US/screenshots/03-Privacy-Vault.png" alt="Privacy Vault metadata and redaction" width="220" /> | <img src="store-listing/google-play/en-US/screenshots/04-Darkroom-Lab.png" alt="Darkroom Lab export history and recipes" width="220" /> |

## Features

- **Darkroom Studio**: Batch select up to 20 photos via Android Photo Picker, inspect a draggable **Before / After** split preview with a `1:1 Loupe`, and export to `WebP`, `JPEG`, or `PNG` with quality, resolution, and per-photo file-size targets (`200 KB`, `500 KB`, or custom limits).
- **Privacy Vault**: Inspect embedded EXIF metadata (GPS coordinates, altitude, camera/lens info, capture timestamps), selectively scrub fields or re-encode cleanly, and obscure sensitive regions with on-device **Optical Redaction** (`Mosaic`, `Dark Bar`, `Amber Bar`).
- **Darkroom Lab**: Track cumulative space reclaimed and format breakdown from local exports, apply one-tap compression recipes, and switch between `System`, `Obsidian Dark`, and `Gallery Light` themes.
- **Offline & Privacy-First**: 100% on-device processing using Android platform APIs (`BitmapFactory`, `Bitmap`, `Matrix`, `ExifInterface`) with zero native `.so` libraries, zero ads/analytics, and no network permissions. Uses `MediaStore` (`Pictures/LitePix`) for gallery exports (with `WRITE_EXTERNAL_STORAGE` scoped to `maxSdkVersion=28` on Android 9) and `FileProvider` for temporary sharing.

## Design System & Prototype

- Visual tokens and typography specs: [`design-system/litepix/MASTER.md`](design-system/litepix/MASTER.md)
- Interactive browser prototype: [`design-system/litepix/prototype.html`](design-system/litepix/prototype.html)

## Tech Stack

- **Language**: Kotlin 2.3.20
- **UI**: Jetpack Compose (Material 3, Navigation 3)
- **Media & Serialization**: `androidx.exifinterface`, `kotlinx-serialization-json`
- **Android SDK**: `minSdk 28` · `compileSdk 36` · `targetSdk 36`
- **Build**: Gradle 9.1.0 / AGP 9.0.1

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```

## License

[MIT](LICENSE)
