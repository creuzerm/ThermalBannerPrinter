# Contributing to Thermal Banner Printer

Thank you for contributing! This project follows a **Test-Driven Development (TDD)** workflow for all protocol drivers, raster encoders, geometry calculations, and printer profile serialization.

Requirements and their status are in [PRD.md](PRD.md), and open work is in [TODO.md](TODO.md). AI agents must also follow [AGENTS.md](AGENTS.md).

## Development Workflow (TDD)

1. Write failing JVM unit tests first in `app/src/test/java/com/creuzerm/thermalbanner/` covering wire framing, byte-length estimation, DPI scaling, or transport concurrency.
2. Run the test suite:
   ```bash
   ./gradlew testDebugUnitTest
   ```
   Robolectric runs Android code (drawing, settings, Compose screens) on your computer, so no device is needed. Its first run downloads an Android image.
   - **Bug fix:** write a test that fails because of the bug, watch it fail, then fix it.
   - **Drawing or printing:** check real pixels or exact bytes (`RenderedOutputTest`, `PictureAndIconOutputTest`), not only the maths.
   - **Screens:** test what a person sees and taps (`EasyModeUiTest`), then look at the pictures it saves in `app/build/ui-screenshots/`.
   - **Help or labels:** add a `PlainLanguageHelp` entry in everyday words, plus a `GlossaryTerm` for each proper term it teaches. `EasyModeAndPlainHelpTddTest` checks coverage and reading level.
   - **Coverage:** `./gradlew createDebugUnitTestCoverageReport` writes to `app/build/reports/coverage/`. Use it to find untested behaviour, not as a score.
3. Implement the minimal clean change until all tests pass.
4. Build the APK to verify compilation and Android resources:
   ```bash
   ./gradlew assembleDebug
   ```

## Adding a New Thermal Printer Protocol

1. Document the Protocol Spec and Device Definition under `docs/protocols/` and `docs/devices/`, and link them in [docs/README.md](docs/README.md).
2. Implement `ThermalProtocolDriver` in `app/src/main/java/com/creuzerm/thermalbanner/protocol/`.
3. Add the new family entry in `ProtocolFamily` (`ThermalProtocol.kt`) with default DPI, printhead dot width, bit order (`MSB_FIRST` / `LSB_FIRST`), drain floor, default print speed (`mm/s`), BLE characteristic hints, and optional `parseFlowControlSignal` / `buildCompletionFenceSequence` / `isCompletionFenceReply` hooks.
4. Register it in `DriverRegistry.kt` (`driverFor`, `templates`, and optional `detectProtocolForBluetoothName`).
5. Add unit tests verifying header/footer bytes, raster packing, status parsing, and exact `estimateJobBytes` / `estimatePagedJobBytes` parity.

## Pull Request Checklist

- All unit tests pass (`./gradlew testDebugUnitTest`) and debug APK builds cleanly (`./gradlew assembleDebug`).
- `PRD.md` statuses and `TODO.md` match the change.
- No personal paths, MAC addresses, credentials, or `local.properties` files are committed.
- Official package identifiers (`com.creuzerm.thermalbanner`) remain vendor-neutral.
