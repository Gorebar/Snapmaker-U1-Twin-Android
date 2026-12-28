# Using U1 Twin

[Overview](../README.md) · [Español](GUIA.md) · [Install and update](RELEASES.md)

## Language

On Android 13 or later, open **Settings → Apps → U1 Twin → Language** to choose English, Spanish
or the system default. Earlier versions follow the phone language and fall back to English.

## Connect

**Try the demo** runs a simulated three-piece print. For a real printer, use **Change printer**,
then **Search the network** or enter the host shown on the U1. A hostname with a port such as
`u1.local:7125` also works. If discovery is empty, check local network permission and try the IP
directly. Guest Wi-Fi can prevent devices from talking to each other.

## Read the print

| To inspect | Action |
| --- | --- |
| The current move | Choose nozzle tracking. Switch to free orbit, top or cinema for context. |
| A small detail | Orbit with one finger. Pan and zoom with two. Double tap to frame the model again. |
| A future layer | Drag the time machine. **Back to live** returns to the current move. Scrubbing only changes the view. |
| What remains | Toggle the hologram in X-ray. Hide the controls for a full-screen model. |
| Tool changes | Read the active head, temperatures, material, consumption, wear and the next switch by layer and estimated time. |
| A surface defect | In X-ray, colour by speed, height, filament or feature. Hide the outer wall to see what supports it. |

Feature filters cover outer and inner walls, overhangs, sparse and solid infill, top and bottom,
bridges, gap fill, supports and their interfaces, prime tower, skirt/brim and other moves.
Classification depends on the slicer's comments. A rendered line represents the planned extrusion.
Use **Printer camera** and the chamber light to check the physical part.

## Files and history

1. Open a file on the printer, choose **Add a file**, or share a sliced `.gcode` from Android.
   Uploads use a numbered name if the name is taken. Uploading and starting are separate actions.
2. Select **See in 3D**. Check the estimated time, layers, colours and grams where metadata is available.
3. Tap each filament to assign a physical head. Check empty heads, colour differences and material warnings.
   Confirm that the bed is clear and the printer is idle before pressing **Print**.
4. History shows outcomes, print count, duration, filament and success rate. A deleted file can still
   have a history entry. Reopen an available failed or cancelled file for an estimated stopping layer.

## During a job

| Control | Effect |
| --- | --- |
| Pause / resume | Stops and continues the job. Cancellation ends it permanently. |
| Pause after layer | Pick a future layer and confirm. The firmware pauses at the start of the next layer. Use **Remove the pause** to clear it. |
| Pieces | With **Label objects** enabled in the slicer, select a piece in the list or model and confirm **Skip**. The last piece cannot be skipped. This is irreversible. |
| Speed / fan | 50–150% of sliced speed and 0–100% part cooling. Later G-code may change the fan. |
| Temperatures | Select a physical head (30–300 °C) or bed (30–100 °C), then heat or turn off. These are UI limits, not recommended settings. |
| Camera / light | Open the printer feed and toggle chamber lighting. Firmware 2.2.0 can keep streaming for several minutes after closing. |

If a command times out, check the printer before repeating it. A missing reply does not establish whether the printer acted.
The firmware retains the previous levelling, flow calibration and time-lapse settings. Flow adjustment resets on tool changes.

## Follow and share

Tap the bell during a print and allow notifications. Progress includes the layer, finish estimate and pause/resume actions.
On supported devices, enable Live Updates in notification settings. Alerts cover completion, pause, filament runout by head
and errors. Following ends at job completion or after 30 minutes offline. Tap the bell again to stop following.

Add **U1 Twin** from the Android widget picker. Without following, allow about 30 minutes for refresh or tap the refresh icon.

On Android 10+, open X-ray on a model with multiple layers and choose **Make a video of the print growing**.
The rendered MP4 goes to **Movies/U1 Twin**. You can share it from Android. It contains a simulation of the toolpath.

## When the model looks wrong

- **Progress but no geometry** — Check that the source file still exists. Very large paths may exceed available RAM.
- **A skipped piece looks complete after reopening** — The app cannot reconstruct the exact moment it was skipped.
- **The model trails the machine slightly** — Motion is buffered by 0.4 seconds to interpolate position samples.
- **The stop layer seems off** — History uses consumed filament and can differ by a layer.
