# Screenshift

## Phase 1 • device test build

### 0.1.1 • Material 3 Expressive

- Dark-only launch and app theme, including system bar contrast. Wallpaper-derived dark colors on supported phones and a violet/citron fallback.
- Shared expressive motion, shape-changing buttons, illustrated onboarding, grouped folder controls, animated thumbnail selection and a bottom selection toolbar. Its count, close button and Move action share a centered row.
- Month jumps, destinations and diagnostics use bottom sheets. No changes to media operations. Nine JVM tests passed, Android lint reported no issues.
- Static Compose previews use synthetic thumbnails and the fallback palette. They are independent of the APK and do not exercise phone interactions.
- Installed 0.1.1 via USB on the physical iQOO I2302 (Android 16). Verified the dark welcome screen. No media permission granted or files moved during installation. Verify selection and timestamp behavior with the owner.

- Android Studio project with Gradle 9.3.1, AGP 9.1.1, Kotlin 2.3.20 and compile/target SDK 37. Minimum Android 11. App ID `dev.rez.screenshift`.
- Single-activity Compose app with Material 3 Expressive, wallpaper colors on Android 12+, Coil 3 with memory-only caching, DataStore, StateFlow and a MediaStore repository.
- Pick a volume-specific folder beneath Pictures or DCIM. Browse all, loose images or an exact subfolder, including nested paths. The four-column gallery has month jumps, date scrubbing, preview and multi-selection.
- A collection becomes a real folder on its first move. Empty folders are invisible to the image query. Enter their names again to reuse them. Moving to Unsorted targets the chosen root.
- Full photo access enables name checks and moves. Limited access allows browsing. In-app confirmation precedes Android's grouped write request. The app rechecks each source and updates only RELATIVE_PATH on its original URI. No copy, deletion, image editing, networking or all-files access.
- Review the last batch with the history button. Only the most recent completed report is stored privately. Before/after values come from the original media row. SHA-256 is optional for one image. A report is a snapshot, not a fresh scan after reboot.

## Build and check

Open this directory in Android Studio. From PowerShell with a compatible JDK and Android SDK configured run `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug`. The development APK is in `app/build/outputs/apk/debug/app-debug.apk`. For a USB-connected phone authorized for debugging, use `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Physical test on iQOO Z9

1. Allow all photos and confirm the suggested screenshot folder. Only test with an old disposable screenshot. Tap the month label to reach its date.
2. Tap the image, select Move, enable Compare SHA-256 and type a test collection name. Review the destination before approving. Check capture, added and modified dates, ID, filename, bytes, dimensions and hash. Generation and folder may change.
3. Check the same image in the global timelines in OriginOS Gallery, Google Photos, the Android picker, WhatsApp, Instagram and Discord. A new album being listed first is separate from an old image surfacing as recent.
4. If results are acceptable, test another disposable image into the same collection, a move between collections, and a return to Unsorted. Test long-press multi-select with disposable images only. Check denial and filename conflicts.
5. Reboot manually and check the timelines again. Record any unexpected ordering and relevant report values before another move replaces the report.

## Pending

No emulator testing. Device behavior, permission prompts, folder moves and picker ordering need real-phone verification. If ordering changes, discuss the results before extending the storage model. Room, tags, review sessions, trash, backup, full navigation and release profiling are later milestones in [SPEC.md](SPEC.md).
