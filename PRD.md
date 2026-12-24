# Product Requirements Document (PRD) — Thermal Banner Printer

**Baseline:** v2.5.0 plus the unreleased Easy Mode work, reviewed 2026-12-23 against the code. Outstanding work lives in [TODO.md](TODO.md); hardware, protocol, and transport details live in the [Driver Specs Index](docs/README.md).

**How to read this document.** Every requirement has a stable ID and a status. IDs are never reused or renumbered.

| Status | Meaning |
| :--- | :--- |
| **Shipped** | In the code on `main`. Not a claim that it was tested on every printer; see [Hardware Verification](#7-hardware-verification). |
| **Partial** | Works, but part of the requirement is missing or wrong. The gap is stated and linked to a `TODO.md` item. |
| **Planned** | Wanted, not built. Must not be described as existing in the README, help text, or release notes. |

---

## 1. Overview

### 1.1 Problem & Positioning
**Thermal Banner Printer is an Android system print driver first.** It lets users print from any third-party Android app (Chrome, Gmail, Docs, Google Photos, PDF viewers, shipping apps) to portable and desktop direct-thermal printers through Android's native Print dialog and Share sheet.

Manufacturer apps fail at this: they lock users inside a single-vendor app, force export-and-reimport steps, slice wide photos into strips, or cap paper length.

**In-app tools are secondary.** They cover what vendor apps omit: long continuous banners, multi-strip Mega-Banners, shipping-label cropping, a label maker, and a 1-bit thermal preview.

### 1.2 Users
1. **Primary: the owner.** Prints from an Android tablet and other Android devices to several thermal printers of different brands.
2. **Family members, including early teens.** Use the same printers without knowing printing terms. Easy Mode and its help are written for them.
3. **Secondary: the public.** Anyone with a compatible printer who installs from GitHub or Obtainium. Support is best effort.

### 1.3 Goals
- Print from another app without exporting files or opening a vendor app.
- Get a new user from install to first print in under two minutes (target; depends on UX-1 and UX-2).
- Support several printers of different brands from one app.
- Stay fully offline.

### 1.4 Non-Goals
- Inkjet, laser, or color printing.
- Cloud printing, accounts, analytics, or telemetry.
- Network (Wi-Fi/Ethernet) printers, which would require the `INTERNET` permission.
- Google Play distribution (see decision D-6).
- iOS or desktop versions.

### 1.5 Supported Media
1. **Continuous rolls** up to `8.5"`, `A4`, `110 mm`, `80 mm`, `57 mm`, and `53 mm`.
2. **Fan-fold sheets:** `8.5" × 11"`, `A4`, and `4" × 6"` labels.
3. **Die-cut and black-mark labels:** `4" × 6"`, `4" × 4"`, `3" × 2"`, `2" × 1"`, and custom sizes.

Actual sizes and sensors depend on each printer's reported capabilities.

---

## 2. User Experience

### 2.1 Principles
- **Print driver first:** printing from other apps is the primary path; setup exists to enable it.
- **Easy by default, powerful on demand:** Easy Mode uses everyday words and hides technical settings; Advanced Mode keeps every control.
- **One clear next step:** the **Print** button stays on screen and says what it will do, or what is missing.
- **Teach the real word:** help explains in plain language first, then names the proper term and what it means.
- **Self-documenting:** every control explains what it does. Advanced help adds when to change it and an example.

### 2.2 Setup & Printer Management

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **UX-1** | **Easy / Advanced Mode.** A persisted toggle, defaulting to Easy, that hides wire and transport settings. | **Shipped**. Four tabs in Easy Mode; Advanced adds **Driver**. Switch from the top-bar `?` menu. |
| **UX-2** | **Guided setup.** A checklist for permissions (in plain language), enabling the print driver with a live on/off indicator, and adding a printer. | **Partial** (T-11). Permission prompt and a link to Android print settings exist; the checklist and live indicator do not. |
| **UX-3** | **Add printers** by Bluetooth/BLE scan, USB, or vendor-neutral Quick-Add templates, with defaults applied from the detected protocol family. | **Shipped** |
| **UX-4** | **Save several printers and switch** between them from the top bar on any tab. | **Shipped** |
| **UX-5** | **Remove a printer** with a confirmation prompt, reassigning the active printer. | **Shipped** |
| **UX-6** | **Test print:** 1.2" banner strip, label, and fan-fold calibration prints. | **Shipped** in the Printer tab; not yet offered during setup (T-11). |
| **UX-7** | **Uncluttered tabs.** Print always visible, less-used options folded away, no duplicate controls, two columns on wide screens. | **Shipped** |

**Acceptance: UX-7.** On a phone and a tablet, **Print** is visible on Banner, Pictures, and Labels without scrolling. No control appears twice on a screen. The highlighted size is always the size that prints.

**Acceptance: UX-1.** On a fresh install no hex codes, UUIDs, byte timings, or bit order are visible; switching to Advanced reveals them; the choice survives restart; switching modes never changes saved printer values. Existing users keep their saved settings.

**Acceptance: UX-2.** Each step shows done or not done and updates on return from Android settings. The checklist can be skipped and reopened. A printer can be tested from the last step.

**Acceptance: UX-5.** Cancel leaves the printer untouched. Confirm removes it from the app and from Android's print dialog on the next discovery.

### 2.3 Contextual Help

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **HELP-1** | A tap-to-expand `?` on each control: a plain explanation in Easy Mode, plus when-to-use guidance and an example in Advanced Mode, from the brand-free catalogs. | **Shipped** |
| **HELP-2** | Top-bar guide to what is on each screen, with one-tap jumps, plus system Print and Share. | **Shipped** |
| **HELP-3** | Persisted **Show tips** toggle (default on). | **Shipped** |
| **HELP-4** | **Words to know.** Plain help names and defines the proper terms it uses, and a **Printing words, explained** list collects them. Copy is held to about an 8th-grade reading level by a test. | **Shipped** |

**Required coverage**

| App area | Controls that must have help |
| :--- | :--- |
| **Banner** | Print mode (`Banner` / `Note / Scroll`), shared-text default, `1-Bit Preview`, `Mirror`, `Invert`, Note size (`8–48 pt`), alignment, line spacing, Mega-Banner strips, letter styles, fonts, borders, length |
| **Pictures** | Media mode, sheet/label sizes and sensors, Quick Toggles, Crop presets, `Crisp Barcode Mode`, Fit mode, Content Scale, Page Range, Reverse Order, Auto-Rotate, Mega-Banner, Seamless PDF stitch, length, Copies, tone controls |
| **Labels** | Templates, label size, Wi-Fi security, border, copies |
| **Icons & stickers** | Bookends with mirror, label badge, stickers (`X`/`Y`/size/rotation), Icon Add-Ons |
| **Printer / Driver** | Saved printers, templates, discovery, print driver link, banner length from the Print dialog, custom presets, roll width, alignment/offset/post-feed, fan-fold trim, darkness, dither, block mode, cooldown, pacing, tear-off feed, calibration, recent jobs, diagnostic log |

**Hardware settings help** must give the trigger and an example:

| Control | What help must convey |
| :--- | :--- |
| **Protocol Family** | The printer's wire language; switch if output is blank or gibberish. |
| **DPI & Printhead Width** | `72–600 DPI`, `64–4096 px`; for example `203 / 384` (57–58 mm), `203 / 576` (80 mm), `300 / 2352` (8.5"). |
| **Bit Order** | Use `LSB First` if 8-pixel columns look mirrored or scrambled. |
| **Transport Mode** | `Auto` tries Classic SPP, then BLE; `USB_OTG` is chosen explicitly. |
| **BLE Characteristic Hint** | Leave blank for defaults; enter a prefix if the printer connects but receives nothing. |
| **Block Mode & Pacing** | Use `Chunked 255` and more delay if long prints drop lines or stall. |
| **Drain Hold** | `0–180 s` floor, auto-scaled to `600 s`; early exit, **Finish Now**, and **Keep Bluetooth Connected** (`1–15 min`). |
| **Auto-Cut & Sensor Mode** | Gap, black mark, and continuous media; partial, full, and feed-and-cut. |
| **Cooldown** | Pause `2–15 s` every `1–10 ft` for dense prints. |
| **Status & Raw Hex** | Battery, paper, cover, and heat flags, plus raw bytes for support requests. |

---

## 3. Printing From Other Apps (Primary)

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **PRINT-1** | Publish all saved and detected Bluetooth/USB printers to Android's Print dialog, each with its own DPI and paper sizes. | **Shipped** |
| **PRINT-2** | Default to `STD_LETTER` (`8.5" × 11"`), alongside `STD_PHOTO_4X6`, `STD_SQUARE`, banner, roll, fan-fold, label, and custom sizes, so Google Photos does not pre-slice images. A picked banner length keeps the page's proportions by default and says so; a setting or one tap uses the exact length instead (one-page jobs). | **Shipped** |
| **PRINT-3** | Stage the PDF safely, then open the app, with a tap-to-open notification when Android blocks the launch. | **Shipped** |
| **PRINT-4** | Show a **focused preview sheet** with only preview, paper, crop, scale, length, darkness, and **Print**. | **Partial** (T-13). Opens the Pictures tab with the job loaded. |
| **PRINT-5** | **Job isolation.** Each Android print job keeps its own progress, completion, and cancellation. | **Partial** (T-3). See 6.2. |
| **PRINT-6** | Accept `image/*`, `application/pdf`, and `text/plain` from the Share sheet uncropped, plus PDFs via **Open with**. Only `content://` links served by other apps are opened. Shared text opens in the remembered Banner or Note / Scroll mode. | **Shipped** |
| **PRINT-7** | Keep staged and shared files in the bounded `PrintMediaCache` (12 files / 64 MB) for repeat prints and tweaks. | **Shipped** |

**Acceptance: PRINT-1–3.** From Chrome, Gmail, and Google Photos: the saved printer is listed, the image or page arrives whole, and the job is reachable by notification if the app does not open itself.

**Acceptance: PRINT-5.** With job A printing and job B queued, A's progress never appears on B, A is not cancelled by B, and cancelling either from Android's print queue stops only that job.

---

## 4. In-App Tools (Secondary)

### 4.1 Banners & Notes

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **BAN-1** | Rotated text banners with fonts, borders, and clean `Solid`, `Hollow Outline`, and `Double Outline` styles (no internal glyph seams); auto or fixed length to `32 ft`. | **Shipped** |
| **BAN-2** | **Note / Scroll Mode:** upright wrapped text with hanging bullets, adjustable size, alignment, and spacing. | **Shipped** |
| **BAN-3** | Image and PDF banners with auto-rotation, seamless multi-page stitching, scaling (`25–150%`), and length `0.25–32 ft`. | **Shipped** |
| **BAN-4** | **Mega-Banner tiling** up to `4×` strips for text, images, and PDFs. | **Shipped**. A message too long for `32 ft` is shrunk to fit instead of losing its ends. |
| **BAN-5** | **Optional cut marks** and registration ticks, with a toggle, for all Mega-Banners. | **Partial** (T-15). Text strips always get small seam ticks every 6"; images and PDFs get none; no toggle. |
| **BAN-6** | Smart icon slots (left/right bookends with mirror, label badge) and freeform stickers on text, label, image, and PDF output, accepting sanitized SVG and PNG. | **Shipped** |

### 4.2 Sheets & Labels

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **LAB-1** | Fan-fold printing with black mark or plain padding, `±10 mm` trim, page ranges, and reverse order. | **Shipped** |
| **LAB-2** | Built-in label sizes plus saved custom presets (size, sensor, alignment, offset, darkness). | **Shipped** |
| **LAB-3** | Crop presets (`Auto Smart`, full, halves, `Manual Box`), 90° rotation, `Crisp Barcode Mode`, alignment, and `±15 mm` nudge. | **Shipped** |
| **LAB-4** | **Quick Label Maker** at native printer DPI: QR, Wi-Fi QR, Code-128, Storage Bin, Address. | **Shipped** |

### 4.3 Preview, Icons & History

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **TONE-1** | Live 1-bit preview (`Floyd-Steinberg`, `Atkinson`, `Threshold`) with Auto Contrast, Remove Background (`0–50%`), Brightness (`-80..+80`), Contrast (`0.5–2.5×`), Threshold (`40..220`), Invert, and Mirror. | **Shipped** |
| **ICON-1** | Local SVG/PNG picker and external icon plugins with Obtainium install links. Core never fetches from the network. See the [Icon Plugin Spec](docs/plugins/ICON_PLUGIN_SPEC.md). | **Shipped** |
| **ICON-2** | Pass plugins only privacy-filtered context: never Wi-Fi passwords, personal addresses, or camera filenames. | **Shipped** |
| **HIST-1** | Keep the last 10 jobs locally for one-tap reprinting. | **Shipped** |
| **HIST-2** | A reprint reproduces the original output, including crop, tiling, tone, length, and icons. | **Partial** (T-4). Images/PDFs restore only file, media mode, profile, and copies; text and labels lose icons. |
| **HIST-3** | A reprint whose source file is gone explains that and offers to choose the file again. | **Planned** (T-4) |

---

## 5. Printing Engine & Connections

Details belong in the specs: [protocols](docs/README.md#protocol-specs), [transports](docs/README.md#transport-specs), [devices](docs/README.md#device-definitions).

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **ENG-1** | Three protocol families behind `ThermalProtocolDriver`: `1F 11 + GS v 0`, ESC/POS raster, and BLE `51 78`, with per-printer overrides. | **Shipped** |
| **ENG-2** | Bluetooth Classic SPP, BLE GATT, and USB-C OTG. | **Shipped** (USB not hardware-verified; see section 7) |
| **ENG-3** | Bluetooth flow control, completion probes, length-scaled drain with **Finish Now**, and optional persistent sessions. | **Shipped** |
| **ENG-4** | **Survive leaving the app.** Printing continues with the screen off, after switching apps, and after closing the app's screen, for the full job. | **Shipped**. Checked with a simulated Bluetooth printer; not yet confirmed on real hardware. Force-stopping the app still ends the print. |
| **ENG-5** | Live progress notification with **Cancel**. | **Shipped** |
| **ENG-6** | **Job queue.** One job prints at a time; later jobs wait visibly instead of being ignored. | **Planned** (T-3). One job runs at a time today and an extra in-app print request is ignored. |
| **ENG-7** | Hardware status on request: battery, paper, cover, heat, and raw hex where supported. | **Shipped** |
| **ENG-8** | Check status **before** a print and warn on paper-out, cover-open, or overheat, without blocking printers that do not reply. | **Planned** (T-16) |
| **ENG-9** | Optional cooldown pauses. | **Shipped** for banners, counted across strips and copies. Sheets and labels print without pauses, and the help says so. |

---

## 6. Behaviour When Things Go Wrong

### 6.1 Failures

| Situation | Required behaviour | Status |
| :--- | :--- | :--- |
| Bluetooth off, permission denied, or no printer linked | Do not start; say what to fix and offer a way there. | **Shipped**: **Print** says what is wrong, with a button for each: allow Bluetooth, turn Bluetooth on (Android's own question), or choose a printer |
| Connection drops mid-job | Stop, mark the Android job failed, say so, and keep the file for retry. Never resume silently mid-image. | **Shipped** |
| Stale persistent session | Reconnect once, only if no bytes were sent. | **Shipped** |
| Paper out, cover open, or overheat mid-job | Report it if the printer does; otherwise state only that data was sent. | **Planned** (T-16) |
| Printer never confirms completion | Wait out the calculated drain, then finish. | **Shipped** |
| Unreadable image or PDF | Show an error; do not feed paper. | **Shipped** |

### 6.2 Known Job-Handling Defects
1. A second system print job cancels the first job's Android record, and then receives the first job's progress updates.
2. Cancelling from Android's print queue clears the staged job but does not stop a print already streaming.

Both are tracked in T-3.

---

## 7. Hardware Verification

"Verified" means a person printed on the real device and reported success. Passing unit tests is not hardware verification.

| Printer | Bluetooth | USB-C OTG | Notes |
| :--- | :--- | :--- | :--- |
| **Phomemo** (model not recorded) | **Works** (owner, 2026-12-23) | Not reported | Exact model and link type (Classic or BLE) to be recorded (T-1) |
| **Core Innovations** (model not recorded) | **Works** (owner, 2026-12-23) | Not applicable per device spec | Exact model/revision and link type to be recorded (T-1) |
| Generic ESC/POS 58 mm, 80 mm, 4" | Not reported | Not reported | Implemented from the protocol spec |
| MX / GB / GT pocket BLE | Not reported | Not applicable per device spec | Implemented from the protocol spec |

The owner also reports that Android integration works well on their Android tablet.

---

## 8. Non-Functional Requirements

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **NFR-1** | **Memory:** stream output in `256`-row bands, with peak band bitmaps under `4 MB` for a 32 ft wide banner. | **Shipped**; no automated memory test (T-22) |
| **NFR-2** | **Offline:** no `INTERNET` permission. CI fails if it appears. | **Shipped** |
| **NFR-3** | **Sensitive data:** Wi-Fi passwords are not written to history, and history is excluded from Android backup and device transfer. | **Shipped**. Passwords stored by v2.6.0 and earlier are erased when the app opens. Other history text, including addresses, stays unencrypted in app-private storage. |
| **NFR-4** | **Android support:** `minSdk 26`, `targetSdk 34`, with Android 12+ Bluetooth and Android 13+ notification permissions. | **Shipped**; raising `targetSdk` planned (T-20) |
| **NFR-5** | **Accessibility:** every control has a TalkBack label, targets are at least 48 dp, and the UI works at 200% font size. | **Planned** (T-21); not audited |
| **NFR-6** | **Language:** English only for now. UI strings are in code, not string resources. | **Shipped** |
| **NFR-7** | **Neutral branding:** no vendor names in templates, protocol labels, or help. | **Shipped**; enforced by tests |
| **NFR-8** | **Updates:** releases share one signing key and upgrade in place, keeping saved printers. A release without signing secrets must fail. | **Shipped**. The release workflow fails if the signing secrets are missing. |

### Data Retention

| Data | Kept where | Until |
| :--- | :--- | :--- |
| Printer profiles, settings, custom presets | App-private preferences | Removed by the user or app uninstalled |
| Print history | App-private preferences | Last 10 jobs, or cleared by the user |
| Staged and shared files | App cache | Pruned at 12 files / 64 MB, or cache cleared |
| Diagnostic log | Memory, last 120 lines | App closes |

---

## 9. Quality Gates

- **Tier 1: active in CI.** JVM unit tests, including Robolectric tests that check real pixels, saved settings, the ViewModel, sharing into the app, and Compose screens; a coverage report and screen pictures attached to each run; `lintDebug`, debug and release builds, and an APK check for no `INTERNET` permission and the required print, share, and plugin entries. Releases run unit tests, `apksigner verify`, and the permission check.
- **Tier 2: planned (T-22).** Fake Bluetooth/USB transports, the system print service and its job bridge, PDF rendering, icon import, and renderer memory.
- **Tier 3: planned (T-22).** Emulator tests for setup, add/switch/remove, and Share.
- **Hardware check.** Before a release that changes protocols, transports, or rendering, print on at least one affected real printer, or state in the release notes that this was not done.

A requirement becomes **Shipped** only when its acceptance criteria are met, tests cover the testable parts, and help text and docs match.

---

## 10. Decisions

**Proposed** decisions are working defaults the owner has not explicitly confirmed. Ask before doing work that would be costly to reverse.

| ID | Decision | State |
| :--- | :--- | :--- |
| **D-1** | Claude and Antigravity both maintain this repository, sharing `AGENTS.md` and `TODO.md`. | Confirmed 2026-12-23 |
| **D-2** | The owner is the primary user; public support is best effort. | Proposed |
| **D-3** | Easy Mode and plain-language help for early teens are wanted. | Confirmed 2026-12-23 (guided setup, T-11, still Proposed) |
| **D-4** | Mega-Banner limit is `4×` everywhere, with a cut-mark toggle. | Proposed |
| **D-5** | One job at a time with a visible queue, rather than printing to several printers at once. | Proposed |
| **D-6** | Distribute through GitHub Releases and Obtainium only. | Proposed |
| **D-7** | Do not store Wi-Fi passwords in history; ask again on reprint. | Confirmed 2026-12-23 |
| **D-8** | Version numbers follow the release rules in `AGENTS.md`: group changes, fixes raise the last number, and only the owner starts a release. | Proposed |
