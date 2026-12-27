# Screenshift progress

## 0.2.0 • Personal build

The user confirmed that moves in 0.1.1 succeeded and older screenshots did not resurface as new in the tested Meta apps or Discord. That prototype is preserved at the local Git tag `v0.1.1-device-tested`.

- Gallery now includes live timeline scrubbing, pinch and menu density controls (3–6 columns), unified search, multi-select, zoomable paging and sharing.
- Library supports named folders, pin reordering and replacement, tag editing, backups, dark accent customization and an AMOLED option.
- Organize supports persistent review passes, gestures, queued filing, undo, nearby comparison, pending deletion and Android trash. Only the most recent move report is retained. Diagnostics remain available on request.
- Each confirmed root has a compressed Room record written on a serial IO queue. The selected root and latest diagnostics use DataStore. The media list comes from MediaStore. Marked or queued files are rechecked against their snapshots. Same-volume moves update only RELATIVE_PATH.
- A synthetic JVM test covered 6,000 shots, 100 collections, 150 tags and 18,000 associations. The compressed organization payload was 148,096 bytes. This excludes SQLite pages, WAL, images, cache and the APK. The separate timeline test indexes 12,000 entries.
- Static Compose renders used synthetic images. No emulator. On-device review of this version, performance profiling and system permission behavior are pending. The current implementation refreshes scoped metadata on resume and coalesced events. It does not maintain an incremental full-library index.

## Physical verification still needed

1. Update the existing app in place. Check that the chosen root and existing report survive. Review grid behavior during pinch and active scrubbing, including a filtered gallery.
2. Create a collection, tag a disposable image and back up metadata. Reopen, restore, and check the associations. Close and resume a shuffle pass.
3. Queue disposable moves. Test denial, retry, a duplicate name and a return to Unsorted. Verify the report and third-party picker order again.
4. Mark one disposable item, undo and check that it stayed put. Only with the owner's consent, test Android trash and recovery.
5. Measure startup, frame times, actual storage and bulk operation latency on the iQOO. Check partial access, revoked permission and external moves. No bulk tests on real photos without permission.

Build instructions and usage are in [README.md](README.md). The original roadmap is in [SPEC.md](SPEC.md).
