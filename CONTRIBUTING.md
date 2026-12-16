# Contributing to Thermal Banner Printer

Thank you for contributing! This project follows a **Test-Driven Development (TDD)** workflow for all protocol drivers, raster encoders, geometry calculations, and printer profile serialization.

## Development Workflow (TDD)

1. Write failing JVM unit tests first in `app/src/test/java/com/creuzerm/thermalbanner/` covering wire framing, byte-length estimation, DPI scaling, or transport concurrency.
2. Run the test suite:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. Implement the minimal clean change until all tests pass.
4. Build the APK to verify compilation and Android resources:
   ```bash
   ./gradlew assembleDebug
   ```

## Adding a New Thermal Printer Protocol

1. Implement `ThermalProtocolDriver` in `app/src/main/java/com/creuzerm/thermalbanner/protocol/`.
2. Add the new family entry in `ProtocolFamily` (`ThermalProtocol.kt`) with default DPI, printhead dot width, bit order (`MSB_FIRST` / `LSB_FIRST`), drain timeout, and BLE characteristic hints.
3. Register it in `DriverRegistry.kt` (`driverFor`, `templates`, and optional `detectProtocolForBluetoothName`).
4. Add unit tests verifying header/footer bytes, raster packing, status parsing, and exact `estimateJobBytes` / `estimatePagedJobBytes` parity.

## Pull Request Checklist

- All unit tests pass (`./gradlew testDebugUnitTest`) and debug APK builds cleanly (`./gradlew assembleDebug`).
- No personal paths, MAC addresses, credentials, or `local.properties` files are committed.
- Official package identifiers (`com.creuzerm.thermalbanner`) remain vendor-neutral.
