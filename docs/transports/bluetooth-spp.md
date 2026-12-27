# Transport Spec: Bluetooth Classic SPP (`CLASSIC_SPP` / `AUTO`)

**Source of Truth:**
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/ThermalBluetoothTransport.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/BluetoothDrainPolicy.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/TransportLockManager.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/data/PrinterPrefs.kt`
- **Unit Tests:** `TransportAndProfileTddTest.kt`, `BluetoothDrainAndFlowControlTddTest.kt`

---

## 1. Endpoint & Discovery Spec

- **Service UUID:** Standard Serial Port Profile `00001101-0000-1000-8000-00805F9B34FB`.
- **TransportMode Behavior:**
  - `TransportMode.CLASSIC_SPP`: Connects strictly via RFCOMM SPP; throws `IOException` if all socket attempts fail.
  - `TransportMode.AUTO` (also fallback path when `USB_OTG` is routed through `ThermalBluetoothTransport.sendStream`): Attempts Classic SPP first; if `connectSppSocket` fails, falls back to [BLE GATT](ble-gatt.md) before any raster bytes are generated.
- **Discovery Pre-flight:** Cancels active `BluetoothAdapter` discovery (`cancelDiscovery()`) before connecting when `BLUETOOTH_SCAN` / legacy scan permission is granted.

---

## 2. RFCOMM Connection Fallback Sequence (`connectSppSocket`)

Attempts socket creation and `socket.connect()` in order, closing failed sockets before the next attempt:
1. **Secure RFCOMM:** `device.createRfcommSocketToServiceRecord(SPP_UUID)`
2. **Insecure RFCOMM:** `device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)`
3. **Channel 1 Fallback:** Reflection `device.createRfcommSocket(1)`

---

## 3. Streaming, Pacing, Drain & Persistent Sessions (`streamOnSession`)

| Parameter | Default / Range | Behavior |
| :--- | :--- | :--- |
| **Chunk Size (`chunkBytes`)** | `512 B` (clamped `64..4096 B`) | Slices each emitted protocol block into `safeChunk` writes on `socket.outputStream`. |
| **Pacing Delay (`pacingDelayMs`)** | `4 ms` (configurable) | `delay(pacingDelayMs)` after each chunk when `pacingDelayMs > 0`. |
| **RX Reader** | Background `Dispatchers.IO` coroutine | Reads `128 B` chunks from `socket.inputStream` while connected and logs hex replies. |
| **End-of-Job Completion Probe** | `driver.buildCompletionFenceSequence()` | Optional post-stream probe (e.g., `GS r 1` on ESC/POS, `1F 11 11` on `PHOMEMO_M832`) sent by the transport layer without altering raster byte estimates; once confirmed, the wait drops to the estimated remaining print time plus a `2 s` tail grace, because some printers answer before the paper stops. |
| **End-of-Job Drain Hold (`drainSeconds`)** | `8–30 s` floor (`0–180 s` manual, auto-scaled up to `600 s`) | Calls `out.flush()`, then runs `BluetoothDrainPolicy.awaitSmartDrain`: auto-scales hold time from `paperLengthMm / speed - elapsedStreamSec + margin` when enabled, where the margin is 20% of the print time (at least `8 s`) and the speed is the setting or, if slower, the speed `PrintPaceMeter` measured from the printer's own buffer-full waits, shows a live countdown with **Finish Now**, and supports persistent idle-timeout sessions (**Keep Bluetooth Connected**, `1–15 min`). |
| **Persistent Session Reuse** | `keepConnected` (`1–15 min` idle) | Retains `HeldSession.Spp` across jobs with an idle auto-disconnect timer (`max(idleTimeout, drainPlan)`), auto-reconnecting transparently if a stale held link fails on the first write (`bytesSent == 0`). |

---

## 4. Status Polling (`queryStatus`)

1. If a compatible active `HeldSession.Spp` already exists for `macAddress`, reuses it directly and resets its idle timer; otherwise connects via `connectSppSocket`.
2. Attaches an RX collector to the background reader into a `ByteArrayOutputStream`.
3. Writes `driver.buildStatusQuerySequence()` and flushes `outputStream`.
4. Waits `2200 ms` to collect telemetry frames, detaches the collector (closing the socket if non-persistent), and calls `driver.parseStatusResponse(rxBytes)`.

---

## 5. Concurrency Locking & Permissions

- **Concurrency Lock Key (`SavedPrinterProfile.deviceLockKey`):** `bt:<MAC>` via `TransportLockManager.withDeviceLock`, serializing concurrent jobs to the same MAC address while allowing distinct printers to stream simultaneously.
- **Required Android Permissions:**
  - **API 31+ (Android 12+):** `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (`neverForLocation`)
  - **API 33+ (Android 13+):** `POST_NOTIFICATIONS` (for foreground print progress/cancel notification)
  - **API 26–30:** `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION`
