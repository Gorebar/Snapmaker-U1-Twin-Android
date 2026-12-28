# Development

Start with the [build instructions](README.md#build-from-source). Keep the Gradle wrapper in version control.
Local SDK paths belong in the ignored `local.properties`.

| Change | Where to start | Check |
| --- | --- | --- |
| Layer parsing or extrusion | domain / GcodeParser | GcodeParserTest with a small synthetic path |
| Position or timing | domain / PathTracker and MotionTimeline | MotionTest with samples around a tool change |
| Alerts and controls | domain / watch and model, data / Commands | WatchTest, ControlTest and DataTest |
| Printer protocol | data / MoonrakerClient | MockWebServer responses and connection failures |
| UI and renderer | app / ui and twin3d | Demo in both languages and both orientations |

Run `./gradlew test :app:lintRelease :app:assembleRelease`. The output is unsigned.
Tests use fixtures and simulated responses. A passing build alone cannot validate a physical printer.

For a UI smoke test, open the demo, switch cameras, scrub forward, return to live, toggle the ghost and filter supports.
Rotate the phone and check that controls remain reachable. Test the widget and notifications separately.
For hardware reports, record the phone, Android version, U1 firmware, slicer and whether the same behaviour occurs in the demo.

Keep pull requests focused. Describe the previous behaviour, the change and what you tested.
Update both translations and the Unreleased section of the [changelog](CHANGELOG.md) for user-facing changes.
Use synthetic examples and read [security guidance](SECURITY.md) before attaching logs.
