# Device Definition: MX / GB / GT Pocket BLE Printers (`51 78` Family)

> **Independent Open-Source Compatibility Note:** Thermal Banner Printer (`com.creuzerm.thermalbanner`) is an independent personal/community project and is not affiliated with, endorsed by, or supported by WalkPrint, FunPrint, or any pocket printer manufacturer. Brand and model names below are documented solely for hardware compatibility.

---

## 1. Driver Spec Binding

| Spec Layer | Binding |
| :--- | :--- |
| **Wire Protocol** | [`Pocket BLE Framed (51 78)` (`CAT_BLE_5178`)](../protocols/ble-5178.md) |
| **Transport** | [BLE GATT](../transports/ble-gatt.md) (`TransportMode.BLE_GATT`) |
| **Quick-Add Template** | `pocket_57mm_ble` (`DriverRegistry.templates`) |
| **Bluetooth Discovery Tokens** | `MX0`, `MX1`, `GB0`, `GT0`, `YT0`, `WALKPRINT`, `FUNPRINT`, `CAT` (`DriverRegistry.detectProtocolForBluetoothName`) |

---

## 2. Hardware Profile & Default Template (`pocket_57mm_ble`)

| Setting | Default Value | Notes |
| :--- | :--- | :--- |
| **Resolution** | `203 DPI` | Standard 8 dots/mm pocket thermal head |
| **Printhead Width** | `384` dots (`57 mm` roll, `48` bytes/line) | Continuous paper / sticky thermal paper |
| **Bit Order** | `LSB_FIRST` | Bit `0` (`0x01`) is leftmost dot |
| **Preferred Transport** | `TransportMode.BLE_GATT` | `TRANSPORT_LE`; hints `["ae01", "ff02"]` |
| **Disconnect Drain** | `30` s floor (`12 mm/s` auto-scaled up to `600 s`) | Honors `0xAE` flow-control pause/resume, `0xA3` completion probe early exit, and optional **Keep Bluetooth Connected** |
| **Auto-Cut** | `AutoCutMode.DISABLED` | Manual tear edge |
| **Sensors** | None (`supportsGapSensor = false`, `supportsBlackMark = false`) | Feeds by `0xA1` motor steps |
| **Telemetry** | `0xA3` state flags | Reports paper-out, cover-open, and overheat bits |
