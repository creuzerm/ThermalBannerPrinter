# Transport Spec: USB-C OTG Bulk Transfer (`USB_OTG`)

**Source of Truth:**
- `app/src/main/java/com/creuzerm/thermalbanner/usb/ThermalUsbTransport.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/TransportLockManager.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/data/PrinterPrefs.kt`
- **Unit Tests:** `TransportAndProfileTddTest.kt`

---

## 1. Device Discovery & Matching (`listUsbPrinters`)

`ThermalUsbTransport` enumerates `UsbManager.deviceList.values` and selects any USB device that satisfies **either**:
1. At least one interface declares `UsbConstants.USB_CLASS_PRINTER` (`0x07`), **or**
2. `device.vendorId` is in `KNOWN_VIDS`:
   - `0x0483` (STMicroelectronics — used by many portable thermal printers)
   - `0x0493` (Nuvoton / Phomemo / QuYin USB bridge)
   - `0x04B8` (Seiko Epson)
   - `0x0FE6` (ICS / generic USB thermal printer bridge)
   - `0x28E9` (GigaDevice)
   - `0x0416` (Winbond / Nuvoton)

Display label resolves `productName` → `manufacturerName` → `"USB Printer (VVVV:PPPP)"`.

---

## 2. Permission & Device Re-Resolution

- **Broadcast Action:** `com.creuzerm.thermalbanner.USB_PERMISSION` (`ACTION_USB_PERMISSION`).
- **API-Level Compliance:**
  - `RECEIVER_NOT_EXPORTED` on Android 13+ (`TIRAMISU`).
  - `PendingIntent.FLAG_MUTABLE` on Android 12+ (`S`) so `UsbManager` can attach `EXTRA_PERMISSION_GRANTED`.
- **Re-plug Identity (`resolveDeviceId`):** Android `UsbDevice.deviceId` is ephemeral across unplug/re-plug events. `resolveDeviceId` checks for an active match on `preferredDeviceId` first, then falls back to matching saved `(usbVendorId, usbProductId)`.

---

## 3. Endpoint Selection & Bulk Transfer (`sendStream`)

1. **`findEndpoints`:** Scans interfaces for `UsbConstants.USB_ENDPOINT_XFER_BULK` `USB_DIR_OUT` (required) and optional `USB_DIR_IN` endpoints.
2. **Interface Claim:** Opens `UsbDeviceConnection` and calls `conn.claimInterface(intf, true)` (`force = true` to detach kernel drivers if needed).
3. **Chunk Sizing:** `chunkCap = maxOf(4096, epOut.maxPacketSize.coerceIn(64, 16384) * 16)`.
4. **Bulk OUT Transfer:** `conn.bulkTransfer(epOut, slice, len, 10_000)` (`10 s` timeout per chunk; throws `IOException` if `transferred <= 0`).
5. **Pacing:** `delay(min(pacingDelayMs, 5L))` when `pacingDelayMs > 0` (capped at `5 ms` on USB so long 32 ft banners stream at full bus speed).
6. **Trailing RX Read:** If a bulk IN endpoint exists, reads up to `64 B` (`1200 ms` timeout) and logs any response frames before releasing the interface and closing the connection.

---

## 4. Status Polling (`queryStatus`)

1. Sends `driver.buildStatusQuerySequence()` via `bulkTransfer(epOut, query, query.size, 3000)`.
2. If a bulk IN endpoint is present, reads up to `128 B` with a `1800 ms` timeout.
3. Passes returned bytes to `driver.parseStatusResponse`.

---

## 5. Concurrency Locking & Manifest Feature

- **Concurrency Lock Key (`SavedPrinterProfile.deviceLockKey`):**
  - `usb:<vid_hex4>:<pid_hex4>:<deviceId>` when VID and PID are known
  - `usb:<deviceId>` when VID/PID are absent
- **Manifest Declaration:** `android.hardware.usb.host` with `android:required="false"` so devices without USB OTG still install the app for Bluetooth printing.
