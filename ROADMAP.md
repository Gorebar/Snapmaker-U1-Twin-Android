# Roadmap

These are proposed priorities. Dates depend on hardware testing.

## Next beta

- Recheck a release install on Android 9 and video export on Android 10+. Record phone, GPU, OS and outcome.
- Measure peak memory and first-frame time with small and large multi-tool files before changing the parser.
- Exercise reconnects during tool changes, pauses and skipped objects. Record where playback diverges from the printer.

## Model viewing and slicing on Android

- **STL viewer** — Inspect the mesh, dimensions and orientation on the U1 bed.
- **3MF viewer** — Show the build plate with part placements and material assignments where available.
- **On-device slicing** — Generate U1 G-code directly from a model and a printer profile. Preview layers,
  tool changes and filament assignments before sending the file to the printer.

These features are planned. The current viewer needs sliced G-code.

## Before a stable release

- Publish a compatibility table covering firmware, slicer, discovery, camera, monitoring and object labels.
- Rehearse a signed upgrade from beta 2 with a saved printer and a configured widget.
- Check both languages at large font sizes and verify TalkBack labels for controls that can change printer state.
- Review screenshots, issue attachments, release assets and Git history for private data before changing visibility.

Record shipped changes in the [changelog](CHANGELOG.md). See [how to test](CONTRIBUTING.md).
