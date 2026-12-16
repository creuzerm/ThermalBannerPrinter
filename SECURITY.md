# Security Policy

## Scope & Privacy Design

**Thermal Banner Printer** runs **100% locally and offline**:
- No `INTERNET` permission is declared in `AndroidManifest.xml`.
- Zero analytics, telemetry, crash reporting SDKs, or external network requests exist in the app.
- Print jobs, custom media presets, and Bluetooth/USB printer profiles remain strictly in app-private local storage.

## Reporting a Vulnerability

If you discover a security or privacy issue (such as improper file-descriptor handling, Bluetooth/USB permission bypass, or intent URI validation bugs), please report it privately using **GitHub Security Advisories** (**Security → Advisories → Report a vulnerability**) rather than opening a public issue.
