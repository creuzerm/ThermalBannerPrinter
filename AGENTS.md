# Thermal Banner Printer — Project Invariants & Runbook
[Scope: com.creuzerm.thermalbanner | Budget: <100 lines | Release: Obtainium APK + .sha256]

## Working Together (Claude + Antigravity)
- This file is the single source of agent rules. Antigravity reads it directly; Claude Code gets it through `CLAUDE.md` (`@AGENTS.md`). Never copy rules into `CLAUDE.md`, `GEMINI.md`, or `.agents/rules/`; tool-specific notes only.
- `PRD.md` says what the product should do and what is Shipped, Partial, or Planned. `TODO.md` is the only work list. Hand off through those files and commit messages, not chat history or private agent memory.
- **Start:** `git fetch`, read `TODO.md` and `git log origin/main`, then claim the item and push the claim. Do not work on an item another agent has claimed.
- **Work:** use one topic branch per item (`claude/...`, `antigravity/...`). Never force-push `main` or another agent's branch, or discard changes you did not make.
- **Finish:** merge the latest `main` into your branch, verify, and update `TODO.md` and PRD statuses in the same change. Say plainly what was not tested, especially on real printers.
- Never mark a requirement Shipped, or describe it as existing, unless the code does it. Treat PRD decisions marked Proposed as unconfirmed.
- Before tagging a release, fetch tags, confirm `main` is current and CI is green, and check that the version is unused.

## Positioning & Brand-Free Defaults
- Generic multi-printer thermal print driver (`PrintService` + utility app, `com.creuzerm.thermalbanner`).
- Keep vendor/brand trademarks out of shipped Quick-Add templates (`DriverRegistry`), `ProtocolFamily` display labels, UI badges, and default printer lists; restrict compatibility notes to `README.md`, `docs/` driver specs, and internal Bluetooth/USB detection tables (enforced by `TransportAndProfileTddTest`).
- Keep all feature/option help text in vendor-neutral `FeatureHelpCatalog` (`ui/FeatureHelpCatalog.kt`), verified for 100% topic coverage and brand-free copy by `FeatureHelpCatalogTddTest`.
- Easy Mode (the default) is for early teens: everyday words from `EasyLabels` and `PlainLanguageHelp`, no hex, protocol names, or byte counts. Every `HelpTopicId` needs a plain entry; proper terms go in `GlossaryTerm`. Advanced Mode must keep every technical control. Enforced by `EasyModeAndPlainHelpTddTest` and `EasyModeUiTest`.
- Screens and print jobs must pick paper sizes through `resolveSelected`, so the highlighted size is the one that prints.
- Ship zero pre-populated personal printers in default app state.

## System `PrintService` Handoff & Main-Thread Rule
- `ThermalPrintService.onPrintJobQueued` must extract `printJob.document.data` (`ParcelFileDescriptor`) and `printJob.info` on `Dispatchers.Main.immediate`; calling them on `Dispatchers.IO` throws `IllegalStateException: must be called from the main thread`.
- Buffer the PDF to app cache on `Dispatchers.IO`, stage via `ThermalPrintJobBridge` (`StateFlow`), call `printJob.block(...)`, and pair `singleTop` `MainActivity` launch (`onCreate` + `onNewIntent`) with a `NotificationManager.IMPORTANCE_HIGH` tap-to-open fallback for Android BAL resilience.
- Keep staged Android Print PDFs and transient `ACTION_SEND`/`ACTION_VIEW` shares in `PrintMediaCache` (`cacheDir/staged_media`, bounded by `pruneCache`) and never delete `staged.pdfFile` inside `ThermalPrintJobBridge` on completion or cancellation, so repeat prints, option tweaks, retries, and Print History reprints never hit `ENOENT`.

## Preventing Google Photos Strip-Slicing
- Google Photos prints via Android `PrintHelper` (`SCALE_MODE_FILL`), pre-cropping images to the printer's **default** `MediaSize` aspect ratio before calling `onPrintJobQueued`.
- Keep standard-aspect `STD_LETTER` (`8.5×11`) as `isDefault = true` alongside `STD_PHOTO_4X6` (`2:3`) and `STD_SQUARE` (`1:1`) in `PrinterCapabilitiesInfo.Builder`; keep `BANNER_*`, `ROLL_*`, `PROFILE_*`, and `CUSTOM_*` sizes selectable (`false`).
- Preserve `ACTION_SEND` (`image/*`, `application/pdf`) Share handling on `MainActivity` for 100% uncropped panoramas.

## Safe `content://` Image Decoding & Sizing Math
- Route all URI image decoding through `ImageUriDecoder`: `BitmapFactory.decodeStream(stream, null, bounds)` **always returns `null`** when `inJustDecodeBounds = true`, so verify stream opening + `bounds.outWidth > 0 && bounds.outHeight > 0` instead of checking the decode return value.
- Chain fallbacks: `openInputStream` + `BitmapFactory` → `openFileDescriptor("r")` + `BitmapFactory.decodeFileDescriptor` → API 28+ `ImageDecoder.decodeBitmap` (`decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE`). Use framework `android.media.ExifInterface` (`minSdk >= 24`).
- Keep pure-Kotlin crop, scale (`25%–150%`), banner length (`0.25–32 ft`), `1×–4×` poster-tiling, and multi-copy banner sequencing (`buildBannerPrintUnits`) math in `MediaSizingHelper`, covered by `MediaSizingAndBridgeTddTest`.
- Keep pure-Kotlin Note / Scroll wrapping and upright sizing in `TextNoteLayoutHelper` (`TextNoteModeTddTest`), and persist `DriverSettings.sharedTextDefaultMode` across Android `ACTION_SEND` text shares.
- Keep pure-Kotlin Auto Contrast and Remove Background white-clip math (`0%–50%` gray → pure white, clamped `whiteClip >= 128`) in `ImageToneAnalyzer` (`ImageToneAndContrastTddTest`), always extracting `ImageLumaStats` from raw unadjusted preview bitmaps before tone/1-bit rendering so Auto Contrast remains idempotent.

## Bluetooth Drain, Flow Control & Persistent Sessions
- Run every print through `PrintExecutionHost.launchPrint`, never `viewModelScope`: closing the screen clears the ViewModel and must not end a print (`PrintSurvivesClosingAppTest`).
- Model new transport/protocol capabilities generically on `ThermalProtocolDriver` + `SavedPrinterProfile` with safe silent-firmware fallbacks—never hardcode single-model workarounds.
- Emit end-of-job completion probes (`GS r 1`, `0xA3`, `1F 11 11`) strictly in `ThermalBluetoothTransport` after `produceStream` finishes—never inside `streamRasterJob` / `streamPagedJob` (preserves exact `estimateJobBytes` parity and USB OTG streams).
- When parsing incoming `51 78` RX frames (`0xAE`, `0xA3`), never require direction byte `0x00` (printers commonly send `0x01`), and always bound mid-stream flow-control pauses (`MAX_FLOW_PAUSE_MS`) to prevent BLE deadlocks.
- Keep pure-Kotlin length-scaled drain math (`0–180 s` floor, up to `600 s` auto-scaled) and `awaitSmartDrain` in `BluetoothDrainPolicy` (`BluetoothDrainAndFlowControlTddTest`). `PrintPaceMeter` may only lengthen the wait, never shorten it, and a completion reply must not end the wait before the estimated print time: some printers reply once they have read the data. Only retain `HeldSession` on clean completion when `keepConnected == true` (always evict/close on error or cancellation), and only auto-reconnect stale links on first-write `IOException` while `bytesSent == 0L`.
- When protocol/transport capabilities, bounds, or method names change, audit **all** doc layers together (`docs/devices/`, `docs/protocols/`, `docs/transports/`, `docs/README.md`, `PRD.md`, `README.md`, `CONTRIBUTING.md`) for stale limits or symbols before committing.

## Icon Plugin Contract & Hybrid Renderer
- Keep `com.creuzerm.thermalbanner` strictly zero-`INTERNET` (enforced by CI `aapt2` gate); discover plugins via `<queries>` (`ACTION_ICON_PACK`, `ACTION_PICK_ICON`, `obtainium://`) and run `SvgSanitizer` (JAXP allowlist + Game-icons black-bg strip) on all SVG inputs.
- Keep pure-Kotlin icon layout math, Obtainium deep-link encoding, and sanitization covered in `IconPluginAndLayoutTddTest`, and render bookends/badges/overlays inside the `256`-row band budget via bounded `IconSpriteCache`.
- Treat every URI another app hands over (Share, Open with, icon-plugin picker results) as untrusted: check it with `IncomingUriPolicy` before opening it (`content://` from other apps' providers only; no `file://`, no own providers). Covered by `IncomingUriPolicyTest` and `ShareIntoAppTest`.
- A mutable `PendingIntent` must wrap an explicit `Intent` (`setPackage(context.packageName)`), as the USB permission request does; Android 14 rejects implicit ones.
- Keep privacy-safe `EXTRA_CONTEXT_TEXT` context extraction (`IconPluginContract.extractBannerContextText`, `extractLabelContextText`, `extractMediaContextText`—never passing Wi-Fi passwords, personal street addresses, or generic camera filenames) covered in `IconContextSeedingTddTest`.

## Verification & Obtainium Release Pipeline
- For a bug, first write a test that fails because of it. For screen changes, also look at the pictures in `app/build/ui-screenshots/`.
- Verify changes with `clean testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` (0 failures, 0 skipped), using `.\gradlew.bat` on Windows or `./gradlew` on Linux/macOS. If the Android SDK is unavailable, say so and rely on CI rather than claiming a local pass.
- **Releases are grouped, and the owner starts them.** Merging to `main` does not call for a tag. Let changes collect, and tag only when the owner says so. Suggest a release right away only for a crash, printing that is broken, lost data, or a privacy or security problem.
- **Choosing the number:** one number per release, set by its biggest change since the last tag. When unsure, use the smaller step.
  - **Patch (`2.6.0` → `2.6.1`), the usual case:** fixes, wording, layout, speed, privacy, library updates, and small improvements to something that already exists.
  - **Minor (`2.6.1` → `2.7.0`):** people can do something they could not do before, such as a new kind of label, printer family, or connection.
  - **Major (`2.x` → `3.0.0`):** updating costs the user something: saved printers or settings lost, a reinstall, or dropped Android support.
  - Changes only to docs, tests, or CI are never released on their own.
- Never reuse or lower a version: Android refuses the update. Keep minor and patch at 99 or below, because `versionCode` is `major * 10000 + minor * 100 + patch`.
- Annotated `v*` tags trigger `.github/workflows/release.yml`, signing the release APK with repository `ANDROID_KEYSTORE_*` secrets backed by a persistent PKCS12 keystore stored **outside** the repository (never commit keystores or credential files).
- Workflows default to `permissions: contents: read`, grant write scopes per job, and check out with `persist-credentials: false`. Pass `${{ }}` values into `run:` scripts through `env:`, never inline, and give signing secrets only to the step that builds. `release.yml` must fail when signing secrets are missing.
- Confirm `"Configured release signing keystore from GitHub Actions secrets."` in workflow logs (`gh run view <id> --log`) so Obtainium updates apply in place.
