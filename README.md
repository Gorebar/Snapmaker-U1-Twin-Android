# U1 Twin for Snapmaker U1

Follow a print on Android, down to the path of the active nozzle. U1 Twin draws the moves the printer
has completed in solid colour and leaves the rest translucent. Scrub ahead to check a layer or see
when the next toolhead takes over.

**[Download beta 2](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases/tag/v0.1.0-beta.2)** · [Verify the APK](docs/RELEASES.md) · [User guide](docs/GUIDE.md) · [Guía en español](docs/GUIA.md) · [Changelog](CHANGELOG.md)

<p align="center">
  <img src="docs/live.webp" width="31%" alt="Live nozzle position and the four toolheads" />
  <img src="docs/xray.webp" width="31%" alt="X-ray view of the demo print" />
  <img src="docs/time-machine.webp" width="31%" alt="Time machine with a layer selected for inspection" />
</p>

<p align="center">
  <a href="https://buymeacoffee.com/gorebar"><img src="docs/buy-me-a-coffee.svg" width="216" alt="Buy me a coffee" /></a>
</p>

## Try it in a minute

Install the signed APK on a phone with **Android 9 or later and OpenGL ES 3.0**. Pick **Try the demo**
to start a simulated three-part print. Drag the layer slider, orbit with one finger and pinch to zoom.
Tap **Back to live** to catch up with the nozzle.

On Android 13 and later, choose English or Spanish under **Settings → Apps → U1 Twin → Language**.
Older versions follow the phone language.

> Coming from private beta 1? Save your printer address and uninstall that build first.
> Beta 2 uses a new signing certificate. [Installation notes](docs/RELEASES.md)

## At the printer

Connect your phone to the same network as the U1. Allow local network access if prompted, then
select the printer or enter its address. Use a trusted network and keep Moonraker off the public internet.

| Task | In U1 Twin |
| --- | --- |
| Check a file | Open **Files and history** or share a G-code file from Android. Review the toolpath and filament assignments before starting. |
| Inspect a layer | Colour paths by filament, feature, speed or height. Hide infill or supports and switch between orbit, nozzle, top and cinema views. |
| Plan an insert | Choose a layer in the time machine and schedule a pause after it finishes. |
| Manage a print | Check the camera, turn on the chamber light, adjust speed, fan or temperatures, or skip a loose part. |
| Review a job | Check material use and toolhead wear, revisit where a failed print stopped or export an MP4 on Android 10+. |

Commands affect the physical printer. Check the bed and loaded filaments before starting a job.
Hardware testing so far covers one U1 with firmware 2.2.0 and Snapmaker Orca 2.4.3.
[Network, camera and privacy notes](SECURITY.md)

## Android 17 Live Update and home screen widget

Tap the bell during a print. The notification tracks the layer and estimated finish time, with
controls to pause and resume. U1 Twin also alerts you when a job finishes, pauses, runs out of
filament or stops with an error.

<p align="center">
  <img src="docs/live-update.webp" width="47%" alt="Android 17 Live Update showing print progress, layer and estimated finish time" />
  <img src="docs/widget.webp" width="47%" alt="U1 Twin home screen widget with four colour-coded toolheads" />
</p>

Supported phones can show a Live Update in the status bar and on the lock screen.
Add the home screen widget to check progress and the four heads at a glance.

## Planned for future versions

[The roadmap](ROADMAP.md) includes STL and 3MF viewers and on-device slicing to generate U1 G-code.
For now, slice on your computer and send the resulting G-code to U1 Twin.

## Build from source

Use the included Gradle wrapper, JDK 25 for the Gradle daemon and Android SDK 37.2.
The source targets Java 17. On Windows replace `./gradlew` with `.\gradlew.bat`.

```
./gradlew test :app:lintRelease :app:assembleDebug
```

Use `./gradlew :app:installDebug` on a development device. Debug and release share the package name
and use different certificates. [Development and testing](CONTRIBUTING.md) · [Signing a release](docs/RELEASES.md)

## How it works

The U1 runs Klipper and exposes Moonraker in the local network. The app subscribes to its WebSocket, downloads the
G-code being printed and matches the two streams.

1. `GcodeParser` turns the file into a polyline in flat arrays.
2. `PathTracker` finds the move the nozzle is on. The printer reports its position about four times per second, and the
   file position it reports runs ahead of the motion, so it only serves as an upper bound.
3. `MotionTimeline` plays the telemetry 0.4 s late and moves along the path between samples, which makes it smooth.
4. Commands go through the same Moonraker calls and G-code macros the firmware uses for its own app, checked against the
   source of firmware 2.2.0. Speed, fan and temperatures act at once. The rest waits for its turn in the print.
5. `TwinRenderer` draws every move as one GPU instance with OpenGL ES 3, without any 3D library.

## Architecture

| Module | Contents |
|---|---|
| `domain` | Pure Kotlin: models, G-code, motion, repository contracts, use cases |
| `data` | Moonraker client (OkHttp), settings (DataStore), demo printer |
| `app` | Compose UI with Material 3 Expressive, ViewModels, OpenGL ES renderer, Koin |

English and Spanish implement the same Kotlin interface in `Strings.kt`. Adding a label requires both translations.

## Known limits

- Following starts from the open app, while something is printing, and ends with the print or after 30 minutes without
  connection. It works on the local network only, so there are no alerts away from home without a VPN.
- Without following, the widget refreshes about every 30 minutes or when you tap its button.
- Some phones ship with Live Updates turned off for new apps. U1 Twin offers to open that setting.
- Skipping pieces needs *Label objects* turned on in the slicer. Reopening the app after skipping one draws its earlier
  layers as if they had been printed.
- The camera switches itself off a few minutes after closing it: firmware 2.2.0 accepts the order to stop, but ignores it.
- Where a print stopped is worked out from the filament it had used, so it can be a layer off.
- There is no flow control: the U1 resets it at every head change.
- Bed levelling, flow calibration and time-lapse stay as they were set in the last print.
- Tested on one U1 with firmware 2.2.0 and Snapmaker Orca 2.4.3.
- The whole model is kept in memory, so very large files may not load on phones with little RAM.

## License

Independent community project. U1 Twin is not affiliated with Snapmaker.

[MIT](LICENSE): use it, change it, fork it and publish your own version. A mention of this project is appreciated.
