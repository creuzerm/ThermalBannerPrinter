# Security Policy

## Scope & Privacy Design

**Thermal Banner Printer** runs **100% locally and offline**:
- No `INTERNET` permission is declared in `AndroidManifest.xml`.
- Zero analytics, telemetry, crash reporting SDKs, or external network requests exist in the app.
- Print jobs, custom media presets, and Bluetooth/USB printer profiles are kept in app-private local storage.

### Known Limitations

- Android's own backup is currently enabled for the app, so saved settings and print history may be included in your device's cloud backup or device-to-device transfer.
- Print history keeps the content of the last 10 jobs, including Wi-Fi passwords and addresses typed into the label maker, without extra encryption. Use **Clear** on the recent jobs list to remove them.

Both are tracked as T-5 in [TODO.md](TODO.md).

## Reporting a Vulnerability

If you discover a security or privacy issue (such as improper file-descriptor handling, Bluetooth/USB permission bypass, or intent URI validation bugs), please report it privately using **GitHub Security Advisories** (**Security → Advisories → Report a vulnerability**) rather than opening a public issue.
