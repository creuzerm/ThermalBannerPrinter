# Thermal Banner Printer — Driver Specs

This directory defines the modular **driver specs** for Thermal Banner Printer (`com.creuzerm.thermalbanner`). Each device, wire protocol, and physical transport has its own spec file so new hardware can be added without modifying unrelated documentation or coupling product requirements in [PRD.md](../PRD.md) to vendor-specific details.

## Three-Layer Driver Spec Architecture

1. **Device Definitions (`docs/devices/`)**
   Define hardware capabilities, native DPI and printhead geometry, Bluetooth discovery prefixes, USB VID/PID hints, Windows/vendor driver provenance (where applicable), Quick-Add template mapping (`DriverRegistry`), and which protocol + transport specs the hardware uses.
2. **Protocol Specs (`docs/protocols/`)**
   Define wire framing, opcodes, bit packing (`MSB_FIRST` / `LSB_FIRST`), media/sensor codes, darkness/energy control, auto-cut commands, status query/response parsing, exact byte-count estimation formulas, and JVM TDD coverage (`ThermalProtocolDriver` / `ProtocolFamily`).
3. **Transport Specs (`docs/transports/`)**
   Define physical link establishment, connection fallbacks, MTU/chunk sizing, pacing delays, end-of-job drain holds, Android runtime permissions, and per-endpoint concurrency lock keys (`TransportLockManager`).

---

## Protocol Specs

| Protocol Spec | `ProtocolFamily` | Default Spec | Driver Implementation |
| :--- | :--- | :--- | :--- |
| [1F 11 + GS v 0](protocols/1f11-gsv0.md) | `PHOMEMO_M832` | `300 DPI` • `2352 px` • `MSB_FIRST` • `8 s` floor / `18 mm/s` | `PhomemoM832Driver` / `M832Protocol` |
| [ESC/POS Raster (`GS v 0`)](protocols/escpos-gsv0.md) | `ESC_POS_RASTER` | `203 DPI` • `384 px` • `MSB_FIRST` • `30 s` floor / `15 mm/s` | `EscPosRasterDriver` |
| [Pocket BLE Framed (`51 78`)](protocols/ble-5178.md) | `CAT_BLE_5178` | `203 DPI` • `384 px` • `LSB_FIRST` • `30 s` floor / `12 mm/s` | `CatBleProtocolDriver` |

## Transport Specs

| Transport Spec | `TransportMode` | Implementation | Lock Key Format |
| :--- | :--- | :--- | :--- |
| [Bluetooth Classic SPP](transports/bluetooth-spp.md) | `CLASSIC_SPP` (`AUTO` primary) | `ThermalBluetoothTransport` | `bt:<MAC>` |
| [Bluetooth Low Energy GATT](transports/ble-gatt.md) | `BLE_GATT` (`AUTO` fallback) | `ThermalBluetoothTransport` | `bt:<MAC>` |
| [USB-C OTG Bulk Transfer](transports/usb-otg.md) | `USB_OTG` | `ThermalUsbTransport` | `usb:<vid>:<pid>:<id>` |

## Device Definitions

| Device Definition | Protocol | Transports | Quick-Add Template ID(s) |
| :--- | :--- | :--- | :--- |
| [Phomemo M832 / M832D & QuYin Siblings](devices/phomemo-m832d.md) | [1F 11 + GS v 0](protocols/1f11-gsv0.md) | [SPP](transports/bluetooth-spp.md), [BLE](transports/ble-gatt.md), [USB OTG](transports/usb-otg.md) | `wide_85in_300dpi` |
| [Core Innovations CTP500](devices/core-innovations-ctp500.md) | [ESC/POS Raster](protocols/escpos-gsv0.md) / [BLE 51 78](protocols/ble-5178.md) | [SPP](transports/bluetooth-spp.md), [BLE](transports/ble-gatt.md) | `generic_58mm_escpos`, `pocket_57mm_ble` |
| [MX / GB / GT Pocket BLE Printers](devices/cat-pocket-ble.md) | [BLE 51 78](protocols/ble-5178.md) | [BLE](transports/ble-gatt.md) | `pocket_57mm_ble` |
| [Generic ESC/POS Receipt & Label Printers](devices/generic-escpos.md) | [ESC/POS Raster](protocols/escpos-gsv0.md) | [SPP](transports/bluetooth-spp.md), [BLE](transports/ble-gatt.md), [USB OTG](transports/usb-otg.md) | `generic_58mm_escpos`, `generic_80mm_escpos`, `generic_4in_escpos` |

## Plugin & Add-On Specs (`docs/plugins/`)

| Spec | Scope | Target Package / Boundary |
| :--- | :--- | :--- |
| [Icon Plugin & Companion Architecture Spec](plugins/ICON_PLUGIN_SPEC.md) | Open `<queries>` / `ContentProvider` / `ACTION_PICK_ICON` plugin contract, Obtainium add-on deep links, hybrid SVG/PNG rendering, 8-library FTS4 companion, and pluggable LiteRT-LM / LAN AI inspector | `com.creuzerm.thermalbanner` ↔ `com.creuzerm.thermalbanner.icons` |

---

## Spec Conformance & Adding a New Printer

1. **Identify or add the Protocol Spec** in `docs/protocols/` and verify that `ThermalProtocolDriver` + `ProtocolFamily` (`ThermalProtocol.kt`) match its framing, bit order, status parser, and exact `estimateJobBytes` / `estimatePagedJobBytes` formulas.
2. **Verify Transport Spec compatibility** in `docs/transports/` (SPP UUID / BLE write characteristic hints / USB Printer Class `0x07` or VID).
3. **Create a Device Definition** in `docs/devices/` documenting native DPI, head width, supported sensors/cutters, discovery prefixes (`DriverRegistry.detectProtocolForBluetoothName`), and vendor-neutral Quick-Add templates (`DriverRegistry.templates`).
4. **Enforce TDD & Brand-Free UI Rules** via unit tests in `app/src/test/java/com/creuzerm/thermalbanner/` (`TransportAndProfileTddTest` asserts that shipped Quick-Add templates and `ProtocolFamily.displayName` remain vendor-neutral). See [CONTRIBUTING.md](../CONTRIBUTING.md).
