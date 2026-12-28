# U1 Twin for Snapmaker U1

**Android 9+ · OpenGL ES 3.0 · Beta · English / Español · MIT**

Watch a print take shape on your phone. U1 Twin matches the printer's position to its G-code so you can see
which part of a layer is printing, which head is active and when the next colour change is due.

[Download the signed beta](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases/tag/v0.1.0-beta.1) ·
[User guide](docs/GUIDE.md) · [Guía en español](docs/GUIA.md) · [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md)

<p>
  <img src="docs/live.webp" width="30%" alt="Live 3D view of a print, with the four toolheads below" />
  <img src="docs/xray.webp" width="30%" alt="X-ray view, coloured by height" />
  <img src="docs/time-machine.webp" width="30%" alt="Time machine previewing layer 233 while the printer is still at 80%" />
</p>

<img src="docs/widget.webp" width="40%" alt="Home screen widget with progress, end time and the four toolheads" />

*Unofficial community project, not affiliated with Snapmaker.*

## First print

1. Install the APK from [Releases](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases). See [verification and updates](docs/RELEASES.md).
2. Choose **Try the demo** to explore the three-piece print. Drag the layer slider forward, then tap **Back to live**.
3. To connect a real U1, join its Wi-Fi network, allow local network access if prompted and select the printer or enter its address.
4. Open **Files and history** to preview a sliced file. Before starting a job, check the bed and the filament assigned to each head.

> **Beta hardware coverage** — One U1 running firmware 2.2.0 with Snapmaker Orca 2.4.3.
> Commands affect real hardware. Use a trusted network and keep Moonraker off the public internet.
> [Network, camera and privacy notes](SECURITY.md)

## What you can do

- **Live twin.** The nozzle follows the actual toolpath; what is left to print is a hologram.
- **Toolheads.** Temperature, filament, grams used, wear, and when each head comes next.
- **Time machine.** Drag to any layer, past or future.
- **X-ray.** Colour by filament, feature, speed or height, and hide supports, infill and so on.
- **Cameras.** Free orbit, follow the nozzle, top and cinema. One finger orbits, two pan and zoom, double tap reframes.
- **Follow with the app closed.** Tap the bell during a print: a notification shows progress, layer and end time, and
  becomes a Live Update in the status bar and lock screen on phones that support it.
- **Alerts.** Print finished, paused, out of filament (and in which head) or stopped by an error.
- **Widget.** Progress, end time and the four heads on the home screen.
- **Controls.** Pause, resume, cancel, speed, fan and temperatures. Pause and resume from the notification too.
- **Skip a piece.** One came loose? Tap it in the 3D view and the printer goes on with the rest.
- **Files and history.** See any file in 3D, check which head takes each filament and print it; past prints with totals.
- **Printer camera.** Live picture and chamber light.
- **Pause at a layer.** Pick a layer in the time machine and the print pauses once it is done, to insert magnets or nuts.
- **Send G-code from the phone.** Share a file with the app, or add it from the library. It never replaces another one.
- **Where it stopped.** Open a failed or cancelled print from the history to see how far it got.
- **Video.** Save and share a clip of the piece growing (Android 10 or later).
- **3D view only.** One tap hides every control and leaves the print alone on the screen.
- **Demo mode.** A virtual U1 printing three pieces, so you can try it without a printer.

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
G-code being printed and matches both:

1. `GcodeParser` turns the file into a polyline in flat arrays.
2. `PathTracker` finds the move the nozzle is on. The printer reports its position about four times per second, and the
   file position it reports runs ahead of the motion, so it only serves as an upper bound.
3. `MotionTimeline` plays the telemetry 0.4 s late and moves along the path between samples, which makes it smooth.
4. Commands go through the same Moonraker calls and G-code macros the firmware uses for its own app, checked against the
   source of firmware 2.2.0. Speed, fan and temperatures act at once; the rest waits for its turn in the print.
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
- Some phones ship with Live Updates turned off for new apps; the app offers to open that setting.
- Skipping pieces needs *Label objects* turned on in the slicer. Reopening the app after skipping one draws its earlier
  layers as if they had been printed.
- The camera switches itself off a few minutes after closing it: firmware 2.2.0 accepts the order to stop, but ignores it.
- Where a print stopped is worked out from the filament it had used, so it can be a layer off.
- There is no flow control: the U1 resets it at every head change.
- Bed levelling, flow calibration and time-lapse stay as they were set in the last print.
- Tested on one U1 with firmware 2.2.0 and Snapmaker Orca 2.4.3.
- The whole model is kept in memory, so very large files may not load on phones with little RAM.

## License

[MIT](LICENSE): use it, change it, fork it and publish your own version. A mention of this project is appreciated.
