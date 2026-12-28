# Changelog

Changes are grouped by user-visible effect. Pre-release builds use a numbered beta suffix.
[Planned work](ROADMAP.md) is tracked separately.

## [0.1.0-beta.2](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases/tag/v0.1.0-beta.2) · 2026-12-28

- Choose English or Spanish in Android app settings on Android 13 and later.
- New APK signing certificate (version code 2). The private beta 1 was withdrawn.
  [Clean installation and certificate verification](docs/RELEASES.md).

## 0.1.0-beta.1 · 2026-12-28 · Withdrawn

First signed Android build. Package `com.gorebar.u1twin`, version code 1.

### Added

- Live toolpath playback, four camera modes, layer inspection, X-ray filters and MP4 export.
- Four-head status, upcoming tool changes, camera, light and print controls including object exclusion and layer pauses.
- G-code uploads, filament assignment, file previews and print history with estimated stopping layers.
- Background monitoring, alerts, Live Updates on supported phones and a resizable home screen widget.
- English and Spanish UI, local discovery, manual addresses and an offline demo.

### Compatibility

Android 9 and OpenGL ES 3.0 are required. Video export starts at Android 10.
See [known limits](README.md#known-limits) before controlling a printer.
