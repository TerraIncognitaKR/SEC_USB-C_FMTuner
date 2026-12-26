# Changelog

## v0.5.2

- Adjusted Settings light/dark theme inheritance and explicitly set background and system bar colors to address an incorrect dark background in light mode.
- Retained Material You colors on Android 12 and later.
- No changes to FM tuning, audio capture/playback, recording, station backups or language options.

## v0.5.1

- Added English and Korean localization and an in-app language selector.
- Added spacing between RDS, Mute and Record controls.
- Reordered recording quality and playback mode settings; Direct FM remains the default.
- Added confirmation before opening the GitHub link.
- Preserved tuner/recording state across language changes by design.

## v0.5

- Added Android Audio playback using USB PCM capture and Android output, alongside Direct FM.
- Separated recording and audio playback pipelines.
- Organized Settings into General, Station backup, Developer options and About.
- Hid USB logs and FM IC register diagnostics by default; toggle by tapping App version five times.
- Changed application ID to `com.terraincognitakr.sec.usbc.fmtuner`. Older app installations require preset/favorite export and import rather than an in-place app update.
- Retained the existing station backup format.

## v0.4.3

- Added preset and favorite import/export using a versioned UTF-8 TSV backup.
- Refined RSSI display in capture/record mode using a time-limited tuning snapshot.
- Added safeguards for FM IC test mode and register access during capture.

## v0.4.2

- Added live signal strength settings and optional five-second tuning snapshots.
- Added FM IC register diagnostics and USB log information.
- Improved diagnostic error handling and signal measurement scheduling.

## v0.4.1

- Adjusted readout alignment, signal indicator spacing and theme colors.
- Improved RSSI event handling and transient status messages.

## v0.4.0

- Refined adaptive portrait/landscape layouts and frequency readout.
- Improved signal strength indicator, RDS status display and tuning controls.
- Addressed duplicate Kotlin dependency conflicts in the build.

## v0.3.0

- Revised automatic station scanning and scan recovery.
- Added 64–108 MHz full-band selection and band-aware tuning.
- Improved speaker/Bluetooth output, recording monitor gain and adaptive layout.
- Reorganized Settings using AndroidX Preference.

Earlier development versions established the USB FM control, tuning, station lists and initial Android UI before the above documented updates. These entries are historical implementation changes, not a guarantee of device compatibility or complete hardware testing.
