# Protocol Spec: Generic ESC/POS Raster (`ESC_POS_RASTER`)

**Source of Truth:**
- `app/src/main/java/com/creuzerm/thermalbanner/protocol/EscPosRasterDriver.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/protocol/ThermalProtocol.kt`
- **Unit Tests:** `MultiPrinterDriverTest.kt`

---

## 1. Protocol Defaults (`ProtocolFamily.ESC_POS_RASTER`)

| Property | Default / Value | Notes |
| :--- | :--- | :--- |
| **Display Name** | `ESC/POS Raster (GS v 0)` | Vendor-neutral label in UI |
| **Default DPI** | `203` | Supports custom overrides (`72–600 DPI`) |
| **Default Head Width** | `384` dots (`57–58 mm` printable) | Templates also cover `576` (`80 mm`) and `812` (`4"`) |
| **Bit Order** | `BitOrder.MSB_FIRST` | `1` burns black, `0` leaves white; overridable per profile |
| **Default Block Mode** | `BlockMode.CHUNKED_255` | `255` dot-lines per `GS v 0` block (safe for small printer SRAM) |
| **Default Auto-Cut** | `AutoCutMode.DISABLED` | `supportsAutoCut = true` (templates like 80 mm set `PARTIAL`) |
| **Gap / Black Mark** | `false` / `false` | Uses standard ESC/POS raster + feed + cut framing |
| **Status Query** | Supported (`true`) | `DLE EOT 4` (`10 04 04`) roll paper sensor poll |
| **Disconnect Drain** | `30` s floor (`0–180 s`, auto-scaled up to `600 s`) | Transport appends `GS r 1` (`1D 72 01`) completion probe |
| **BLE Char Hints** | `["ff02", "ae01", "2af1", "bef8d6c9"]` | Substring match on writable GATT characteristic UUIDs |

---

## 2. Wire Framing & Opcodes

All integers (`xL/xH`, `yL/yH`) are unsigned 16-bit little-endian (`uint16 LE`).

| Phase | Hex Sequence | Purpose & Rules |
| :--- | :--- | :--- |
| **Initialize Printer** | `1B 40` | `ESC @`: resets printer state once at the start of every continuous or paged job. |
| **Raster Band** | `1D 76 30 00 <xL> <xH> <yL> <yH> <data>` | Standard `GS v 0` (`m = 0x00`), `x = bytesPerLine` (`(widthDots + 7) / 8`), `y = lineCount` (`1..blockMode.maxLinesPerBlock` for continuous, `1..255` for paged). Followed by `x * y` raster bytes. |
| **Line / Tear Feed** | `1B 64 <n>` | `ESC d`: advances `n` lines (`0..255`). Emits nothing when `n == 0`. |
| **Auto-Cut (`GS V`)** | `1D 56 01` / `1D 56 00` / `1D 56 42 03` | `AutoCutMode.PARTIAL` (`1D 56 01`), `FULL` (`1D 56 00`), `FEED_AND_PARTIAL` (`1D 56 42 03`), or empty (`DISABLED`). |

---

## 3. Job Framing Sequences

### 3.1 Continuous Raster Job (`streamRasterJob`)
1. `1B 40` (`ESC @`).
2. Loop `y < totalHeightDots` in blocks of `min(remaining, blockMode.maxLinesPerBlock)`:
   - Emit `1D 76 30 00 <xL> <xH> <yL> <yH>` (`8` bytes).
   - Stream `bandHeight` monochrome bands; invoke optional thermal cooldown pauses between bands.
3. Optional `1B 64 <tearFeedUnits.coerceIn(0, 255)>`.
4. Optional `autoCutMode.escPosBytes`.

### 3.2 Paged Job (`streamPagedJob`)
1. Single leading `1B 40` (`ESC @`) before page `0`.
2. For each page `0 until pageCount`:
   - Fresh `StreamingMonochromeEncoder` per page.
   - Loop `y < pageHeightDots` in blocks of `min(remaining, 255)` emitting `1D 76 30 00` + raster bands.
   - Optional `1B 64 <perPageFeedUnits.coerceIn(0, 255)>`.
   - Optional `autoCutMode.escPosBytes`.

### 3.3 Feed-Only (`buildFeedOnly`)
`1B 40 1B 64 <lines.coerceIn(1, 255)>` (`5` bytes).

---

## 4. Status Polling & Telemetry Spec

- **Query Sequence (`buildStatusQuerySequence`):** `10 04 04` (`DLE EOT 4` — transmit roll paper sensor status).
- **Response Parsing (`parseStatusResponse`):**
  Scans returned bytes for the first byte `b` matching the ESC/POS real-time status signature `(b and 0x93) == 0x12`:
  - `paperOk = (b and 0x60) == 0` (e.g., `0x12` = paper present, `0x72` = paper out).
  - `batteryPercent`, `coverClosed`, and `overheat` remain `null` (not reported by `DLE EOT 4`).
- **Transport Completion Probe (`buildCompletionFenceSequence`):** `1D 72 01` (`GS r 1` — FIFO-ordered status reply emitted by the Bluetooth transport after the raster stream). `isCompletionFenceReply()` accepts bytes matching `(b and 0x90) == 0x00` or `(b and 0x93) == 0x12`.

---

## 5. Exact Byte-Estimation Spec

Let `bytesPerLine = (widthDots + 7) / 8`, `headerLen = 2` (`1B 40`), `feedLen = if (units.coerceIn(0, 255) == 0) 0 else 3`, and `cutLen = autoCutMode.escPosBytes.size`.

- **Continuous Job (`estimateJobBytes`):**
  `blocks = ceil(totalHeightDots / blockMode.maxLinesPerBlock)`
  `total = 2 + (blocks * 8) + (bytesPerLine * totalHeightDots) + feedLen + cutLen`
- **Paged Job (`estimatePagedJobBytes`):**
  `blocksPerPage = ceil(pageHeightDots / 255)`
  `perPage = (blocksPerPage * 8) + (bytesPerLine * pageHeightDots) + feedLen + cutLen`
  `total = 2 + (perPage * pageCount)`

---

## 6. Capabilities Scaling (`capabilitiesFor`)

Dynamically builds roll widths and paper profiles from `(dpi, headWidthDots)`:
- **Roll Widths:** Always includes `FULL_HEAD`, plus `ROLL_80MM` (`round(80 * dpi / 25.4)`) and `ROLL_57MM` (`round(48 * dpi / 25.4)`) when narrower than `headWidthDots`.
- **Paper Profiles:** Always includes `BANNER_CONTINUOUS`, `STRIP_2X3` (`headWidthDots × 3"`), and `LABEL_2X1`; adds `LABEL_3X2` (`head >= 3"`), `LABEL_4X4` + `LABEL_4X6` (`head >= 4"`), and `FANFOLD_LETTER` (`head >= 7.5"`).
