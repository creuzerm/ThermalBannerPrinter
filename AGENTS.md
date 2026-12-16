# Thermal Banner Printer — Project Invariants & Runbook
[Scope: com.creuzerm.thermalbanner | Budget: <100 lines | Release: Obtainium APK + .sha256]

## Positioning & Brand-Free Defaults
- Generic multi-printer thermal print driver (`PrintService` + utility app, `com.creuzerm.thermalbanner`).
- Keep vendor/brand trademarks out of shipped Quick-Add templates (`DriverRegistry`), `ProtocolFamily` display labels, UI badges, and default printer lists; restrict compatibility notes to `README.md`, `docs/` driver specs, and internal Bluetooth/USB detection tables (enforced by `TransportAndProfileTddTest`).
- Ship zero pre-populated personal printers in default app state.

## System `PrintService` Handoff & Main-Thread Rule
- `ThermalPrintService.onPrintJobQueued` must extract `printJob.document.data` (`ParcelFileDescriptor`) and `printJob.info` on `Dispatchers.Main.immediate`; calling them on `Dispatchers.IO` throws `IllegalStateException: must be called from the main thread`.
- Buffer the PDF to app cache on `Dispatchers.IO`, stage via `ThermalPrintJobBridge` (`StateFlow`), call `printJob.block(...)`, and pair `singleTop` `MainActivity` launch (`onCreate` + `onNewIntent`) with a `NotificationManager.IMPORTANCE_HIGH` tap-to-open fallback for Android BAL resilience.

## Preventing Google Photos Strip-Slicing
- Google Photos prints via Android `PrintHelper` (`SCALE_MODE_FILL`), pre-cropping images to the printer's **default** `MediaSize` aspect ratio before calling `onPrintJobQueued`.
- Keep standard-aspect `STD_LETTER` (`8.5×11`) as `isDefault = true` alongside `STD_PHOTO_4X6` (`2:3`) and `STD_SQUARE` (`1:1`) in `PrinterCapabilitiesInfo.Builder`; keep `BANNER_*`, `ROLL_*`, `PROFILE_*`, and `CUSTOM_*` sizes selectable (`false`).
- Preserve `ACTION_SEND` (`image/*`, `application/pdf`) Share handling on `MainActivity` for 100% uncropped panoramas.

## Safe `content://` Image Decoding & Sizing Math
- Route all URI image decoding through `ImageUriDecoder`: `BitmapFactory.decodeStream(stream, null, bounds)` **always returns `null`** when `inJustDecodeBounds = true`, so verify stream opening + `bounds.outWidth > 0 && bounds.outHeight > 0` instead of checking the decode return value.
- Chain fallbacks: `openInputStream` + `BitmapFactory` → `openFileDescriptor("r")` + `BitmapFactory.decodeFileDescriptor` → API 28+ `ImageDecoder.decodeBitmap` (`decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE`). Use framework `android.media.ExifInterface` (`minSdk >= 24`).
- Keep pure-Kotlin crop, scale (`25%–150%`), banner length (`0.25–32 ft`), and `1×–4×` poster-tiling math in `MediaSizingHelper`, covered by `MediaSizingAndBridgeTddTest`.

## Verification & Obtainium Release Pipeline
- Verify changes with `.\gradlew.bat clean testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` (0 failures, 0 skipped).
- **When to Cut a Release (`v*` Tag):** Any commit since the latest `v*` tag that modifies shipped APK behavior (`app/src/main/`, `AndroidManifest.xml`, `build.gradle.kts`, or signing config) warrants a new annotated `v*` SemVer tag (`vX.Y.Z+1` patch for fixes/refactors, `vX.Y+1.0` minor for features) so Obtainium delivers the update. Docs, PRD, tests, and CI-only commits (`docs/`, `PRD.md`, `README.md`, `AGENTS.md`, `app/src/test/`, `.github/workflows/`) do not require a release on their own.
- Annotated `v*` tags trigger `.github/workflows/release.yml`, signing the release APK with repository `ANDROID_KEYSTORE_*` secrets backed by a persistent PKCS12 keystore stored **outside** the repository (never commit keystores or credential files).
- Confirm `"Configured release signing keystore from GitHub Actions secrets."` in workflow logs (`gh run view <id> --log`) so Obtainium updates apply in place.
