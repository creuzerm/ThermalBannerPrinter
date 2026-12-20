# Device Definition: Generic ESC/POS Receipt & Label Printers (58 mm / 80 mm / 4")

> **Independent Open-Source Compatibility Note:** Thermal Banner Printer (`com.creuzerm.thermalbanner`) is an independent personal/community project and is not affiliated with, endorsed by, or supported by Seiko Epson Corporation, Star Micronics, Rongta, Munbyn, or any other hardware manufacturer. Brand and model names below are documented solely for hardware compatibility.

---

## 1. Driver Spec Binding

| Spec Layer | Binding |
| :--- | :--- |
| **Wire Protocol** | [`ESC/POS Raster (GS v 0)` (`ESC_POS_RASTER`)](../protocols/escpos-gsv0.md) |
| **Transports** | [Bluetooth Classic SPP](../transports/bluetooth-spp.md), [BLE GATT](../transports/ble-gatt.md), [USB-C OTG](../transports/usb-otg.md) |
| **Quick-Add Templates** | `generic_58mm_escpos`, `generic_80mm_escpos`, `generic_4in_escpos` (`DriverRegistry.templates`) |
| **Bluetooth Discovery Tokens** | `POS`, `MPT`, `RPP`, `MTP`, `THERMAL`, `EPSON`, `STAR`, `RONGTA`, `MUNBYN`, `ZJ-`, `PT-` (`DriverRegistry.detectProtocolForBluetoothName`) |
| **USB Detection** | USB Printer Class (`0x07`) or known VIDs (`0x04B8`, `0x0FE6`, `0x28E9`, `0x0416`, `0x0483`, `0x0493`) |

---

## 2. Built-in Quick-Add Templates

| Template ID | Display Name | DPI | Head Width | Drain Floor / Est. Speed | Auto-Cut | Block Mode |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `generic_58mm_escpos` | `57–58mm Pocket / Receipt (ESC/POS)` | `203` | `384 px` (`48 B/line`) | `30 s` / `15 mm/s` | `DISABLED` | `CHUNKED_255` |
| `generic_80mm_escpos` | `80mm Receipt Printer (ESC/POS)` | `203` | `576 px` (`72 B/line`) | `15 s` / `50 mm/s` | `PARTIAL` (`1D 56 01`) | `CHUNKED_255` |
| `generic_4in_escpos` | `4" Label Printer (ESC/POS)` | `203` | `812 px` (~`102 B/line`) | `15 s` / `40 mm/s` | `DISABLED` | `CHUNKED_255` |

---

## 3. Custom Clone & Rebrand Overrides

For rebranded or non-standard ESC/POS hardware, any saved printer profile overrides:
- **DPI:** `72–600 DPI` (e.g., `300 DPI` desktop label printers)
- **Head Width:** `64–4096 px`
- **Bit Order:** `MSB_FIRST` (default) or `LSB_FIRST` override
- **BLE Characteristic Hint:** Custom substring (`bleCharUuidHint`) evaluated before default hints `["ff02", "ae01", "2af1", "bef8d6c9"]`
- **Auto-Cut, Drain & Session Hold:** `DISABLED`, `PARTIAL`, `FULL`, or `FEED_AND_PARTIAL` (`GS V`), with `0–180 s` drain floor (auto-scaled up to `600 s` via `5–150 mm/s` speed estimate), `GS r 1` completion probe early exit, and optional **Keep Bluetooth Connected** (`1–15 min` idle timeout)
