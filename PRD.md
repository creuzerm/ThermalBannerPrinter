# Product Requirements Document (PRD) — Thermal Banner Printer & Multi-Printer Android Driver

## 1. Overview, Positioning & Problem Statement

**Thermal Banner Printer is an Android System Print Driver first.** Its primary mission is to let users print reliably from **any third-party Android app** (Chrome, Gmail, Docs, Google Photos, PDF viewers, shipping/carrier apps) directly to portable and desktop direct-thermal printers through Android's native Print dialog and Share sheet.

Existing manufacturer apps fail at this core workflow: they lock users inside single-vendor apps, force clunky export-and-reimport steps, strip-slice wide photos when invoked from `PrintHelper`, or impose artificial paper-length caps.

**In-app printing utilities are secondary** value-add tools that provide capabilities vendor apps omit or restrict—most notably continuous panoramic banners and **multi-page Mega-Banner tiling (`1×`–`n×`) with optional cut marks**, alongside shipping-label auto-crop, a Quick Label Maker, and live 1-bit thermal preview controls.

Across both third-party printing and in-app tools, supported physical media spans:
1. **Continuous Thermal Rolls** up to `8.5"`, `A4`, `110 mm`, `80 mm`, `57 mm`, and `53 mm` rolls.
2. **Fan-Fold Sheets** (`8.5" × 11"` US Letter, `A4`, `4" × 6"` shipping labels).
3. **Die-Cut & Black-Mark Labels** (notably `4" × 6"` shipping labels, `4" × 4"`, `3" × 2"`, `2" × 1"`, and custom sizes).

All hardware-, protocol-, and transport-level specifications are decoupled from this PRD in the [Driver Specs Index](docs/README.md).

---

## 2. Ideal User Experience (UX)

### 2.1 Guiding UX Principles
- **Print-Driver-First:** Printing from Chrome, Gmail, Photos, or PDF viewers is the primary, zero-friction path. Setup exists to get the user ready to print from other apps in under two minutes.
- **Easy by Default, Powerful on Demand:** New users start in **Easy Mode**, seeing only printer names, connection status, paper size, and darkness. Wire-level parameters remain tucked behind an explicit **Advanced Mode** toggle.
- **Self-Documenting Controls Across All Features:** Every tab, studio control, media/label option, icon/sticker tool, printer profile field, and driver setting must provide concise inline help text explaining **what it does**, paired with a tap-to-expand contextual help detail (`?`) covering **when to use/change it** and **concrete examples**, plus an in-app **Quick Navigation Guide** and a persisted **Show Inline Help Hints** toggle (default `ON`) accessible from the top bar and Driver tab.

### 2.2 First-Run Onboarding & Easy Mode (Default)
1. **Guided Driver Activation:** A clean checklist walks new users through granting required runtime permissions (Bluetooth, optional USB-C OTG, Notifications) in plain language and provides a one-tap button + live status indicator to enable **Thermal Banner Printer Driver** in Android Printing Settings.
2. **Easy Mode — Curated Printer Setup:**
   - Tapping **Add Printer** scans nearby Bluetooth (Classic & BLE) and connected USB OTG printers and matches them against a curated catalog of well-documented thermal printer definitions (sourced from `docs/devices/`).
   - Users simply pick a discovered printer (or choose a supported model family from the list) and tap **Save**. The app applies pre-tuned defaults (DPI, head width, protocol, bit order, drain hold, dithering) with zero hex codes, UUIDs, or byte timings shown.
   - As more well-documented thermal printers are added to `docs/devices/` and `DriverRegistry`, they automatically appear as one-tap Easy Mode choices.
3. **Confidence Check (Optional):** Offers a one-tap **Print Test Strip** button so users confirm paper alignment and darkness right away before switching to third-party apps.

### 2.3 Printer Fleet Management (Add, Switch & Remove)
- **Add Printers:** Users can add multiple printers (e.g., an 8.5" wide banner printer, a 4"×6" label printer, and a 57 mm pocket printer) via Easy Mode discovery/catalog or Advanced Mode custom profiles.
- **Switch Printers:** In-app tools show the active printer in a compact top selector; all saved printers remain **concurrently published** to Android's system Print dialog so users pick their target directly inside third-party apps without reopening Thermal Banner Printer first.
- **Remove Printers:** Users can remove any saved printer from the fleet with a confirmation prompt. Removal immediately deletes the stored profile and unpublishes it from `ThermalPrintService`, safely reassigning the active printer if another saved profile remains (or returning to the empty-state Add Printer prompt if none remain).

### 2.4 Mandatory Contextual Help Across All Features & Advanced Controls
Every feature across all five app tabs (**Banner**, **Docs**, **Maker**, **Printer**, **Driver**) plus **Icon Add-Ons & Sticker Overlays** must include concise inline help text (toggleable via **Show Inline Help Hints**) and a tap-to-expand `?` helper with **when to use** guidance and **concrete examples**, backed by a top-bar **App Navigation Guide** dialog.

#### All-Features Help Coverage
| App Area | Covered Controls & Navigation Help |
| :--- | :--- |
| **Top-Bar App Navigation Guide** | Quick `?` menu explaining System Print (`PrintService`), Share sheet (`ACTION_SEND`), all 5 tabs with one-tap tab jump, and the global **Inline Help Hints** toggle. |
| **Banner & Note Studio (`Banner`)** | Print Mode (`Banner` vs. `Note / Scroll`), `ACTION_SEND` shared-text default, `1-Bit Preview` / `Mirror` / `Invert`, Note size (`8–48 pt`) / alignment / line spacing, Mega-Banner strips (`1×–3×`), letter fill styles, fonts, borders, and Auto/Fixed length (`1–32 ft`). |
| **Docs, Media, Fan-Fold & Labels (`Docs`)** | Paper/Media mode (`Banner Roll`, `Fan-Fold Sheet`, `4x6 & Labels`), sheet/label sizes & sensors, Quick Toggles (`Auto Contrast`, `Remove BG`, `1-Bit Preview`, `Mirror`, `Invert`), Crop presets (`Auto Smart`, `Full`, halves, `Manual Box`), `Crisp Barcode Mode`, Fit mode, Content Scale (`25%–150%`), PDF Page Range & Reverse Order, Auto-Rotate, Mega-Banner (`1×–4×`), Seamless PDF stitch, Proportional/Fixed length (`0.25–32 ft`), Copies, and Tone/Contrast (`Brightness`, `Contrast`, `White Clip 0%–50%`, `Dither Threshold`). |
| **Quick Label Maker (`Maker`)** | Label templates (`QR + Text`, `Wi-Fi QR`, `Code-128`, `Storage Bin`, `Address`), Target Label Size, Wi-Fi security (`WPA`/`WEP`/`Open`), Border Frame, and Copies. |
| **Icons & Sticker Overlays** | Flanking Header/Footer & Bookend slots (with mirror toggle), Label Badge slot, Freeform Sticker Overlays (`X`/`Y`/Size/Rotation), and zero-`INTERNET` Obtainium Icon Add-Ons. |
| **Printer & Driver Settings (`Printer` / `Driver`)** | Saved fleet & Quick-Add templates, BT/USB discovery, System Print Driver link, Custom Media Presets, Roll Width, Label Alignment/Offset/Post-Feed, Fan-Fold Trim, Darkness, Dither Mode, Block Mode, Cooldown Pause, Pacing Delay, Tear-Off Feed, Calibration tests, Recent Jobs, and Diagnostic Logs, plus all hardware/protocol overrides below. |

Toggling **Advanced Mode** unlocks full hardware, protocol, and transport overrides for unsupported clones, dual-firmware hardware revisions, and fine calibration. **Every advanced field must display inline help text with examples:**

| Advanced Control | Required Inline Help Pattern (Explanation + Trigger + Example) |
| :--- | :--- |
| **Protocol Family** | Explains the wire language spoken by the printer; tells users when to switch (e.g., *"If your 57 mm pocket printer prints blank paper or gibberish under ESC/POS, switch to Pocket BLE Framed (51 78)."*). |
| **DPI & Printhead Width (px)** | Explains dots-per-inch and printable head width (`72–600 DPI`, `64–4096 px`); gives concrete examples (e.g., *"Standard 57 mm / 58 mm pocket printers use `203 DPI` / `384 px`; 80 mm receipt printers use `203 DPI` / `576 px`; 8.5\" wide printers use `300 DPI` / `2352 px`."*). |
| **Bit Order (`MSB First` / `LSB First`)** | Explains horizontal pixel bit packing; tells users the visual symptom (e.g., *"Use `LSB First` if 8-pixel columns appear mirrored or scrambled inside each horizontal strip."*). |
| **Transport Mode (`Auto` / `SPP` / `BLE` / `USB`)** | Explains physical link selection and `Auto` fallback order (e.g., *"Use `BLE GATT` if Classic Bluetooth pairing fails; use `USB-C OTG` for fastest zero-dropout 32 ft banners."*). |
| **BLE Characteristic Hint** | Explains optional GATT write UUID substring matching with examples (e.g., *"Leave blank for default (`ff02`, `ae01`). Enter a custom 4-hex prefix like `2af1` if your printer connects but never receives data."*). |
| **Block Mode & Chunk Pacing** | Explains `Seamless` vs. `Chunked (255 lines/block)` and inter-chunk delay (e.g., *"Use `Chunked 255` and increase pacing (`6–10 ms`) if long prints drop lines or stall mid-page on small-buffer pocket printers."*). |
| **Disconnect Drain Hold (`0–180 s` floor, auto-scaled up to `600 s`)** | Explains automatic print-length drain scaling (`Auto-Scale Drain by Print Length`, `Estimated Print Speed 5–150 mm/s`), early exit on printer completion replies, live countdown with **Finish Now**, and optional **Keep Bluetooth Connected** (`1–15 min` idle auto-disconnect). |
| **Auto-Cut & Sensor Mode** | Explains `Gap`, `Black Mark`, and `Continuous` media sensors plus cutter commands (`Partial`, `Full`, `Feed + Cut`) with examples (e.g., *"Use `Gap` for die-cut 4\"×6\" labels; use `Continuous` for banner rolls."*). |
| **Thermal Cooldown Pacing** | Explains periodic mid-job pauses (`2–15 s` every `1–10 ft`) with examples (e.g., *"Set a `5 s` pause every `3 ft` on dense photo banners to prevent thermal head shutoff."*). |
| **Status & Raw Hex Diagnostics** | Explains hardware telemetry flags (battery, paper, cover, overheat) and raw hex output for troubleshooting or filing printer-support requests. |

### 2.5 Primary Journey — Printing from 3rd-Party Apps (Print Driver First)
1. **Standard Android Print Flow (`ThermalPrintService`):**
   - User taps **Print** in any third-party app (Chrome, Gmail, Google Photos, Drive, PDF viewer, shipping app) and selects a saved printer.
   - Standard `8.5" × 11"` remains the default `PrintAttributes` aspect ratio so `PrintHelper`-based apps (such as Google Photos) do not pre-slice wide images before handing off to the driver.
   - Selecting **Print** hands the job off to a focused **Print Preview & Adjust** sheet (with an `IMPORTANCE_HIGH` tap-to-open notification fallback when Android blocks background activity launches).
   - In Easy Mode, the handoff sheet surfaces only essential job controls: live **1-Bit Thermal Preview**, **Paper/Label Preset**, **Auto-Crop & Manual Crop**, **Scale/Zoom (`25%–150%`)**, **Banner Length**, **Darkness**, and one-tap **Print**.
   - Printing runs in a foreground service with wake lock and a live progress + **Cancel** notification so the user can immediately return to their previous app.
2. **Android Share Sheet (`ACTION_SEND`):**
   - Sharing an image, panorama, PDF, or text directly to **Thermal Banner Printer** opens the same focused preview/adjust flow for 100% uncropped printing.
3. **Scaling, Cropping, Zooming & Roll Pagination:**
   - Unified layout controls allow users to scale, crop, zoom, and span content across multiple pages or continuous strips (adapted naturally for continuous thermal rolls as well as sheet and label media).

### 2.6 Secondary Journey — In-App Studio & Value-Add Utilities
Offered as secondary tabs/tools for workflows vendor apps do not support well:
- **Continuous & Multi-Page Mega-Banner Studio (Signature Feature):**
  - **Text Banner Studio & Note / Scroll Mode:** Offers both rotated 90° horizontal banners (**Solid**, **Hollow Outline**, and **Double Outline** styles rendered via clean merged-silhouette outer strokes, borders, and auto or fixed length) and **Note / Scroll Mode** (upright portrait wrapping down the roll with hanging bullet/checklist indentation, configurable font size/alignment/line spacing, and remembered `ACTION_SEND` shared-text mode preference).
  - **Image & PDF Banners:** Auto-rotates landscape graphics and stitches multi-page PDFs seamlessly.
  - **Multi-Page Mega-Banner Tiling (`1×`–`n×`) with Optional Cut Marks:** Splits oversized banners into multiple paper-width continuous strips (e.g., `8.5"`-wide strips assembling to `17"`, `25.5"`, `34"`, or wider) for wall assembly, featuring **optional cut marks** (toggleable corner/edge trim crop marks and registration tick marks so users can trim margins cleanly and align adjoining strips accurately).
- **Fan-Fold & Shipping Label Toolkit:** Page-range filtering, reverse stacking order, `±10 mm` height trim calibration, carrier PDF crop presets, and crisp barcode thresholding.
- **Quick Label Maker:** On-device QR, Wi-Fi QR, Code-128, Storage Bin, and Address label generator scaled to each printer's DPI.
- **Banner & Label Icons (Smart Slots + Sticker Overlays):** Adds crisp monochrome vector/raster icons across **Text Banner Studio** (left/right flanking bookend slots with mirror toggle), **Quick Label Maker** (badge slot), and **Image & PDF Banners** (shared freeform sticker overlay layer). Core stays 100% offline (`zero INTERNET`) with a built-in local SVG/PNG picker plus an **Icon Add-Ons** panel offering one-click Obtainium installation of external icon plugins such as the optional `ThermalBannerIcons` Companion APK, seeding `ACTION_PICK_ICON` with privacy-filtered banner/label/media context (`EXTRA_CONTEXT_TEXT`, excluding Wi-Fi passwords, personal addresses, and generic camera filenames) for automatic simple-keyword or AI-when-ready lookup (see [Icon Plugin & Companion Spec](docs/plugins/ICON_PLUGIN_SPEC.md)).
- **Print History:** Local recent-job log for one-tap re-printing.

---

## 3. Connection & Protocol Architecture

To keep product requirements independent of specific printer models and wire encodings, all hardware- and link-level specifications live under [docs/README.md](docs/README.md):

- **Protocol Boundary (`ThermalProtocolDriver` & `ProtocolFamily`):** Capability reporting (`PrinterCapabilities`), continuous raster streaming, paged media streaming, feed-only sequences, status polling/parsing, and exact byte-count estimation. See [docs/protocols/](docs/README.md#protocol-specs).
- **Transport Boundary (`TransportMode`, `BluetoothDrainPolicy` & `TransportLockManager`):** Physical links (**Bluetooth Classic SPP**, **BLE GATT**, and **USB-C OTG**) handle discovery, MTU/chunk sizing, pacing, mid-stream flow control (`0xAE` on `CAT_BLE_5178`), end-of-job completion probes (`GS r 1`, `0xA3`, `1F 11 11`), dynamic length-scaled drain holds (`0–180 s` floor, up to `600 s` auto-scaled) with **Finish Now**, optional persistent idle-timeout Bluetooth sessions (`1–15 min`), and per-endpoint concurrency locking. See [docs/transports/](docs/README.md#transport-specs).
- **Device Definitions & Easy-Mode Catalog (`DriverRegistry`):** Documented printers under [docs/devices/](docs/README.md#device-definitions) feed vendor-neutral Quick-Add templates for Easy Mode while per-printer overrides support custom hardware in Advanced Mode.
- **Icon Plugin & Add-On Boundary:** Core stays free of bundled icon bloat, network code, and heavy AI runtimes by exposing an open `<queries>` / `ContentProvider` / `ACTION_PICK_ICON` plugin contract and Obtainium deep-link handoff. See [docs/plugins/ICON_PLUGIN_SPEC.md](docs/plugins/ICON_PLUGIN_SPEC.md).

---

## 4. Functional Requirements (Prioritized)

### 4.1 Primary — System `PrintService` & 3rd-Party App Handoff
- **`ThermalPrintService`:** Concurrently publishes all saved and detected Bluetooth/USB printers to Android's native Print framework, keeping `STD_LETTER` (`8.5" × 11"`) as default `MediaSize` alongside `STD_PHOTO_4X6`, `STD_SQUARE`, and selectable Banner (`0.25–32 ft`), Fan-Fold, Label, and Custom Preset media sizes.
- **Reliable Job Staging:** Extracts `ParcelFileDescriptor` and `PrintJobInfo` on the main thread, buffers PDFs on `Dispatchers.IO`, stages via `ThermalPrintJobBridge`, and pairs `singleTop` `MainActivity` launch with a high-priority notification fallback. Staged Android Print PDFs and transient shared media are retained in a bounded local cache (`PrintMediaCache`) across completion/cancellation for immediate repeat printing, tweaks, retries, and Print History reprints, with multi-copy support across Banner Roll, Fan-Fold, and Label modes.
- **Share Sheet (`ACTION_SEND`):** Accepts `image/*`, `application/pdf`, and `text/plain` directly from third-party apps without pre-cropping, routing shared text into the user's remembered **Banner (Rotated)** or **Note / Scroll** default mode (and updating that default when switched on a shared item).

### 4.2 Printer Setup, Easy/Advanced Modes & Fleet Management
- **Easy Mode / Advanced Mode Toggle:** Persisted UI preference defaulting to **Easy Mode** for streamlined onboarding and hiding wire/transport overrides until **Advanced Mode** is enabled.
- **Inline Contextual Help & Navigation Guide:** All 5 tabs (**Banner**, **Docs**, **Maker**, **Printer**, **Driver**) and Icon Studio sections render inline + tap-to-expand (`?`) contextual help text with trigger conditions and concrete examples from a centralized pure-Kotlin `FeatureHelpCatalog`, paired with a top-bar **App Navigation Guide** and a persisted `showHelpHints` toggle (default `true`).
- **Add / Switch / Remove Fleet:** Supports adding multiple printers (via Easy Mode curated templates or Advanced Mode custom profiles), switching the active printer, and removing saved printers with confirmation and clean `PrintService` updates.

### 4.3 Secondary — Continuous Banners & Multi-Page Mega-Banner Tiling
- **Text, Note / Scroll, Image & PDF Banners:** Supports continuous streaming, upright wrapped portrait notes/lists (`TextPrintMode.NOTE` with hanging bullet indentation, adjustable point size, alignment, and line spacing), borders, inter-page PDF margin trimming, and `Solid` / `Hollow Outline` / `Double Outline` text styles. Outline modes render via multi-pass outer stroke plus interior knockout fill with unhinted subpixel alignment, optical letter-spacing compensation, and proportional stroke scaling across pocket, wide-format, and Mega-Banner strips (including the diagnostic calibration strip) so variable fonts never show internal overlapping box seams.
- **Mega-Banner Tiling (`1×`–`n×`) & Optional Cut Marks:** Tiles oversized banners across `2`–`n` continuous strips with a toggle for **Cut Marks & Registration Ticks** along strip edges/corners for accurate trimming and multi-strip alignment.
- **Banner & Label Icons, Smart Slots & Sticker Overlays:** Supports Smart Slots (Left/Right bookend slots with optional horizontal mirror on Text Banners; badge slot on Quick Labels) alongside a shared Sticker Overlay layer (`normalizedX`, `normalizedY`, `scale`, `rotationDeg`) across Text, Label, and Image/PDF Banners. Accepts both SVG (`image/svg+xml`, vector-rendered cleanly at Mega-Banner DPIs) and PNG (`image/png`) icons with per-icon thermal styles (`Solid`, `Hollow Outline`, `Invert`, `Mirror`) rendered strictly within the `256`-row band memory budget, backed by a defense-in-depth SVG allowlist sanitizer.

### 4.4 Secondary — Fan-Fold Sheets & Shipping / Die-Cut Labels
- **Fan-Fold Modes:** Supports `8.5" × 11"` US Letter, `A4`, and `4" × 6"` fan-fold labels using Black Mark or Plain Full-Sheet Padding sensor modes (per protocol spec) with `±10 mm` height trim calibration, page-range filtering (`"1-2, 4"`), and reverse stacking order.
- **4×6 & Custom Labels:** Built-in `4" × 6"`, `4" × 4"`, `3" × 2"`, `2" × 1"` plus user-saved **Custom Media Presets** (`W × H` mm/inches, sensor mode, alignment, offset, darkness).
- **Carrier PDF Crop Presets & Barcode Sharpness:** **Auto Smart Crop**, **Full Page**, **Top ½**, **Bottom ½**, **Left ½**, **Right ½**, and **Manual Crop Box** (`L/T/R/B` sliders) with automatic 90° rotation, **Crisp Barcode Mode** (hard 1-bit threshold), `Auto`/`Left`/`Center`/`Right` alignment, and `±15 mm` horizontal nudge.

### 4.5 Secondary — Quick Label Maker, Icon Add-Ons & 1-Bit Thermal Preview
- **Quick Label Maker:** Generates native print-resolution labels (scaled to each printer's configured DPI) on-device via ZXing (`QR Code`, `Wi-Fi QR`, `Code-128 Barcode`, `Storage Bin`, `Address`), with optional Smart Badge icons and sticker overlays.
- **Zero-`INTERNET` Icon Sourcing & Obtainium Add-Ons:** Includes a built-in local SVG/PNG file picker (`ACTION_OPEN_DOCUMENT`) plus automatic discovery of installed icon plugin APKs via `<queries>` / `ContentProvider` / `ACTION_PICK_ICON` (passing privacy-filtered `EXTRA_CONTEXT_TEXT` so plugins seed offline search on simple phrases or trigger AI theme search when ready), and an **Icon Add-Ons** panel with one-tap `obtainium://app/...` deep-link installation (with browser fallback to GitHub Releases). Network icon fetching (8-library offline FTS4 search index with on-demand HTTPS SVG fetch) and optional local AI printability/sanity inspection (pluggable LiteRT-LM registry + optional user-configured LAN vision endpoint) live exclusively in the separate companion repository (`ThermalBannerIcons`) per [ICON_PLUGIN_SPEC.md](docs/plugins/ICON_PLUGIN_SPEC.md).
- **Live 1-Bit Thermal Preview:** Real-time preview of exact monochrome dithered dots (`Floyd-Steinberg`, `Atkinson`, `Threshold`) with one-tap **Auto Contrast**, **Remove Background / White Clip** (`0%–50%` gray forced to pure white), **Brightness** (`-80..+80`), **Contrast** (`0.5×..2.5×`), **Threshold** (`40..220`), **Invert Colors**, and **Mirror Horizontally**.

### 4.6 Hardware Reliability & Print History
- **Foreground Print Service + Wake Lock:** Keeps multi-minute prints alive with screen off, showing live progress and **Cancel**.
- **Thermal Cooldown Pacing:** Optional automatic pause (`2–15 s`) every `N` feet (`1–10 ft`) mid-stream.
- **Pre-Print Status Check & History:** Queries hardware status via each protocol's status spec (reporting battery %, paper state, cover state, overheat flag, and raw hex where supported) and persists recent jobs locally for one-tap re-printing.

---

## 5. Non-Functional Requirements
- **Fixed Memory Streaming:** All banner and paged jobs render in `256`-row vertical bands (`< 4 MB` peak bitmap footprint even on 32 ft wide-format banners).
- **Android Compatibility & Offline Privacy:** `minSdk = 26`, `targetSdk = 34`; handles Android 12+ Bluetooth (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`) and Android 13+ notification (`POST_NOTIFICATIONS`) runtime permissions; 100% local/offline (`INTERNET` permission omitted from the core APK—all on-demand icon downloads and optional local AI inspection reside in external add-on/companion APKs).

### CI/CD Quality & Testing Gates
- **Tier 1 (Active CI Gates):** JVM TDD unit suite (protocol framing, band-boundary dithering for Floyd-Steinberg & Atkinson, non-byte-aligned widths, noisy/truncated status parsing, `ThermalPrintService` default-media anti-strip-slicing & printer-ID routing, `PrintHistoryStore` JSON/cap/dedup, media sizing, Note / Scroll word-wrapping & sizing math, outline text render passes & stroke scaling, transport locking, brand-free templates, `FeatureHelpCatalog` 100% topic coverage & brand-free help copy validation, plugin contract & context-seeding extraction/privacy rules, SVG allowlist sanitization, and icon slot/overlay layout math), Android Lint (`lintDebug`), Debug + Release APK compilation (`assembleDebug`, `assembleRelease`), APK offline/manifest verification (confirming `android.permission.INTERNET` is absent and `BIND_PRINT_SERVICE` + `ACTION_SEND` are present), and `apksigner verify` on tagged releases.
- **Tier 2 (Planned — Framework/Robolectric):** `ImageUriDecoder` fallback chain & EXIF rotation, renderer memory/output checks, and transport discovery/hint fakes.
- **Tier 3 (Planned — Emulator Compose UI):** End-to-end Easy/Advanced onboarding, Add/Switch/Remove printer flows, and `ACTION_SEND` launch checks on API 34 emulator.
