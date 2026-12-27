# Transport Spec: Bluetooth Low Energy GATT (`BLE_GATT` / `AUTO` Fallback)

**Source of Truth:**
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/ThermalBluetoothTransport.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/BluetoothDrainPolicy.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/bluetooth/TransportLockManager.kt`
- `app/src/main/java/com/creuzerm/thermalbanner/data/PrinterPrefs.kt`
- **Unit Tests:** `TransportAndProfileTddTest.kt`, `BluetoothDrainAndFlowControlTddTest.kt`

---

## 1. Connection & MTU Negotiation (`openBleSession`)

1. Calls `device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)` (`12,000 ms` connection timeout).
2. Requests `gatt.requestMtu(512)` (`3,000 ms` timeout; defaults to MTU `23` if no callback).
3. Computes ATT write payload size: `maxPayload = (mtu - 3).coerceIn(20, 509)`.
4. Calls `gatt.discoverServices()` (`10,000 ms` timeout).

---

## 2. Service & Characteristic Resolution

During `onServicesDiscovered`:
- **Skipped Standard Services:** Generic Access (`00001800-...`) and Generic Attribute (`00001801-...`).
- **Writable Characteristics:** Collects all characteristics with `PROPERTY_WRITE_NO_RESPONSE` or `PROPERTY_WRITE`. Throws `IOException` if none are found.
- **Automatic Notify/Indicate Subscription:** For any characteristic with `PROPERTY_NOTIFY` or `PROPERTY_INDICATE`, calls `gatt.setCharacteristicNotification(char, true)` and writes `ENABLE_NOTIFICATION_VALUE` to CCCD `00002902-0000-1000-8000-00805F9B34FB` (using the API 33+ `writeDescriptor(desc, value)` overload when `Build.VERSION.SDK_INT >= TIRAMISU`).
- **Target Characteristic Selection:** Iterates `preferredBleCharHints` (`protocolFamily.defaultBleCharHints`, matched case-insensitively by UUID substring) and selects the first matching writable characteristic, falling back to `writableChars.first()`.
- **Write Mode Selection:** Uses `WRITE_TYPE_NO_RESPONSE` when `PROPERTY_WRITE_NO_RESPONSE` is advertised, otherwise `WRITE_TYPE_DEFAULT`.

---

## 3. Streaming, Flow Control & Drain Hold

| Parameter | Value / Rule | Behavior |
| :--- | :--- | :--- |
| **Packet Size** | `min(maxPayload, remaining)` (`20..509 B`) | Splits each block to negotiated ATT payload limit. |
| **Write Acknowledgment** | `onCharacteristicWrite` (`5,000 ms` timeout) | Waits for `GATT_SUCCESS` after every `writeCharacteristic` call; throws `IOException` on non-zero status or timeout. |
| **Pacing Delay** | `pacingDelayMs` (default `4 ms`) | Applied after each GATT write when `pacingDelayMs > 0`. |
| **Flow Control (`0xAE`)** | `driver.parseFlowControlSignal(rxChunk)` | Listens to notify/indicate RX chunks; pauses packet streaming on `PAUSE` (`MAX_FLOW_PAUSE_MS = 15 s` safeguard) and resumes immediately on `RESUME`. |
| **End-of-Job Completion Probe** | `driver.buildCompletionFenceSequence()` | Sent after the final raster block (e.g., `0xA3` on `CAT_BLE_5178`, `GS r 1` on ESC/POS, `1F 11 11` on `PHOMEMO_M832`); once confirmed, the wait drops to the estimated remaining print time plus a `2 s` tail grace. |
| **End-of-Job Drain Hold** | `0–180 s` floor (auto-scaled up to `600 s`) | Runs `BluetoothDrainPolicy.awaitSmartDrain` (timed as for Classic Bluetooth, including the measured print speed) with live countdown + **Finish Now**, or keeps the GATT link open under an idle auto-disconnect timer (`1–15 min`) when **Keep Bluetooth Connected** is enabled. |
| **Persistent Session Reuse** | `keepConnected` (`1–15 min` idle) | Retains `HeldSession.Ble` across jobs (evicting automatically on `STATE_DISCONNECTED` and auto-reconnecting transparently if a stale held link fails on the first write while `bytesSent == 0`). |

---

## 4. Status Polling (`queryStatus`)

When Classic SPP is skipped or unavailable:
- Reuses an active compatible `HeldSession.Ble` if open (resetting its idle timer), or opens a short-lived BLE GATT session via `openBleSession`, writes `driver.buildStatusQuerySequence()`, waits `2000 ms` while collecting `onCharacteristicChanged` RX notifications, and passes accumulated bytes to `driver.parseStatusResponse`.

---

## 5. Concurrency Locking & Permissions

- **Concurrency Lock Key (`SavedPrinterProfile.deviceLockKey`):** `bt:<MAC>` via `TransportLockManager.withDeviceLock`.
- **BLE Scan Settings:** `ScanSettings.SCAN_MODE_LOW_LATENCY` paired with Classic `startDiscovery()` for `8,000 ms` (`scanDevices`).
- **Required Android Permissions:** Same Bluetooth runtime permissions as [bluetooth-spp.md](bluetooth-spp.md).
