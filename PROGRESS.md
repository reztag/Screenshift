# Screenshift progress

## 0.5.1 • Navigation and Settings

- Removed the white shader highlights and both bright strokes. Restored the darker blurred navigation surface and retained hold-and-glide switching.
- Grouped Settings into Appearance, Gallery and Backup & restore. The footer reads the installed version from Android. The live accent and gallery density controls remain available.
- [Settings preview](releases/settings-0.5.1.png) and [four navigation concepts](releases/navigation-options.png) use synthetic content. The concepts show potential alternatives to glass.

## 0.5.0 • Full-screen review and Library layouts

- Grouped the review orders under Unsorted. Decisions use buttons, with zoom and pan reserved for inspecting the screenshot. The Gallery selection toolbar now has three connected actions.
- Added live hue preview and a persistent Library grid or list preference.
- Added a cached refraction effect on Android 13 and newer, with blur on Android 12 and a tinted fallback on earlier devices. Only the navigation backdrop is filtered. Real-world scrolling performance still needs device feedback.

## 0.4.0 • Review and selection

- Compact selection actions with visible labels and a separate Clear button. Removed the review shortcut and Compare nearby.
- Added a Shuffle unsorted deck and a separate random viewer across collections. Updated the gallery navigation overlay and the thumbnail transition during predictive back.
- Retained optional single-file SHA-256 verification. Successful moves show a short confirmation. The old detailed report is removed on upgrade.

## 0.3.0 • Gallery and viewer redesign

- Simplified the gallery to two header rows. Added a collection sheet, visual grid density chooser, swipeable Library pages and press-and-glide navigation.
- Viewer motion uses the current thumbnail bounds. Controls have their own space. Tap the date for details or use Open in for an Android read-only view intent.
- Inspected synthetic previews, built the personal APK, verified its signature and alignment and installed over 0.2.1 on the iQOO. Gesture feel, thumbnail return after paging and third-party viewer behavior await owner review. No automated media interactions.

## 0.2.1 • Motion and predictive back

- Added predictive back to viewer, comparison, folder picker, review and pending trash. Search, folder filters and selection respond to back progress. Navigation Compose handles tab transitions.
- Added animated zoom, viewer controls, grid placement, library switching, review swipe feedback and progress transitions. Diagnostics and media operations are unchanged.
- Built both variants and verified signing and alignment. All 18 host tests passed. Lint reported zero errors, 12 update suggestions and one API-level notice for the Android 13+ back flag.
- Installed over 0.2.0 on the physical iQOO I2302. The owner is testing gestures and pacing manually. No emulator or automated phone interactions with media.

## 0.2.0 • Personal build

The user confirmed that moves in 0.1.1 succeeded and older screenshots did not resurface as new in the tested Meta apps or Discord. That prototype is preserved at the local Git tag `v0.1.1-device-tested`.

- Gallery now includes live timeline scrubbing, pinch and menu density controls (3–6 columns), unified search, multi-select, zoomable paging and sharing.
- Library supports named folders, pin reordering and replacement, tag editing, backups, dark accent customization and an AMOLED option.
- Organize supports persistent review passes, gestures, queued filing, undo, nearby comparison, pending deletion and Android trash. Only the most recent move report is retained. Diagnostics remain available on request.
- Each confirmed root has a compressed Room record written on a serial IO queue. The selected root and latest diagnostics use DataStore. The media list comes from MediaStore. Marked or queued files are rechecked against their snapshots. Same-volume moves update only RELATIVE_PATH.
- A synthetic JVM test covered 6,000 shots, 100 collections, 150 tags and 18,000 associations. The compressed organization payload was 148,096 bytes. This excludes SQLite pages, WAL, images, cache and the APK. The separate timeline test indexes 12,000 entries.
- Static Compose renders used synthetic images. No emulator. The current implementation refreshes scoped metadata on resume and coalesced events. It does not maintain an incremental full-library index.
- Updated the physical iQOO I2302 from 0.1.1 to 0.2.0 in place. ADB reported a 1,390 ms cold start, and the running app exposed the Organize controls. Room opened. A short sample showed 4 janky frames in 206 and 185,760 KiB PSS. This includes startup and is not a sustained scrolling benchmark.
- Both variants built. All 16 host tests passed. Lint had zero errors and 12 dependency update suggestions. The personal APK is 4,059,264 bytes, signed and aligned. No automated media changes were performed.

## Physical verification still needed

1. Check that the chosen root survives. Review grid behavior during pinch and active scrubbing, including a filtered gallery.
2. Create a collection, tag a disposable image and back up metadata. Reopen, restore, and check the associations. Close and resume a shuffle pass.
3. Queue disposable moves. Test denial, retry, a duplicate name and a return to Unsorted. Check the brief confirmation and third-party picker order again.
4. Mark one disposable item, undo and check that it stayed put. Only with the owner's consent, test Android trash and recovery.
5. Measure startup, frame times, actual storage and bulk operation latency on the iQOO. Check partial access, revoked permission and external moves. No bulk tests on real photos without permission.

Build instructions and usage are in [README.md](README.md). The original roadmap is in [SPEC.md](SPEC.md).
