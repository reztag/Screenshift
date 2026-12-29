# Screenshift

An ofline Android app for sorting screenshots into folders and tagging them. Also features annotating over images and reviewing unsorted captures.
Requires Android 11 or later.

## Install

1. Download the latest APK from [Releases](https://github.com/reztag/Screenshift/releases).
2. Open the APK on your phone and Install.
3. Grant photo access and confirm your screenshot folder.

## Privacy

Screenshift has no internet permission. Theres is no tracking, no analytics, no logging, and any signup. 
Backup and restore functions are implemented through JSON file.

## Build from source

Requires Android SDK 37 and JDK 17+.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

## Notes & license

To be transparent, I built this app with AI models.

This repo uses the [MIT + No Capture License (MITNC-1.1)](LICENSE), which restricts AI companies that gate frontier models or restrict research asymmetrically from using or training on this code.
