# Thermal Banner Printer

An open-source, vendor-neutral Android (Kotlin + Jetpack Compose) thermal print studio and Android system `PrintService` for **several thermal printers of different brands** over **Bluetooth (Classic SPP & BLE GATT)** and **USB-C OTG**.

[![Android CI](https://github.com/creuzerm/ThermalBannerPrinter/actions/workflows/ci.yml/badge.svg)](https://github.com/creuzerm/ThermalBannerPrinter/actions/workflows/ci.yml)
[![Release APK](https://github.com/creuzerm/ThermalBannerPrinter/actions/workflows/release.yml/badge.svg)](https://github.com/creuzerm/ThermalBannerPrinter/actions/workflows/release.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

---

## About This Project

This is an **AI-coded app**, built with Google Antigravity and now maintained with both Antigravity and Claude, created for personal use to improve the printing experience on portable and desktop thermal printers I happen to own—removing artificial paper-length caps, bridging incompatible mobile apps, adding Android system `PrintService` support, and making one clean tool that talks to multiple printer brands side by side.

I am **not affiliated with any printer manufacturer or vendor**, and I am publishing the source code and prebuilt APKs here simply in case they are useful to someone else.

---

## Download & Self-Updates (GitHub Releases + Obtainium)

### Option 1: Direct APK Download
Download the ready-to-install universal APK directly from the releases page:

- **[Download Latest APK (GitHub Releases)](https://github.com/creuzerm/ThermalBannerPrinter/releases/latest)**
- **[View All Releases & Checksums](https://github.com/creuzerm/ThermalBannerPrinter/releases)**

Each tagged release (`vX.Y.Z`) automatically builds and attaches:
- `ThermalBannerPrinter-vX.Y.Z.apk` (ready to install on Android 8.0+)
- `ThermalBannerPrinter-vX.Y.Z.apk.sha256` (SHA-256 verification checksum)

Releases made after December 23, 2026 also carry a GitHub build-provenance attestation, so you can confirm an APK was built by this repository's release workflow: `gh attestation verify ThermalBannerPrinter-vX.Y.Z.apk --repo creuzerm/ThermalBannerPrinter`.

### Option 2: Auto-Update with Obtainium
You can track and auto-update this app directly from GitHub Releases using **[Obtainium](https://github.com/ImranR98/Obtainium)**:

1. Install **Obtainium** on your Android device.
2. Tap **Add App** and paste the repository URL:
   ```text
   https://github.com/creuzerm/ThermalBannerPrinter
   ```
3. Keep the default **GitHub** source settings — every release ships a single universal `.apk` asset (`ThermalBannerPrinter-v<version>.apk`) alongside a `.sha256` checksum so Obtainium detects new versions automatically without custom APK regex filters.
4. Tap **Add**, then **Install**. Obtainium will notify you and handle in-place updates whenever a new version tag is published.

> **Maintainer Signing Note (For Seamless Obtainium Upgrades):**
> Android requires APK updates to share the same signing certificate. If `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` are configured in GitHub Repository Secrets, [release.yml](.github/workflows/release.yml) signs releases with your permanent release keystore. If any of them is missing, the release workflow **fails** rather than publishing a debug-signed APK, because an APK signed with another key cannot update an existing install.

> **Sideloading and Android developer verification:** Google has announced that certified Android devices will require sideloaded apps to come from verified developers, rolling out from 2026. This app is distributed outside Google Play, so check Google's current guidance on installing apps from unverified developers if a future Android update blocks installing or updating it.

---

## Supported Printers & Wire Protocols

Every saved printer stores its own protocol family, DPI, printhead width (dots), bitmap bit order, auto-cut mode, darkness, dithering, chunk pacing, dynamic/manual drain hold (`0–180 s` floor, auto-scaled up to `600 s` with flow-control & completion-probe early exit), and optional **Keep Bluetooth Connected** idle timeout (`1–15 min`).

| Protocol Family | Wire Protocol | Default Spec | Compatible Devices |
| :--- | :--- | :--- | :--- |
| **[Wide 300 DPI Raster (`1F 11 + GS v 0`)](docs/protocols/1f11-gsv0.md)** | `1F 11` media/density framing + `GS v 0` (`1D 76 30`) + `1A` telemetry / `1F 11 11` completion probe | `300 DPI` • `2352 px` (8.5") • `MSB First` • `8s` floor (`18 mm/s`) | [Phomemo M832, M832D, M08F, PR20, and compatible QuYin printers](docs/devices/phomemo-m832d.md) |
| **[ESC/POS Raster (`GS v 0`)](docs/protocols/escpos-gsv0.md)** | `ESC @` (`1B 40`) + `GS v 0` (`1D 76 30`) + `ESC d` + optional `GS V` auto-cut + `DLE EOT 4` / `GS r 1` probe | `203 DPI` • `384 px` / `576 px` • `MSB First` • `30s` floor (`15–50 mm/s`) | [Core Innovations CTP500 (Classic SPP/ESC-POS)](docs/devices/core-innovations-ctp500.md), [generic 58 mm / 80 mm receipt & label printers](docs/devices/generic-escpos.md) |
| **[Pocket BLE Framed (`51 78`)](docs/protocols/ble-5178.md)** | `51 78` binary frames with CRC-8 (`0x07`), `0xAF` energy, `0xA6` lattice, `0xA2` rows, `0xAE` flow control & `0xA3` probe | `203 DPI` • `384 px` (57 mm) • `LSB First` • `30s` floor (`12 mm/s`) | [Core Innovations CTP500 (BLE `51 78` revisions)](docs/devices/core-innovations-ctp500.md) and [MX / GB / GT pocket thermal printers](docs/devices/cat-pocket-ble.md) |
| **Custom Overrides** | Any family above with custom per-printer hardware values | Custom DPI (`72–600`) • Custom width (`64–4096 px`) | Tunable for rebranded or clone thermal hardware |

See [PRD.md](PRD.md) for product requirements and what is shipped or planned, [TODO.md](TODO.md) for outstanding work, and [docs/README.md](docs/README.md) for Device Definitions, Protocol Specs, and Transport Specs.

---

## Key Features

- **Simultaneous Multi-Printer Roster:** Save multiple named printers (e.g., multiple 8.5" banner printers, a 57 mm pocket printer, and an 80 mm ESC/POS receipt printer) and switch active targets from the top bar on any tab.
- **Concurrent System Android `PrintService`:** Exposes every saved and detected Bluetooth/USB printer in Android's native Print dialog (`ThermalPrintService` → *"Thermal Banner Printer Driver"*), advertising per-printer DPI and paper sizes. A banner length picked in the Print dialog keeps the page's real shape unless you choose the exact length.
- **Per-Device Concurrency Locking:** `TransportLockManager` assigns a coroutine `Mutex` per physical endpoint so work targeting the same device is serialized safely. The app currently runs **one print job at a time** across all printers.
- **Continuous Banners (up to 32 ft), Note / Scroll Mode & Mega-Banner Tiling (up to `3×` for text, `4×` for images and PDFs):** Print large 90°-rotated horizontal banners (**Solid**, **Hollow Outline**, and **Double Outline** styles, borders, edge registration marks) or switch to **Note / Scroll Mode** to wrap long lists and text notes upright down the roll with hanging bullet indentation and a remembered Android Share-Sheet (`text/plain`, `image/*`, `application/pdf`) mode preference.
- **Fan-Fold Sheets (`8.5" × 11"` & `A4`):** Black-Mark (`0x26`) or Plain Pad (`0x0B`), sheet length trim (`±10 mm`), PDF page-range filtering, and reverse stacking order.
- **4×6 & Custom Labels:** Built-in `4" × 6"`, `4" × 4"`, `3" × 2"`, `2" × 1"`, pocket strips, and saved **Custom Media Presets** (`W × H` mm), plus **Carrier PDF Crop Presets** (`Auto Smart`, `Full`, `Top ½`, `Bottom ½`, `Left ½`, `Right ½`, `Manual Box`), auto 90° rotation, **Crisp Barcode Mode**, and horizontal alignment/offset calibration.
- **Quick Label Maker:** On-device ZXing rendering for **QR Code**, **Wi-Fi QR**, **Code-128 Barcode**, **Storage Bin**, and **Address** labels scaled to each printer's DPI.
- **Banner & Label Icons + Plugin Add-Ons:** Smart flanking bookend slots (with horizontal mirror) on Text Banners, badge slots on Quick Labels, and shared Sticker Overlays across Text, Label, and Image/PDF Banners. Supports local SVG/PNG file picking (`ACTION_OPEN_DOCUMENT`) plus an open `<queries>` / `ContentProvider` / `ACTION_PICK_ICON` plugin contract (passing privacy-filtered banner, label, or media context via `EXTRA_CONTEXT_TEXT`) with one-click Obtainium installation for the optional [ThermalBannerIcons](https://github.com/creuzerm/ThermalBannerIcons) companion (`35,681` icons + optional local AI printability check & theme search), while keeping the core driver 100% offline (`zero INTERNET`).
- **Smart Bluetooth Drain, Flow Control & Persistent Sessions:** Honors `0xAE` BLE pause/resume flow control, sends protocol completion probes (`GS r 1`, `0xA3`, `1F 11 11`) to finish early once a printer confirms buffer drain, auto-scales drain time by physical print length (up to `600 s`) with a live countdown and **Finish Now** override, and supports optional **Keep Bluetooth Connected** idle-timeout sessions (`1–15 min`).
- **Live 1-Bit Thermal Preview & Diagnostics:** **Floyd-Steinberg**, **Atkinson**, and **Hard B&W Threshold** dithering with one-tap **Auto Contrast**, **Remove Background** (`0%–50%` gray white-clip to pure white), **Brightness**, **Contrast**, **Threshold**, **Invert**, and **Horizontal Mirror**, multi-copy support across Banner Roll, Fan-Fold, and Label modes, bounded local caching (`PrintMediaCache`) of staged/shared media for repeat printing and history reprints, on-request hardware status checks, 1.2" calibration strips, thermal cooldown pacing, Foreground Service + Wake Lock, and recent job re-printing.
- **Easy Mode & Plain-Language Help:** Starts in **Easy Mode** with four tabs (**Banner**, **Pictures**, **Labels**, **Printer**), everyday words, and an always-visible **Print** button. Tap any `?` for a plain explanation that also teaches the proper term, or open **Printing words, explained**. **Advanced Mode** (top-bar `?` menu) adds the **Driver** tab and every technical control, with detailed help.

---

## Architecture Overview

| Package | Responsibility |
| :--- | :--- |
| `app/src/main/java/com/creuzerm/thermalbanner/protocol/` | `ThermalProtocolDriver`, `ProtocolFamily`, `DriverRegistry`, `PhomemoM832Driver`, `EscPosRasterDriver`, `CatBleProtocolDriver`, and `StreamingMonochromeEncoder` (`MSB_FIRST` / `LSB_FIRST`) |
| `app/src/main/java/com/creuzerm/thermalbanner/render/` | Streaming `BandSource` / `PagedSource` renderers (`BannerRenderer.kt`, `PagedMediaRenderer.kt`, `LabelMakerRenderer.kt`, `ThermalPreviewUtil.kt`, `ImageToneAnalyzer.kt`) parameterized by `dpi` and `headWidthDots` |
| `app/src/main/java/com/creuzerm/thermalbanner/icons/` | `IconPluginContract`, `IconPluginRepository` (`<queries>` + `ContentProvider` + Obtainium launcher), `SvgSanitizer`, `IconLayoutMath`, and `IconSpriteCache` (`AndroidSVG` + PNG thermal styles) |
| `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/` | `ThermalBluetoothTransport` (Classic SPP + BLE GATT streaming, flow control, completion probes, persistent idle sessions, status polling), `BluetoothDrainPolicy`, and `TransportLockManager` |
| `app/src/main/java/com/creuzerm/thermalbanner/usb/` | `ThermalUsbTransport` (USB Printer Class / known VID bulk OUT/IN transfers and VID/PID device resolution) |
| `app/src/main/java/com/creuzerm/thermalbanner/printservice/` | `ThermalPrintService` (Android system `PrintService` publishing simultaneous printers and routing queued PDF jobs) |
| `app/src/main/java/com/creuzerm/thermalbanner/service/` | `PrintExecutionHost` (owns the running print and printer connections, independent of the screen), `PrintForegroundService` (Android connected-device foreground service + partial wake lock) |
| `app/src/main/java/com/creuzerm/thermalbanner/data/` | `PrinterPrefs` (`SavedPrinterProfile`, `CustomMediaPreset`, `DriverSettings`), `PrintHistoryStore`, and `PrintMediaCache` |
| `app/src/main/java/com/creuzerm/thermalbanner/ui/` | `MainViewModel`, `EasyLabels.kt`, `EasyPrinterUi.kt`, `PlainLanguageHelp.kt`, `StudioTabLayout.kt`, `IconStudioUi.kt`, `FeatureHelpCatalog.kt`, `FeatureHelpUi.kt`, and Jetpack Compose UI (`ThermalBannerApp.kt`) |
| `app/src/test/java/com/creuzerm/thermalbanner/` | JVM TDD & Robolectric/Compose tests (`M832ProtocolTest.kt`, `MultiPrinterDriverTest.kt`, `TransportAndProfileTddTest.kt`, `MediaSizingAndBridgeTddTest.kt`, `CiReliabilityAndPrintServiceTddTest.kt`, `BluetoothDrainAndFlowControlTddTest.kt`, `IconPluginAndLayoutTddTest.kt`, `IconContextSeedingTddTest.kt`, `ImageToneAndContrastTddTest.kt`, `TextNoteModeTddTest.kt`, `FeatureHelpCatalogTddTest.kt`, `EasyModeAndPlainHelpTddTest.kt`, `EasyModeUiTest.kt`, `MainViewModelTest.kt`, `AppManifestContractTest.kt`, `PrinterPrefsPersistenceTest.kt`, `PictureAndIconOutputTest.kt`, `RenderedOutputTest.kt`, `ShareIntoAppTest.kt`, `TurnOnBluetoothTest.kt`) |

---

## Building from Source & TDD

### Prerequisites
- **JDK 17 or newer**
- **Android SDK** (`compileSdk` 37.2, `buildToolsVersion = "36.0.0"`)
- **Target Device:** Android 8.0+ (`minSdk = 26`, `targetSdk = 34`)

### 1. Configure `local.properties`
Create a `local.properties` file in the repository root (excluded from Git via `.gitignore`):

```properties
# Linux / macOS
sdk.dir=/path/to/Android/Sdk

# Windows example
# sdk.dir=C\:\\Users\\<your-user>\\AppData\\Local\\Android\\Sdk
```

### 2. Run TDD Tests & Build APKs

**Linux / macOS:**
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- **Windows (PowerShell):** *(Note: `debug` builds use `applicationIdSuffix = ".debug"` so they install side-by-side next to Obtainium release installs without affecting saved printers.)*
```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### 3. CI/CD Workflows
- **[CI (TDD & Debug APK)](.github/workflows/ci.yml):** Runs on every push/PR to `main`, runs unit tests, Android Lint, debug and release builds, and an offline-permission/manifest check, uploads JUnit XML reports, and publishes a downloadable debug APK workflow artifact.
- **[Release APK (Obtainium)](.github/workflows/release.yml):** Runs on `v*` tags (or manual dispatch), checks the tag looks like `vX.Y.Z` with minor and patch at 99 or below, fails if the signing secrets are missing, runs unit tests and Android Lint, stamps `versionName` / monotonic `versionCode` from the tag, builds `assembleRelease`, attests build provenance, and creates a GitHub Release with `ThermalBannerPrinter-vX.Y.Z.apk` and its `.sha256` checksum.
- **Workflow security:** both workflows run with a read-only token by default (the release job alone may write releases and attestations), do not keep checkout credentials, and pass tag names and secrets through environment variables rather than pasting them into scripts. Signing passwords reach only the build step.

### 4. Enable the System Print Service (Optional)
1. Open **Android Settings → Connected devices → Connection preferences → Printing** (or tap **Open Android Print Settings** in the app's **Printer** tab).
2. Enable **Thermal Banner Printer Driver**.
3. Saved Bluetooth and USB printers appear automatically in the Android print dialog.

---

## Adding a New Printer Protocol

See [CONTRIBUTING.md](CONTRIBUTING.md) for the full TDD guide. In brief:
1. Write unit tests first in `app/src/test/java/com/creuzerm/thermalbanner/`.
2. Implement `ThermalProtocolDriver` in `app/src/main/java/com/creuzerm/thermalbanner/protocol/`.
3. Register the protocol in `ProtocolFamily` (`ThermalProtocol.kt`) and `DriverRegistry.kt`.
4. Verify `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` pass.

---

## Privacy, Permissions & Offline Guarantee

- **100% Local & Offline:** No analytics, telemetry, ads, or network calls (`AndroidManifest.xml` does not declare `INTERNET`). See [SECURITY.md](SECURITY.md).
- **Permissions Used:**
  - `BLUETOOTH_CONNECT` & `BLUETOOTH_SCAN` (`neverForLocation`; legacy BT/location permissions scoped to `maxSdkVersion="30"`): Discover and print to Bluetooth thermal printers.
    If Bluetooth is off, **Turn on Bluetooth** shows Android's own question. The app never switches Bluetooth on by itself.
  - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `WAKE_LOCK`: Keep long banner print jobs running if the screen turns off or the app is closed.
  - `POST_NOTIFICATIONS`: Show live print progress and the **Cancel** action.
  - `android.hardware.usb.host` (`required="false"`): Optional USB-C OTG printing.
- **Files from other apps:** pictures, PDFs and icons handed over by Share, Open with, or an icon add-on are opened only as `content://` links served by another app. `file://` links and links to this app's own storage are refused, so another app cannot use this one to read its private files.

---

## License & Disclaimer

Licensed under the [MIT License](LICENSE).

This is an independent personal/community open-source project and is not affiliated with, endorsed by, or supported by Phomemo, QuYin, Core Innovations, Seiko Epson Corporation, or any other hardware manufacturer. All product names and trademarks remain the property of their respective owners.
