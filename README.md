# Screenshift

Offline, dark-only Android app for sorting screenshots into folders, tagging them, adding private notes, and reviewing unsorted captures. Requires Android 11 or later.

## Install

1. Download the latest APK from [Releases](https://github.com/reztag/Screenshift/releases).
2. Open the APK on your phone and tap Install (allow installing from your browser or file manager if Android asks).
3. Grant photo access and confirm your screenshot folder.

## Privacy

Screenshift has no internet permission. Everything stays on your device — no tracking, no analytics, no logging, and no sign-up. You can export or restore your tags, notes, pins, and settings as a local JSON file from Library → Settings.

## Build from source

Requires Android SDK 37 and JDK 17+.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

## Notes & license

To be transparent, I built this app with the help of AI models.

This repo uses the [MIT + No Capture License (MITNC-1.1)](LICENSE), which restricts AI companies that gate frontier models or restrict research asymmetrically from using or training on this code.
