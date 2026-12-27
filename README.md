# Screenshift

An offline, dark-only Android screenshot organizer. Requires Android 11 or later. No network or all-files access. Organization data stays in the app unless you export it.

## Use the app

Tap a bottom tab or hold one until the haptic tick and glide across the bar to change sections.

- **Gallery** opens the folder you confirm. Tap the folder pill to filter collections. Pinch the grid or tap the grid icon for 3–6 columns. Drag the right handle to scrub live or tap the month to jump. Search by name, collection, tags or dates. Hold a thumbnail to select screenshots, then choose **Move**, **Tags** or **Trash**. Trash marks the selection for later confirmation. Tap **Clear** to exit selection.
- **Viewer** opens from the thumbnail. Swipe horizontally for adjacent images, pinch or double-tap to zoom, tap to hide controls and swipe down while unzoomed to close. Tap the date for details. The arrow leaving a square opens Android’s app chooser with temporary read access to this image. The paper plane shares it.
- **Organize** lets you choose Shuffle, Newest or Oldest for unsorted screenshots. Tap **Start review** or continue a previous pass. Tap the image to hide controls. Pinch or double-tap to zoom and drag to pan. Use **Move** or a pinned collection to queue a move, **Tags** to edit labels, **Skip** to advance and **Trash** to mark a screenshot. Undo reverses the last review decision before applying it. The overflow menu opens pending changes. **Random screenshot** opens a shuffled viewer across all collections, excluding items marked for trash. Browsing there leaves your review position alone.
- **Library** manages physical collections, pins and colored tags. Swipe between Collections and Tags or tap the tabs. Tap the grid or list icon next to the collection sort control to switch layouts. The choice stays on this phone. Long-press and drag a pin to reorder it. Use the gear for appearance, grid size, folder choice and backups. The custom accent previews as you drag and saves when you release the slider.

On Android phones with predictive back enabled, start an edge swipe to preview the previous screen. Slide back to the edge to cancel.

## Your files

Full photo access is required for physical changes. Collections are folders on the same storage volume. A new collection is remembered until the first move creates its folder. Android may leave an empty directory after a rename or removal. The app never recursively deletes folders. Existing deeper folders are browsable.

In Gallery, selecting Move asks for confirmation immediately. Review decisions wait in **Queued moves**. Android authorizes grouped changes of up to 2,000 images at once. Reopen the queue for remaining items. If an original changed or is no longer accessible, check it before removing and re-adding the decision. Matching filenames are skipped on request. There is no copy-and-delete fallback.

**Pending trash** is reversible. Nothing is trashed until you confirm in the app and Android. After that, recovery depends on the system gallery and its retention period. Screenshift has no permanent-delete operation.

For a single screenshot, turn on **Compare SHA-256** to check that the file contents match before and after the move. Screenshift briefly confirms successful moves and shows a warning if verification fails. It does not save a detailed move report. Other apps can choose their own sort order.

## Backups

Use **Library → Settings → Back up library metadata** before uninstalling. The JSON contains names, paths, file metadata, tags, pins, collections and preferences. Save it somewhere private. It contains no image bytes. Review history, pending moves and trash decisions stay on the original installation. Restore matches available screenshots in the chosen root, asks about uncertain matches, and merges labels without moving files.

## Build locally

Open the project in Android Studio with SDK 37 and the bundled JDK. On Windows run these commands from the project root.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assemblePersonal
adb install -r app\build\outputs\apk\personal\app-personal.apk
```

The optimized personal build uses this PC's local Android debug signing identity to allow updates over the prototype. Keep that key private and backed up. The APK can be installed independently of Studio. Use `assembleDebug` for the debuggable variant. Neither signing keys nor APKs are tracked by Git.

See [progress and verification](PROGRESS.md) and the [product specification](SPEC.md).
