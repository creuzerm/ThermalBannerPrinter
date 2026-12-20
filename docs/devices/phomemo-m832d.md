# Device Definition: Phomemo M832 / M832D & QuYin Sibling Printers

> **Independent Open-Source Compatibility Note:** Thermal Banner Printer (`com.creuzerm.thermalbanner`) is an independent personal/community project and is not affiliated with, endorsed by, or supported by Phomemo or QuYin. Brand and model names below are documented solely for hardware compatibility and driver provenance.

---

## 1. Driver Spec Binding

| Spec Layer | Binding |
| :--- | :--- |
| **Wire Protocol** | [`1F 11 + GS v 0` Wide Raster (`PHOMEMO_M832`)](../protocols/1f11-gsv0.md) |
| **Transports** | [Bluetooth Classic SPP](../transports/bluetooth-spp.md) (primary), [BLE GATT](../transports/ble-gatt.md) (fallback), [USB-C OTG](../transports/usb-otg.md) |
| **Quick-Add Template** | `wide_85in_300dpi` (`DriverRegistry.templates`) |
| **Bluetooth Discovery Tokens** | `M832`, `M83`, `PHOMEMO`, `PR20`, `MR.IN`, `M08`, `M02`, `M110`, `M220` (`DriverRegistry.detectProtocolForBluetoothName`) |
| **Known USB VIDs** | `0x0483` (STMicroelectronics), `0x0493` (Nuvoton / Phomemo) + USB Printer Class `0x07` |

---

## 2. Hardware Profile & Default Template (`wide_85in_300dpi`)

| Setting | Default Value | Notes |
| :--- | :--- | :--- |
| **Resolution** | `300 × 300 DPI` | Native printhead pitch |
| **Printhead Width** | `2352` dots (`7.84"`, `294` bytes/line) | `LETTER_SAFE` default; `LETTER_WIDE` (`2496` dots / `8.32"`) selectable |
| **Bit Order** | `MSB_FIRST` | Bit `1` burns black, `0` leaves white |
| **Block Mode** | `BlockMode.SEAMLESS` | Up to `65535` dot-lines per `GS v 0` block (`18.2 ft` @ 300 DPI) |
| **Preferred Transport** | `TransportMode.AUTO` | Tries Classic SPP first, falls back to BLE GATT (`ff02`, `ae01`) |
| **Disconnect Drain** | `8` s floor (`18 mm/s` auto-scaled up to `600 s`) | Matches `S821mon.dll` `EOJTimeout` behavior with `1F 11 11` completion probe early exit and optional **Keep Bluetooth Connected** |
| **Auto-Cut** | `AutoCutMode.DISABLED` | Manual tear bar |
| **Sensors** | Gap (`0x0A`), Black Mark (`0x26`), Continuous / Plain Sheet (`0x0B`) | Selected per job media type |

### Built-in Paper & Roll Geometry (`M832Protocol`)
- **Roll Widths:** `8.5" Letter Safe` (`2352 px`), `8.5" Letter Wide` (`2496 px`), `A4` (`2304 px`), `110 mm` (`1296 px`), `80 mm` (`944 px`), `53 mm` (`624 px`).
- **Paged Profiles:** `8.5" × 11" Fan-Fold Letter` (`2352 × 3300`), `A4 Fan-Fold` (`2304 × 3508`), `4" × 6"` (`1200 × 1800`), `4" × 4"` (`1200 × 1200`), `3" × 2"` (`904 × 600`), `2" × 1"` (`600 × 300`).

---

## 3. Windows Driver Stack Provenance (`qypor.inf` / `M832.GPD` / `M08FUNI.DLL` / `S821mon.dll`)

Documented from inspection of the QuYin Windows driver package and cross-verified against `vivier/phomemo-tools` (`rastertopm832.py`):

### 3.1 Driver Stack Binding (`qypor.inf`)
In `qypor.inf`, the **M832D** USB hardware ID (`USBPRINT\_M832D52C1`) and sibling models (`M832`, `M832 (Bluetooth)` via `BTHPRINT\M8324782`, `M831`, `M833`–`M836`, `PR20`, `AM-X2`) all map to the identical `[M832_Printer]` UNIDRV installation section:
- **GPD Capability Table:** `M832.GPD`
- **UNIDRV Rendering & UI Plug-ins:** `M08FUNI.DLL`, `M08FUI.DLL`, `M08F.INI`, `M08FRES.DLL`, `qyRetouch.DLL`
- **Port Language Monitor:** `S821mon.dll` (`"S821 Monitor"`)

Because the M832D shares the exact `[M832_Printer]` rendering plug-in and monitor with the M832, it speaks the same 300 DPI `1F 11 + GS v 0` wire protocol.

### 3.2 Geometry & Raster Format (`M832.GPD`)
- **Resolution:** `300 × 300 DPI` (`*MasterUnits: PAIR(300, 300)`, `PinsPerPhysPass: 1`, `PinsPerLogPass: 8`).
- **Pixel Encoding:** `OutputDataFormat: H_BYTE` — 1-bit monochrome, horizontal byte packing, **MSB first**, where bit `1` burns black and bit `0` leaves white.
- **Built-in Paper Geometry (in 300 DPI dots):**
  - **US Letter:** Printable area `2358 × 3052` dots (`7.86" × 10.17"`), origin `(96, 124)`.
  - **A4:** Printable area `2304 × 3260` dots (`7.68" × 10.87"`), origin `(88, 124)`.
  - **Roll Presets:** `110 × 146 mm` (`1300 × 1724`), `80 × 106 mm` (`944 × 1252`), `53 × 70 mm` (`626 × 826`).
  - **Windows Custom Size Limit:** `MinSize: (118, 118)`, `MaxSize: (2552, 35434)` (`8.506" × 118.1"`, centered printable `CenterPrintable?: TRUE`).
- **Bypassing the Windows 118.1" Length Cap:** `M832.GPD` leaves `CmdStartJob`, `CmdStartDoc`, `CmdStartPage`, `CmdEndPage`, `CmdEndDoc`, and `CmdEndJob` empty (`<>`) because `M08FUNI.DLL` constructs the binary `1F 11` / `GS v 0` stream itself. By streaming `GS v 0` bands directly in continuous media mode (`0x0B`), Thermal Banner Printer prints uninterrupted up to the physical 32 ft roll limit (`115,200` dot-lines) without hitting the Windows GPD page cap.

### 3.3 Binary Command & Monitor Offsets
- `M08FUNI.DLL` (`0x14C50–0x14CD0`): Media mode table `{ 0x26, 0x0B, 0x0A }`, darkness (`1F 11 02 <lvl>`), heat/speed (`1F 11 37 <param>`), compression (`1F 11 35 <00|01>`), `GS v 0`, and `ESC d`.
- `S821mon.dll` (`0x06360–0x06458`): Status poll table (`1F 11 11`, `1F 11 12`, `1F 11 09`, `1F 11 07`, `1F 11 43`), `1A <tag> <val>` telemetry parsing, and `EOJTimeout` drain behavior.
