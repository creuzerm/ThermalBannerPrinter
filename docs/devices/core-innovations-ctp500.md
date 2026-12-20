# Device Definition: Core Innovations CTP500 (Dual Hardware Revisions)

> **Independent Open-Source Compatibility Note:** Thermal Banner Printer (`com.creuzerm.thermalbanner`) is an independent personal/community project and is not affiliated with, endorsed by, or supported by Core Innovations. Brand and model names below are documented solely for hardware compatibility.

---

## 1. Hardware Overview & Revision Split

Units sold under the **Core Innovations CTP500** model name share the same 57 mm / 203 DPI thermal mechanism (`384` printable dots = `48` bytes/line) but ship across **two distinct wire protocol revisions**:

| Revision | Protocol Spec | Transport Spec(s) | Bit Order | Quick-Add Template |
| :--- | :--- | :--- | :--- | :--- |
| **Classic SPP / ESC/POS Revision** | [ESC/POS Raster (`ESC_POS_RASTER`)](../protocols/escpos-gsv0.md) | [Bluetooth Classic SPP](../transports/bluetooth-spp.md) / [BLE GATT](../transports/ble-gatt.md) | `MSB_FIRST` | `generic_58mm_escpos` |
| **BLE `51 78` Revision** | [Pocket BLE Framed (`CAT_BLE_5178`)](../protocols/ble-5178.md) | [BLE GATT](../transports/ble-gatt.md) (`ae01`, `ff02`) | `LSB_FIRST` | `pocket_57mm_ble` |

---

## 2. Discovery & Profile Configuration

- **Bluetooth Discovery Tokens (`DriverRegistry.detectProtocolForBluetoothName`):** `CTP500`, `CTP-500`, `CORE`.
- **Auto-Detection Default:** Auto-detection maps `CTP500` / `CTP-500` / `CORE` to `ProtocolFamily.ESC_POS_RASTER`. If a unit uses the `51 78` BLE firmware (prints blank or garbled output under ESC/POS, or only advertises BLE GATT without SPP), select the `pocket_57mm_ble` template or switch **Protocol Family** to `Pocket BLE Framed (51 78)` (`CAT_BLE_5178`) with `LSB_FIRST`.
- **Geometry & Drain Defaults:**
  - **DPI:** `203`
  - **Head Width:** `384` dots (`1.89"` printable on `57–58 mm` thermal roll)
  - **Disconnect Drain Hold:** `30` s minimum floor (`0–180 s` manual), auto-scaled by print length up to `600 s` (`15 mm/s` default for ESC/POS SPP, `12 mm/s` default for BLE `51 78`), with early exit on `GS r 1` / `0xA3` completion probes, `0xAE` BLE flow-control pause/resume, live countdown + **Finish Now**, and optional **Keep Bluetooth Connected** (`1–15 min` idle auto-disconnect) for long banners
  - **Block Mode:** `CHUNKED_255`
  - **Auto-Cut:** `AutoCutMode.DISABLED`
