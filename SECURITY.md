# Security and privacy

## Network boundary

U1 Twin searches the LAN with mDNS and communicates directly with the selected Moonraker host over
plain HTTP and WebSocket. The tested printer accepts local commands without a password.
Other devices on that network may be able to read traffic or control the printer. Use a trusted network.
Avoid public port forwarding. Verify the selected device before starting a job.

The camera feed comes from the printer. Firmware 2.2.0 may continue streaming after the view closes.
Only send G-code you trust. A preview cannot validate every machine command.

## Data on the phone

- DataStore remembers the connection mode, printer address and monitoring preference. Clearing app storage resets them.
- Following a job runs a connected-device foreground service. Notifications and the widget can reveal job details on a shared screen.
- Exported MP4 files remain in Movies/U1 Twin. Delete them through the gallery. Uploaded G-code lives on the printer.
- No app account is required. Review logs, filenames, screenshots and camera frames before sharing a report.

## Reporting a problem

For security issues, use GitHub's private vulnerability reporting option if available, or contact the maintainer privately.
If neither is available, request a private contact channel without posting details. Include the build, firmware,
expected behaviour and impact. Keep real addresses, G-code, credentials and signing files out of issues and pull requests.
