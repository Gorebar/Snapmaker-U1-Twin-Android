# Installing and verifying a release

Download the APK and `SHA256SUMS.txt` from the same [GitHub release](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases).
Beta builds are marked **Pre-release**. Choose a numbered release explicitly.

## Check the download

From the download directory, compare the SHA-256 hash with the entry for that filename.
Use Android SDK Build Tools to check the APK signature and compare the certificate digest below.

```powershell
Get-FileHash .\U1-Twin-0.1.0-beta.2.apk -Algorithm SHA256
Get-Content .\SHA256SUMS.txt
apksigner verify --verbose --print-certs .\U1-Twin-0.1.0-beta.2.apk
```

On Linux use `sha256sum -c SHA256SUMS.txt`. The file hash changes with each build.
The **signing certificate SHA-256** for the Android release channel is

```text
945ca9c8576133b31c14dd9e93e42b50b7ab7d77d055b63237065893807aa8e0
```

Stop if verification fails or the signer changes unexpectedly. Keep an independent copy of the fingerprint.

## Install and update

**Beta 2 starts a new signing history.** If you installed the withdrawn private beta 1, note your printer
address and settings, then uninstall it before installing beta 2. Android cannot update across these two
certificates. Uninstalling clears local settings and removes the widget.

Open the verified APK on the phone. Android may ask to allow installation from the app opening the file.
Restore that setting afterwards. Updates are manual. Install a newer signed APK over beta 2 or later when the certificate matches.
Use **Watch → Custom → Releases** on GitHub for notifications.

If Android reports a conflicting package, check for a debug build or another signer.
Uninstalling deletes local preferences. Do not remove a working installation until you understand the conflict.

## Maintainer checklist

1. Increase `versionCode` and update `versionName` in [app/build.gradle.kts](../app/build.gradle.kts).
   Move Unreleased notes to a dated entry and update the README download link.
2. Run `./gradlew test :app:lintRelease :app:assembleRelease`. Check the release manifest, test reports and lint.
3. Sign the aligned APK locally using Android Build Tools. Supply the existing keystore path outside the checkout.
   Let apksigner prompt for the password. Keep the key and its recovery material backed up separately.
4. Verify the signer against the fingerprint above, generate SHA256SUMS.txt and retain R8 mapping privately.
5. Check the release on a test device, including upgrade behaviour. Record any untested steps in the notes.
6. Tag the reviewed commit with `v<versionName>`. Upload only the signed APK and checksum to a draft.
   Check visibility, asset hashes and the pre-release flag before publishing.

```sh
apksigner sign --ks "$U1_KEYSTORE" --ks-key-alias "$U1_ALIAS" --out "$APK" app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs "$APK"
sha256sum "$APK" > SHA256SUMS.txt
```

Set APK to a filename in the current directory so the checksum is portable. Never regenerate the signing key for a routine update.
