# LitePix

Offline-first Android image compression and EXIF privacy scrubber built with Kotlin and Jetpack Compose, designed around an **Obsidian Darkroom × Swiss Minimalism** visual system.

## Planned Architecture & Privacy Posture

- **Offline Media Access**: Uses Android Photo Picker and `MediaStore` / `FileProvider`. Android 9 requests storage permission when saving to the gallery. Android 10 and later use scoped storage.
- **On-Device Image Studio**: Batch compression, format conversion (`WebP` / `JPEG` / `PNG`), target-size presets, and 1:1 preview loupe.
- **Granular EXIF Privacy Vault**: Inspect and strip GPS coordinates, altitude, camera/lens identifiers, and capture timestamps while preserving ICC color profiles.
- **Design System & Prototype**: Calibrated visual tokens in `design-system/litepix/MASTER.md` and an interactive browser prototype at `design-system/litepix/prototype.html`.

## Tech Stack

- **Language**: Kotlin 2.3.20
- **UI**: Jetpack Compose (Material 3, Navigation 3)
- **Android SDK**: `minSdk 28` · `compileSdk 36` · `targetSdk 36`
- **Build**: Gradle 9.1.0 / AGP 9.0.1

## Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```

## License

[MIT](LICENSE)
