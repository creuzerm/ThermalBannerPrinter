# Product Requirements Document (PRD) — Thermal Banner Printer & Multi-Printer Android Driver

## 1. Overview & Problem Statement
Portable and desktop direct-thermal printers operate across diverse paper formats and wire protocols:
1. **Continuous Thermal Rolls** up to `8.5" × 32 ft` (plus `A4`, `110 mm`, `80 mm`, `57 mm`, and `53 mm` rolls).
2. **Fan-Fold Sheets** (`8.5" × 11"` US Letter and `A4`).
3. **Die-Cut & Black-Mark Labels** (notably `4" × 6"` shipping labels, `4" × 4"`, `3" × 2"`, `2" × 1"`, and custom sizes).

Stock mobile/desktop drivers often cap custom paper length (e.g., ~118 inches in desktop GPDs), lock users into single-vendor apps, and lack continuous banner stitching, shipping-label auto-crop from `8.5" × 11"` carrier PDFs, 1-bit thermal preview controls, and Android system `PrintService` integration for multi-printer workflows.

**Thermal Banner Printer** solves this with a vendor-neutral native Android (Kotlin + Jetpack Compose) companion app and concurrent system `PrintService` (`com.creuzerm.thermalbanner`) supporting **Bluetooth Classic SPP**, **BLE GATT**, and **USB-C OTG** across `1F 11 + GS v 0` (300 DPI), generic `ESC/POS` raster (`ESC @ + GS v 0 + GS V`), and `51 78` CRC-8 BLE pocket printers.

---

## 2. M832D Hardware & Windows Driver Interface Reference
*(Documented from inspection of the QuYin Windows driver package (`qypor.inf` / `M832.GPD` / `M08FUNI.DLL` / `S821mon.dll`) and cross-verified with `vivier/phomemo-tools`.)*

### 2.1 Driver Stack Binding (`qypor.inf`)
In `qypor.inf`, the **M832D** USB hardware ID (`USBPRINT\_M832D52C1`) and sibling models (`M832`, `M832 (Bluetooth)` via `BTHPRINT\M8324782`, `M831`, `M833`–`M836`, `PR20`, `AM-X2`) all map to the identical `[M832_Printer]` UNIDRV installation section:
- **GPD Capability Table:** `M832.GPD`
- **UNIDRV Rendering & UI Plug-ins:** `M08FUNI.DLL`, `M08FUI.DLL`, `M08F.INI`, `M08FRES.DLL`, `qyRetouch.DLL`
- **Port Language Monitor:** `S821mon.dll` (`"S821 Monitor"`)

Because the M832D shares the exact `[M832_Printer]` rendering plug-in and monitor with the M832, it speaks the same 300 DPI `1F 11` + `GS v 0` wire protocol.

### 2.2 Geometry & Raster Format (`M832.GPD`)
- **Resolution:** `300 × 300 DPI` (`*MasterUnits: PAIR(300, 300)`, `PinsPerPhysPass: 1`, `PinsPerLogPass: 8`).
- **Pixel Encoding:** `OutputDataFormat: H_BYTE` — 1-bit monochrome, horizontal byte packing, **MSB first**, where bit `1` burns black and bit `0` leaves white.
- **Built-in Paper Geometry (in 300 DPI dots):**
  - **US Letter:** Printable area `2358 × 3052` dots (`7.86" × 10.17"`), origin `(96, 124)`.
  - **A4:** Printable area `2304 × 3260` dots (`7.68" × 10.87"`), origin `(88, 124)`.
  - **Roll Presets:** `110 × 146 mm` (`1300 × 1724`), `80 × 106 mm` (`944 × 1252`), `53 × 70 mm` (`626 × 826`).
  - **Windows Custom Size Limit:** `MinSize: (118, 118)`, `MaxSize: (2552, 35434)` (`8.506" × 118.1"`, centered printable `CenterPrintable?: TRUE`).
- **Bypassing the Length Cap:** `M832.GPD` leaves `CmdStartJob`, `CmdStartDoc`, `CmdStartPage`, `CmdEndPage`, `CmdEndDoc`, and `CmdEndJob` empty (`<>`) because `M08FUNI.DLL` constructs the binary `1F 11` / `GS v 0` stream itself. By streaming `GS v 0` bands directly in continuous media mode (`0x0B`), our Android driver prints uninterrupted up to the physical 32 ft roll limit (`115,200` dot-lines) without hitting the Windows GPD page cap.

### 2.3 Wire Protocol Opcodes (`M08FUNI.DLL` & `S821mon.dll`)
Inspecting the binary command table in `M08FUNI.DLL` (`0x14C50–0x14CD0`) and language-monitor command/status tables in `S821mon.dll` (`0x06360–0x06458`) reveals how the Windows driver frames jobs:

| Phase | Hex Sequence | Purpose |
| :--- | :--- | :--- |
| **Media Mode** | `1F 11 <mode>` | Selects sensor/feed mode from table `{ 0x26, 0x0B, 0x0A }`: `0x0A` = Gap / Die-Cut Label, `0x0B` = Continuous Roll / Plain Sheet, `0x26` = Black Mark. |
| **Density / Darkness** | `1F 11 02 <lvl>` | Optional thermal density (`0x01` Light, `0x02` Medium, `0x04` Dark; `M08FUNI.DLL` table also references `0x06`). |
| **Heat / Speed** | `1F 11 37 <param>` | Thermal burn/speed parameter (e.g., `0x96` in `M08FUNI.DLL`; optional on M832). |
| **Compression Mode** | `1F 11 35 00` | `0x00` = raw uncompressed bitmap (M832 uses raw; `0x01` exists in table for packed models). |
| **Raster Band** | `1D 76 30 <m> <xL> <xH> <yL> <yH> <data>` | Standard `GS v 0` raster bit-image block: `m=0`, little-endian `uint16` bytes/line (`width_dots / 8`) and line count (`1..65535`, i.e., up to `18.2 ft` per single block). |
| **Line / Tear Feed** | `1B 64 <n>` | `ESC d`: advances paper `n` coarse units (e.g., `1B 64 01`, `1B 64 02` after continuous jobs; omitted between gap/black-mark pages so hardware sensors register cleanly). |
| **Status / Query** | `1F 11 11`, `1F 11 12`, `1F 11 09`, `1F 11 07`, `1F 11 43` | Observed in `S821mon.dll` alongside `EOJTimeout` handling. `1F 11 11` is sent at end-of-job; status replies follow Phomemo `1A <tag> <val>` frames (`0x04` battery %, `0x05` paper, `0x06` cover, `0x07` overheat). |

### 2.4 Transport & Drain Behavior
- **Bluetooth Classic (SPP / RFCOMM):** Standard Serial Port Profile UUID `00001101-0000-1000-8000-00805F9B34FB` (channel 1 fallback). Needs chunked pacing (default `512 B` with `4 ms` delay) and an **end-of-job drain hold** (`2–20 s`, matching `S821mon.dll`'s `EOJTimeout` pattern) so the socket does not tear down before the printer empties its receive buffer.
- **BLE GATT:** Connects with `TRANSPORT_LE`, negotiates MTU up to `512`, writes to vendor UART characteristic (`ff02`, `ae01`, or first writable characteristic), and subscribes to notifications.
- **USB-C OTG:** Direct USB Printer Class (`0x07`) bulk OUT/IN transfer (supports Phomemo/STM/Nuvoton VIDs such as `0x0483`, `0x0493`) for maximum speed and zero wireless dropout on 32 ft photo banners.

---

## 3. Functional Requirements

### 3.1 Continuous Banners & Mega-Banner Tiling
- **Text Banner Studio:** Auto-rotates multi-line text 90° clockwise across the roll width (`8.5"` height), supports **Solid**, **Hollow Outline**, and **Double Outline** (to prevent thermal shutoff on large solid fills), border styles, and auto or fixed length (`1–32 ft`).
- **Image & PDF Banners:** Auto-rotates wide landscape images along the roll and seamlessly stitches multi-page PDFs by trimming excess inter-page margins.
- **Mega-Banner Tiling (`1×`, `2×`, `3×`):** Splits tall banners into `2` (`17"`) or `3` (`25.5"`) `8.5"`-wide continuous strips with registration edge tick marks for wall assembly.

### 3.2 Fan-Fold Sheets & Shipping / Die-Cut Labels
- **Fan-Fold Modes:** Supports `8.5" × 11"` US Letter and `A4` using Black Mark (`0x26`) or Plain Full-Sheet Padding (`0x0B`) with `±10 mm` height trim calibration.
- **Page Range & Reverse Order:** Filter multi-page PDFs (e.g., `"1-2, 4"`) and reverse print order so Page 1 lands on top of a fan-fold output stack.
- **4×6 & Custom Labels:** Built-in `4" × 6"`, `4" × 4"`, `3" × 2"`, `2" × 1"` plus user-saved **Custom Media Presets** (`W × H` in mm/inches, sensor mode, alignment, offset, darkness).
- **Carrier PDF Crop Presets:** Supports **Auto Smart Crop**, **Full Page**, **Top ½**, **Bottom ½**, **Left ½**, **Right ½**, and **Manual Crop Box** (`L/T/R/B` sliders) with automatic 90° rotation for landscape labels inside `8.5" × 11"` carrier PDFs.
- **Crisp Barcode Mode & Alignment:** Locks hard 1-bit thresholding on labels for sharp barcodes, with `Auto`, `Left`, `Center`, `Right` head alignment and `±15 mm` horizontal nudge.

### 3.3 Quick Label Maker
- Generates 300 DPI labels directly on-device via ZXing (`QR Code`, `Wi-Fi QR`, `Code-128 Barcode`, `Storage Bin`, and `Address` templates) sized to any built-in or custom label preset.

### 3.4 Live 1-Bit Thermal Preview & Image Processing
- Real-time **1-Bit Thermal Preview** renders the exact monochrome dithered dots (`Floyd-Steinberg`, `Atkinson`, or `Threshold`) before printing.
- Pre-dither controls: **Brightness** (`-100..+100`), **Contrast** (`0.4×..2.5×`), **Threshold** (`40..220`), **Invert Colors**, and **Mirror Horizontally** (for window banners and transfer paper).

### 3.5 Hardware Reliability, History & System PrintService
- **Foreground Print Service + Wake Lock:** Keeps multi-minute 32 ft prints alive when the screen turns off, showing a live progress + **Cancel** notification.
- **Thermal Cooldown Pacing:** Optional automatic pause (`2–15 s`) every `N` feet (`1–10 ft`) mid-stream to prevent head overheating.
- **Pre-Print Status Check:** Queries hardware status (`1F 11 11 / 12 / 09`) over Bluetooth or USB-C OTG to display battery %, paper state, cover state, overheat flag, and raw hex.
- **Print History & One-Tap Re-Print:** Persists recent jobs locally for instant re-printing.
- **System `PrintService` (`ThermalPrintService`):** Exposes all Banner (`2–32 ft`), Fan-Fold, Label, and Custom Preset media sizes simultaneously across saved printers to Chrome, Gmail, Docs, and PDF viewers.

---

## 4. Non-Functional Requirements
- **Fixed Memory Streaming:** All banner and paged jobs render in `256`-row vertical bands (`< 4 MB` peak bitmap footprint even for a `32 ft` `2352 × 115,200` banner).
- **Android Compatibility:** `minSdk = 26`, `targetSdk = 34`, handles Android 12+ Bluetooth runtime permissions (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`) and Android 13+ notification permission (`POST_NOTIFICATIONS`).
- **Verification:** All protocol framing, page-range parsing, image adjustments, status parsing, custom preset serialization, and barcode matrix generation are covered by JVM unit tests (`M832ProtocolTest`).
