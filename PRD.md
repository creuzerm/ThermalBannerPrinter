# Product Requirements Document (PRD) — Thermal Banner Printer

**Baseline:** `main` after v2.6.2 (commit `9abd096`), reviewed 2026-12-24 against the code. Outstanding work lives in [TODO.md](TODO.md); hardware, protocol, and transport details live in the [Driver Specs Index](docs/README.md).

**How to read this document.** Every requirement has a stable ID and a status. IDs are never reused or renumbered.

| Status | Meaning |
| :--- | :--- |
| **Shipped** | In the code on `main`, with no known gap against its acceptance criteria. It does not say how it was checked: see [Appendix A](#appendix-a-acceptance-and-evidence) for tests and [Hardware Verification](#7-hardware-verification) for real printers. |
| **Partial** | Works, but part of the requirement is missing or wrong. The gap is stated and linked to a `TODO.md` item. |
| **Planned** | Wanted, not built. Must not be described as existing in the README, help text, or release notes. |

**Keeping it true.** Change this document in the same pull request as the behaviour: add or edit the requirement, set its status, and update its line in Appendix A. A feature with no requirement here is not finished.

**Contents:** [1 Overview](#1-overview) · [2 User Experience](#2-user-experience) · [3 Printing From Other Apps](#3-printing-from-other-apps-primary) · [4 In-App Tools](#4-in-app-tools-secondary) · [5 Engine](#5-printing-engine--connections) · [6 Failures](#6-behaviour-when-things-go-wrong) · [7 Hardware](#7-hardware-verification) · [8 Non-Functional](#8-non-functional-requirements) · [9 Quality Gates](#9-quality-gates) · [10 Decisions](#10-decisions) · [11 Priorities](#11-priorities) · [12 Risks](#12-risks--dependencies) · [Appendix A](#appendix-a-acceptance-and-evidence)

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

**How we will know.** The app has no telemetry, so these are checked by hand before a minor or major release. Targets are proposed (D-9).

| Measure | Target |
| :--- | :--- |
| Fresh install to first test print, by someone new to the app | Under 2 minutes |
| Print a photo from Google Photos | Whole image on paper, no strips, no settings changed |
| Longest banner a printer supports | Finishes with the screen off and no missing lines |
| Update from the previous release | Saved printers and settings still there |

**Main journeys**
1. *First print:* install, allow Bluetooth, find the printer, do a test print (UX-2, UX-3, UX-6).
2. *Print from another app:* choose the printer in Android's Print dialog, check the preview, tap **Print** (PRINT-1 to PRINT-4, PRINT-8).
3. *Make a banner:* type words, choose a look, print one or more strips (BAN-1, BAN-4, BAN-7).
4. *Shipping label:* share a carrier PDF, crop to the label, print with sharp barcodes (PRINT-6, LAB-3).
5. *Print it again:* tap a recent job and get the same result (HIST-1, HIST-2).

### 1.4 Non-Goals
- Inkjet, laser, or color printing.
- Cloud printing, accounts, analytics, or telemetry.
- Network (Wi-Fi/Ethernet) printers, which would require the `INTERNET` permission.
- Google Play distribution (see decision D-6).
- iOS or desktop versions.
- Sharing several files at once. One file or one piece of text per share.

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
| **UX-3** | **Add printers** by Bluetooth/BLE scan, USB, or vendor-neutral Quick-Add templates, with defaults applied from the detected protocol family. Only real printers are marked as likely printers. | **Partial** (T-32). Adding works. Bluetooth names now match only whole words or model codes, so "Soundcore" or "Starlink" no longer count. Any USB device using a common chip maker's ID still counts. |
| **UX-4** | **Save several printers and switch** between them from the top bar on any tab. | **Shipped** |
| **UX-5** | **Remove a printer** with a confirmation prompt, reassigning the active printer. | **Shipped** |
| **UX-6** | **Test print:** 1.2" banner strip, label, and fan-fold calibration prints. | **Shipped** in the Printer tab; not yet offered during setup (T-11). |
| **UX-7** | **Uncluttered tabs.** Print always visible, less-used options folded away, no duplicate controls, two columns on wide screens. | **Shipped** |
| **UX-8** | **First printer offered.** When no printer is saved, offer the first likely Bluetooth or USB printer with **Use this printer** and **Not now**; nothing is saved until the user chooses (D-10). | **Shipped** (2026-12-25). Other USB devices can still be offered (T-32). |
| **UX-9** | **Nicknames.** Rename a printer; the new name shows in the app and in Android's Print dialog. | **Shipped** |
| **UX-10** | **USB printers survive replugging.** A saved USB printer is found again by its vendor and product ID, and Android's USB permission is requested when needed. | **Shipped**. Two identical USB printers cannot be told apart. |
| **UX-11** | **Diagnostic log.** The last 120 events, with a clear button, for support requests. | **Shipped** (Advanced Mode). |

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
| **PRINT-2** | Default to `STD_LETTER` (`8.5" × 11"`), alongside `STD_PHOTO_4X6`, `STD_SQUARE`, banner, roll, fan-fold, label, and custom sizes, so Google Photos does not pre-slice images. A picked banner length keeps the page's proportions by default and says so; a setting or one tap uses the exact length instead (one-page jobs). A one-page banner starts trimmed to its ink so it fills the roll; **All of it** prints the whole page. | **Shipped** |
| **PRINT-3** | Stage the PDF safely, then open the app, with a tap-to-open notification when Android blocks the launch. | **Shipped** |
| **PRINT-4** | Show a **focused preview sheet** with only preview, paper, crop, scale, length, darkness, and **Print**. | **Partial** (T-13). Opens the Pictures tab with the job loaded. |
| **PRINT-5** | **Job isolation.** Each Android print job keeps its own progress, completion, and cancellation. | **Partial** (T-3). See 6.2. |
| **PRINT-6** | Accept `image/*`, `application/pdf`, and `text/plain` from the Share sheet uncropped, plus PDFs via **Open with**. Only `content://` links served by other apps are opened. Shared text opens in the remembered Banner or Note / Scroll mode. | **Shipped** |
| **PRINT-7** | Keep staged and shared files in the bounded `PrintMediaCache` (12 files / 64 MB) for repeat prints and tweaks. | **Shipped** |
| **PRINT-8** | **Waiting-job card.** A job from Android's Print dialog shows its name, printer, and copies on the Pictures tab, and can be refused there, which also ends it in Android. | **Shipped** |
| **PRINT-9** | **Size limit.** Copies at most 256 MB of a shared file into the app; a bigger file is read from its original link instead of filling storage. | **Shipped** |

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
| **BAN-6** | Smart icon slots (left/right bookends with mirror, label badge) and freeform stickers on text banners, notes, labels, and image and PDF banners, accepting sanitized SVG and PNG. Notes use the bookends as top and bottom icons. | **Shipped**. Pictures and PDFs printed as sheets or labels do not take stickers. |
| **BAN-7** | **Print one strip** of a Mega-Banner, for example to replace a damaged one, or all strips in order. | **Shipped** |

### 4.2 Sheets & Labels

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **LAB-1** | Fan-fold printing with black mark or plain padding, `±10 mm` trim, page ranges, and reverse order. | **Shipped** |
| **LAB-2** | Built-in label sizes plus saved custom presets (size, sensor, alignment, offset, darkness). | **Shipped** |
| **LAB-3** | Crop presets (`Auto Smart`, full, halves, `Manual Box`), 90° rotation, `Crisp Barcode Mode`, alignment, and `±15 mm` nudge. | **Shipped** |
| **LAB-4** | **Quick Label Maker** at native printer DPI: QR, Wi-Fi QR, Code-128, Storage Bin, Address. | **Shipped** |
| **LAB-5** | **Copies:** `1–50` of any picture, PDF, or label. Multi-strip banners print a full set before starting the next. | **Shipped**. Text banners and notes have no copies control. |
| **LAB-6** | **Fit Inside or Fill & Crop** for sheets and labels, with content scale `25–150%`. | **Shipped** |

### 4.3 Preview, Icons & History

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **TONE-1** | Live 1-bit preview (`Floyd-Steinberg`, `Atkinson`, `Threshold`) with Auto Contrast, Remove Background (`0–50%`), Brightness (`-80..+80`), Contrast (`0.5–2.5×`), Threshold (`40..220`), Invert, and Mirror. | **Shipped** |
| **TONE-2** | **Page preview:** step through the pages of a multi-page PDF before printing sheets or labels. | **Shipped** |
| **ICON-1** | Local SVG/PNG picker and external icon plugins with Obtainium install links. Core never fetches from the network. See the [Icon Plugin Spec](docs/plugins/ICON_PLUGIN_SPEC.md). | **Shipped** |
| **ICON-2** | Pass plugins only privacy-filtered context: never Wi-Fi passwords, personal addresses, or camera filenames. | **Shipped** (2026-12-25, T-34). Label Wi-Fi and address fields and camera filenames are held back. Banner and note text is cut to at most 8 words and 80 characters from its first line, leaves out words holding a digit, `@` or a link, and stops at words such as "password", "PIN" or "Wi-Fi". |
| **ICON-3** | **Icon looks:** solid, outline, or white-on-black, with size and flip; stickers also move and turn. | **Shipped** |
| **ICON-4** | **Import limits:** icons up to 4 MB, SVGs up to 512 KB, stripped of scripts and remote links. A failure is explained in plain words. | **Shipped** |
| **HIST-1** | Keep the last 10 jobs locally for one-tap reprinting. | **Partial** (T-19). Also lists prints that never started. |
| **HIST-2** | A reprint reproduces the original output, including crop, tiling, tone, length, and icons. | **Partial** (T-4). Images/PDFs restore only file, media mode, profile, and copies. Crop, strips, tone, length, and custom label size come from whatever is on screen at that moment, so a reprint can come out in the wrong size. Text and labels lose icons, and text loses its mirror and invert settings. |
| **HIST-3** | A reprint whose source file is gone explains that and offers to choose the file again. | **Planned** (T-4) |

---

## 5. Printing Engine & Connections

Details belong in the specs: [protocols](docs/README.md#protocol-specs), [transports](docs/README.md#transport-specs), [devices](docs/README.md#device-definitions).

| ID | Requirement | Status |
| :--- | :--- | :--- |
| **ENG-1** | Three protocol families behind `ThermalProtocolDriver`: `1F 11 + GS v 0`, ESC/POS raster, and BLE `51 78`, with per-printer overrides. | **Shipped** |
| **ENG-2** | Bluetooth Classic SPP, BLE GATT, and USB-C OTG. | **Shipped** (USB not hardware-verified; see section 7) |
| **ENG-3** | Bluetooth flow control, completion probes, length-scaled drain that allows for the printer's measured speed, with **Finish Now**, and optional persistent sessions. | **Shipped** |
| **ENG-4** | **Survive leaving the app.** Printing continues with the screen off, after switching apps, and after closing the app's screen, for the full job. | **Shipped**. Checked with a simulated Bluetooth printer; not yet confirmed on real hardware. Force-stopping the app still ends the print. |
| **ENG-5** | Live progress notification with **Cancel**. | **Shipped** |
| **ENG-6** | **Job queue.** One job prints at a time; later jobs wait visibly instead of being ignored. | **Planned** (T-3). One job runs at a time today and an extra in-app print request is ignored. |
| **ENG-7** | Hardware status on request: battery, paper, cover, heat, and raw hex where supported. | **Shipped** |
| **ENG-8** | Check status **before** a print and warn on paper-out, cover-open, or overheat, without blocking printers that do not reply. | **Planned** (T-16) |
| **ENG-9** | Optional cooldown pauses. | **Shipped** for banners, counted across strips and copies. Sheets and labels print without pauses, and the help says so. |
| **ENG-10** | **Feed paper** on request, without printing. | **Shipped** |
| **ENG-11** | **Cutter and tear-off:** no cut, partial, full, or feed-and-cut where the printer has a cutter, plus an adjustable feed after banners and labels. | **Shipped**; no cutter tested on real hardware |
| **ENG-12** | **Per-printer print settings:** darkness, dither, roll width, sensor, alignment, block mode, and pacing are saved with each printer. | **Shipped** |
| **ENG-13** | **Kept-open connections are visible** and can be ended with **Disconnect**. | **Shipped** |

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

Both are tracked in T-3. A third defect, where printing a *different* picture or PDF marked a waiting job as printed, was fixed on 2026-12-25 (T-31): a print is linked to a waiting job only when it prints that job's own file.

---

## 7. Hardware Verification

"Verified" means a person printed on the real device and reported success. Passing unit tests is not hardware verification.

| Printer | Bluetooth | USB-C OTG | Notes |
| :--- | :--- | :--- | :--- |
| **Phomemo** (one model, exact number unconfirmed) | **Works** (owner, 2026-12-23) | Not reported | The owner recalls it as about "835M" (2026-12-24). Read the number from the printer's label, and record the link type, Classic or BLE (T-1) |
| **Core Innovations** (a couple of models) | **Works** (owner, 2026-12-23) | Not applicable per device spec | Which models or revisions, and the link type of each, to be recorded (T-1) |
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
| **NFR-9** | **Nothing lost when Android closes the app:** unfinished text, the chosen picture, and a waiting Android job survive the app being closed in the background. | **Planned** (T-37). All three are held only in memory. A running print is protected by ENG-4. |
| **NFR-10** | **Saved data is resilient:** one unreadable entry never costs the user the rest. | **Shipped**. A damaged saved printer or custom size is skipped and the rest load. |
| **NFR-11** | **Published releases never change:** the release workflow refuses a version that already exists. | **Shipped**. `release.yml` stops when a release with that tag exists, unless the person running it ticks **Replace existing**. |

### Data Retention

| Data | Kept where | Until |
| :--- | :--- | :--- |
| Printer profiles, settings, custom presets | App-private preferences | Removed by the user or app uninstalled |
| Print history | App-private preferences | Last 10 jobs, or cleared by the user |
| Staged and shared files | App cache | Pruned at 12 files / 64 MB, or cache cleared |
| Imported icons | App-private files | App data cleared or app uninstalled; never pruned |
| Diagnostic log | Memory, last 120 lines | App closes |

Android's own backup includes everything app-private here except print history and the cache.

---

## 9. Quality Gates

- **Tier 1: active in CI.** JVM unit tests, including Robolectric tests that check real pixels, saved settings, the ViewModel, sharing into the app, and Compose screens; a coverage report and screen pictures attached to each run; `lintDebug`, debug and release builds, and an APK check for no `INTERNET` permission and the required print, share, and plugin entries. Releases run unit tests, `apksigner verify`, and the permission check.
- **Tier 2: planned (T-22).** Fake Bluetooth/USB transports, the system print service and its job bridge, PDF rendering, icon import, and renderer memory.
- **Tier 3: planned (T-22).** Emulator tests for setup, add/switch/remove, and Share.
- **Hardware check.** Before a release that changes protocols, transports, or rendering, print on at least one affected real printer, or state in the release notes that this was not done.

**Definition of done** for new work: acceptance criteria met, tests for the parts that can be tested, help text and docs matching, and this document updated. Older **Shipped** requirements that lack tests are marked "none" in Appendix A and tracked in T-22.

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
| **D-9** | Use the hand-checked success measures in section 1.3 and the priorities in section 11. | Proposed |
| **D-10** | Ask before saving the first printer found, instead of saving it silently (UX-8). | Decided 2026-12-25 by the owner; shipped |

---

## 11. Priorities

Proposed order for everything not yet Shipped (D-9). **Must** means it can print the wrong thing, lose data, or expose something private.

| Priority | Requirements | Why |
| :--- | :--- | :--- |
| **Must** | PRINT-5, HIST-2, ICON-2, UX-3, UX-8, NFR-10, NFR-11 | Wrong results, lost printers, privacy, or altered releases |
| **Should** | UX-2, PRINT-4, HIST-1, HIST-3, ENG-6, NFR-5, NFR-9, Bluetooth-off button (6.1) | The main journeys work, but with avoidable confusion |
| **Could** | BAN-4, BAN-5, ENG-8, BLE hint control (2.3) | Useful additions with a workaround today |

---

## 12. Risks & Dependencies

| Risk or dependency | Effect | Response |
| :--- | :--- | :--- |
| Google's developer verification for sideloaded apps, rolling out from 2026 | Installs or updates could be blocked on certified devices | Follow Google's guidance; revisit D-6 |
| Loss of the signing key | No existing install could ever be updated | Keep an offline backup outside the repository |
| Printers that never confirm or report status | Completion and faults cannot be known for certain | Calculated wait (ENG-3); never claim more than was sent |
| Protocols worked out from observation, not vendor documents | A new model may print blank or garbled | Per-printer overrides (ENG-1), specs in `docs/`, support template |
| Few real printers available to test | Many claims rest on simulated tests | Section 7 records what was really printed |
| Android changes to printing, background work, or Bluetooth | Primary path could break after a system update | Staged toolchain updates (T-20) and a device check |
| Several AI agents changing the code at once | Undocumented features and conflicting edits | `TODO.md` claims, this document updated in each pull request, protected `main` (T-39) |

---

## Appendix A: Acceptance and Evidence

"Checked by" names the automated test class; "none" means the claim rests on reading the code. A test here never means it was tried on a real printer.

| ID | Done when | Checked by |
| :--- | :--- | :--- |
| **UX-1** | Fresh install shows no hex codes, UUIDs, byte timings, or bit order. Advanced shows them. The choice survives restart and never changes a saved printer. | `EasyModeUiTest`, `PrinterPrefsPersistenceTest` |
| **UX-2** | Each step shows done or not done, updates on return from Android settings, can be skipped and reopened, and ends with a test print. | Not built |
| **UX-3** | A scanned, plugged-in, or template printer is saved with matching defaults. Headphones and other devices are not marked as printers. | `MainViewModelTest`, `MultiPrinterDriverTest`, `ReviewFollowUpsTest`, `TodoCleanupTest` (Bluetooth false matches; USB not tested) |
| **UX-4** | Switching from the top bar changes the printer used on every tab. | none |
| **UX-5** | Cancel changes nothing. Confirm removes the printer here and from the Print dialog on next discovery, and picks another active printer. | `EasyModeUiTest`, `MainViewModelTest` |
| **UX-6** | A test strip draws at every supported width. Label and fan-fold tests are offered in Advanced Mode. | `PictureAndIconOutputTest` |
| **UX-7** | **Print** is visible on Banner, Pictures, and Labels without scrolling, on phone and tablet. No control appears twice. The highlighted size is the size that prints. | `EasyModeUiTest`, `MultiPrinterDriverTest` |
| **UX-8** | With no saved printers, a paired or plugged-in printer is offered and is saved only after **Use this printer**; **Not now** hides that printer until the app is reopened. | `TodoCleanupTest` (which printer is offered) |
| **UX-9** | A new name shows in the top bar and the Print dialog, and survives restart. | none |
| **UX-10** | Unplug and replug: the saved printer still prints, asking for permission only if Android needs it. | none |
| **UX-11** | A failed print leaves a readable reason in the log. **Clear** empties it. | none |
| **HELP-1** | Every help topic has plain and detailed copy with no brand names. | `FeatureHelpCatalogTddTest`, `EasyModeAndPlainHelpTddTest` |
| **HELP-2** | The guide covers system Print and all five tabs. | `FeatureHelpCatalogTddTest` |
| **HELP-3** | Turning tips off hides them and survives restart. | `PrinterPrefsPersistenceTest` |
| **HELP-4** | Every listed word is taught beside a control. Copy stays near an 8th-grade level. | `EasyModeAndPlainHelpTddTest`, `EasyModeUiTest` |
| **PRINT-1** | Every saved printer is listed in Chrome, Gmail, and Google Photos with its own sizes. | `CiReliabilityAndPrintServiceTddTest` (sizes and IDs only) |
| **PRINT-2** | Letter is the only default size, and a Google Photos picture arrives whole. A one-page banner prints with no white margin around it. | `CiReliabilityAndPrintServiceTddTest`, `BannerAutoTrimTest` |
| **PRINT-3** | The job opens in the app, or can be reached from the notification if Android blocks the launch. | none |
| **PRINT-4** | Only the listed controls show for a job from another app. | Not built |
| **PRINT-5** | With A printing and B queued: A's progress never shows on B, B does not cancel A, cancelling either stops only that one, and printing another file never completes a waiting job. | `TodoCleanupTest` (printing another file) |
| **PRINT-6** | Shared text, pictures, and PDFs open on the right tab. `file://` links and links to this app's own storage are refused with a message. | `ShareIntoAppTest`, `IncomingUriPolicyTest`, `MainViewModelTest` |
| **PRINT-7** | A second print of a staged file works. Old files are removed at the limits, never the one in use. | `CiReliabilityAndPrintServiceTddTest` |
| **PRINT-8** | Refusing a waiting job removes the card and ends the job in Android. | none |
| **PRINT-9** | Copying stops at the limit and leaves no partial file. | `ReviewFollowUpsTest` |
| **BAN-1** | Text looks the same at any band size, and a fixed length is honoured. | `RenderedOutputTest`, `MediaSizingAndBridgeTddTest` |
| **BAN-2** | Long lines wrap inside the roll, and bullets keep their indent. | `TextNoteModeTddTest`, `RenderedOutputTest` |
| **BAN-3** | Wide pictures turn along the roll. Length and scale stay in range. | `PictureAndIconOutputTest`, `MediaSizingAndBridgeTddTest` |
| **BAN-4** | Strips join into one image with nothing missing or repeated. | `PictureAndIconOutputTest`, `MediaSizingAndBridgeTddTest` |
| **BAN-5** | Marks appear on every kind of Mega-Banner when on, and on none when off. | Not built as specified |
| **BAN-6** | Icons draw from SVG and PNG and stay inside the printable area. | `PictureAndIconOutputTest`, `IconPluginAndLayoutTddTest` |
| **BAN-7** | Choosing strip 2 prints only strip 2. | `MediaSizingAndBridgeTddTest` |
| **LAB-1** | Each PDF page prints on its own sheet, in the chosen range and order. | `M832ProtocolTest` (range and framing); PDF rendering none |
| **LAB-2** | A custom size is saved, offered in the app and the Print dialog, and can be deleted. Created in Advanced Mode. | `MainViewModelTest`, `M832ProtocolTest` |
| **LAB-3** | Only the chosen area prints. Barcodes print as pure black and white. | `PictureAndIconOutputTest`, `M832ProtocolTest` |
| **LAB-4** | Printed codes scan, and every template draws on every size. | `RenderedOutputTest` |
| **LAB-5** | Three copies of two strips print 1, 2, 1, 2, 1, 2. | `MediaSizingAndBridgeTddTest` |
| **LAB-6** | Fit shows everything; Fill leaves no gap; scale is applied to both. | `MediaSizingAndBridgeTddTest` |
| **TONE-1** | The preview is pure black and white and changes with each control. Auto Contrast twice equals once. | `ImageToneAndContrastTddTest`, `PictureAndIconOutputTest` |
| **TONE-2** | Arrows stop at the first and last page and respect the page range. | none |
| **ICON-1** | Installed plugins are found. The install link contains no personal data. | `IconPluginAndLayoutTddTest` (link only) |
| **ICON-2** | Wi-Fi and address fields never reach a plugin. Banner and note text goes only as a few words, with no digits, emails, links or words after "password" or "Wi-Fi". | `IconContextSeedingTddTest`, `IconPluginAndLayoutTddTest` |
| **ICON-3** | Each look prints differently and correctly. | `PictureAndIconOutputTest` |
| **ICON-4** | Oversized or unsafe SVGs are refused or cleaned, and a failed import says so plainly. | `IconPluginAndLayoutTddTest`, `MainViewModelTest` |
| **HIST-1** | The newest 10 jobs that really started survive restart and can be cleared. | `PrinterPrefsPersistenceTest`, `MainViewModelTest` |
| **HIST-2** | A reprint matches the original whatever is on screen at the time. | none |
| **HIST-3** | A missing file is explained, with a button to choose it again; no paper is fed. | Not built |
| **ENG-1** | Each family sends exact, documented bytes and the size it estimated. | `M832ProtocolTest`, `MultiPrinterDriverTest`, `TransportAndProfileTddTest` |
| **ENG-2** | The same job prints over each link the printer supports. `Auto` falls back from Classic to BLE. | `PrintSurvivesClosingAppTest` (Classic only) |
| **ENG-3** | Printing pauses and resumes when asked, never waits more than 15 s for a resume, and ends early when the printer confirms. It does not hang up early on a printer slower than its speed setting, or on one that confirms while the paper is still moving. | `BluetoothDrainAndFlowControlTddTest` |
| **ENG-4** | A print finishes after the app is closed, and reopening shows it. | `PrintSurvivesClosingAppTest`, `PrintForegroundServiceTest` |
| **ENG-5** | The notification updates, **Cancel** stops the print, and it always goes away at the end. | `PrintForegroundServiceTest`, `PrintSurvivesClosingAppTest` |
| **ENG-6** | A second job is listed as waiting and starts by itself. | Not built |
| **ENG-7** | Shows only what the printer reported; silence is not shown as "OK". | `EasyModeAndPlainHelpTddTest`, `M832ProtocolTest`, `MultiPrinterDriverTest` |
| **ENG-8** | Paper out or cover open warns before printing. A silent printer still prints. | Not built |
| **ENG-9** | A banner pauses at the chosen distance and carries on without a gap. | `M832ProtocolTest` |
| **ENG-10** | Paper moves and nothing is printed. | `PrintSurvivesClosingAppTest`, `CiReliabilityAndPrintServiceTddTest` |
| **ENG-11** | Each cut mode sends its documented command. | `MultiPrinterDriverTest`, `TransportAndProfileTddTest` |
| **ENG-12** | Changing one printer's settings leaves the others alone and survives restart. | `PrinterPrefsPersistenceTest`, `MultiPrinterDriverTest` |
| **ENG-13** | An open link is listed, ends on **Disconnect**, and ends by itself when idle. | none |
| **NFR-1** | A 32 ft banner prints with band bitmaps under 4 MB. | none |
| **NFR-2** | The built APK has no `INTERNET` permission. | `AppManifestContractTest`, CI and release APK checks |
| **NFR-3** | No password is stored in history, old ones are erased, and history is in no backup. | `WifiPasswordPrivacyTest` |
| **NFR-4** | Installs on Android 8.0 and later and asks only for the permissions it needs. | none |
| **NFR-5** | Setup, a banner, and a label can be completed with TalkBack and at 200% font size. | Not audited |
| **NFR-6** | All text is English. | Not applicable |
| **NFR-7** | No brand names in templates, protocol labels, or help. | `TransportAndProfileTddTest`, `FeatureHelpCatalogTddTest` |
| **NFR-8** | Updating in place keeps saved printers. Missing signing secrets fail the release. | `PrinterPrefsPersistenceTest`, release workflow |
| **NFR-9** | Close the app from the background and reopen: text, picture, and waiting job are still there. | Not built |
| **NFR-10** | One damaged entry is dropped and every other printer and size remains. | `PrinterPrefsPersistenceTest`, `TodoCleanupTest` |
| **NFR-11** | Releasing an existing version fails and leaves its files alone. | Workflow check; tried against the real releases, not in a release run |
