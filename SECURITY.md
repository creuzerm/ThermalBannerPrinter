# Security Policy

## Scope & Privacy Design

**Thermal Banner Printer** runs **100% locally and offline**:
- No `INTERNET` permission is declared in `AndroidManifest.xml`.
- Zero analytics, telemetry, crash reporting SDKs, or external network requests exist in the app.
- Print jobs, custom media presets, and Bluetooth/USB printer profiles are kept in app-private local storage.
- Files handed over by other apps (Share, Open with, icon add-ons) are accepted only as `content://` links served by another app; `file://` links and links to this app's own providers are refused (`IncomingUriPolicy`).
- Icon SVGs are size-, depth- and element-limited and parsed with DOCTYPE and external entities disabled before rendering (`SvgSanitizer`).
- Release APKs are signed with one persistent key from repository secrets; a release without those secrets fails. Releases carry a SHA-256 file and a GitHub build-provenance attestation.

### Known Limitations

- Android's own backup includes saved printers and settings, but not print history.
- Print history keeps the text of the last 10 jobs, including addresses typed into the label maker, in app-private storage without extra encryption. Wi-Fi passwords typed into a Wi-Fi label are never stored. Use **Clear** on the recent jobs list to remove history.
- **v2.6.0 and earlier** did store those Wi-Fi passwords and allowed history into backups. Newer versions erase stored passwords the first time the app opens. A backup made earlier may still hold them until your device replaces it.

## Reporting a Vulnerability

If you discover a security or privacy issue (such as improper file-descriptor handling, Bluetooth/USB permission bypass, or intent URI validation bugs), please report it privately using **GitHub Security Advisories** (**Security → Advisories → Report a vulnerability**) rather than opening a public issue.
