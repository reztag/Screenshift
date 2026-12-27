
# Project Specification — Native Android Screenshot Organizer

## 1. Project overview

Build a complete, production-quality, fully native Android application for organizing, browsing, searching and gradually decluttering a large personal collection of screenshots.

This is a personal-use application. Prioritize functionality, beautiful design, performance, privacy and efficient storage.

The application should feel like a polished first-party Android application using Google's latest Material 3 Expressive design language.

The application name is **Screenshift**.

### Target device

| Specification | Details |
|---|---|
| Device | iQOO Z9 |
| Operating system | OriginOS 6 |
| RAM | 8 GB |
| Storage | 128 GB |
| Storage technology | UFS 2.2 |
| Existing screenshots | Approximately 6,000 |
| Expected collections | 100+ |
| Expected tags | 150+ |

Design for continued library growth beyond these numbers.

### Primary objectives

- Organize screenshots into physical folders.
- Preserve original screenshot timestamps wherever technically possible.
- Support multiple tags per screenshot.
- Make finding old screenshots exceptionally easy.
- Allow gradual, casual organization of thousands of screenshots.
- Delete redundant screenshots during review.
- Minimize additional storage consumption.
- Provide a beautiful, fluid native Android experience.

---

# 2. Technology stack

Use the following architecture and technologies.

| Component | Technology |
|---|---|
| Programming language | Kotlin |
| UI framework | Jetpack Compose |
| Design system | Material 3 Expressive |
| Local database | Room |
| Media operations | Android MediaStore |
| Image loading | Coil 3 |
| Asynchronous operations | Kotlin Coroutines |
| Reactive state | StateFlow and Flow |
| Preferences | DataStore |
| Navigation | AndroidX Compose Navigation |
| Architecture | MVVM with repository layer |
| Build system | Gradle Kotlin DSL |
| Dependency management | Version catalog |
| Minimum SDK | Android 11, API 30 |
| Target SDK | Latest compatible stable Android SDK |

Use current compatible library versions. Check the installed Android SDK, Gradle, JDK and Kotlin versions before configuring the project.

Use the appropriate Material 3 Expressive APIs available in the selected Compose version. Isolate experimental APIs where necessary.

### Architectural preferences

- Single-activity architecture.
- Clear separation of UI, data and storage operations.
- Lifecycle-aware state collection.
- Unidirectional data flow.
- Modular, maintainable code without excessive abstraction.
- Offline-first operation.
- Local image processing.
- No account requirement.
- No advertisements or analytics.
- No internet permission required for normal operation.
- No cloud dependencies.
- No background services that continuously consume resources.

Deliver a genuinely native Android application. Avoid WebViews, React Native, Flutter and web-based wrappers.

---

# 3. Storage architecture — CRITICAL

## 3.1 Physical collections and virtual tags

Use a hybrid organization model.

**Collections are physical subfolders. Tags are database relationships.**

Detect the device's actual screenshot directory through MediaStore. Common examples include:

```text
Pictures/Screenshots/
DCIM/Screenshots/
```

Allow the user to confirm the detected screenshot root or select another supported root.

The intended structure is:

```text
Internal Storage/
└── Pictures/
    └── Screenshots/
        ├── Finance/
        ├── Memes/
        ├── Shopping/
        ├── Conversations/
        ├── Study/
        ├── Travel/
        ├── Reference/
        ├── Technology/
        ├── ...other collections
        │
        ├── Screenshot_001.png
        ├── Screenshot_002.png
        └── ...unsorted screenshots
```

### Organization rules

- Screenshots directly inside the screenshot root are **Unsorted**.
- Each physical subfolder represents a collection.
- Each screenshot belongs to one physical collection at a time.
- Screenshots may have unlimited user-defined tags.
- Adding tags alone leaves a screenshot in Unsorted.
- Moving a screenshot back to Unsorted returns it to the screenshot root.
- All Screenshots includes the root and its collection subfolders.
- Existing subfolders should be discovered automatically.
- New screenshots should appear automatically when detected.
- Preserve original filenames, resolution, compression and file contents.
- Never create additional full-resolution copies for organizational purposes.

Use a single level of user-created collection folders beneath the screenshot root for the first release. Support browsing existing deeper paths without flattening them automatically.

## 3.2 Timestamp preservation — highest technical priority

The user has observed that copying or moving older screenshots can cause them to appear at the top of third-party media pickers, even when their original gallery still displays them chronologically.

This particularly affects:

- Instagram
- WhatsApp
- Discord
- Other media-picking interfaces

The application should minimize this behaviour.

### Required implementation approach

For same-volume physical moves, update the existing MediaStore item's `RELATIVE_PATH`.

Conceptual implementation:

```kotlin
val values = ContentValues().apply {
    put(
        MediaStore.MediaColumns.RELATIVE_PATH,
        destinationRelativePath
    )
}

val updatedRows = contentResolver.update(
    imageUri,
    values,
    null,
    null
)
```

Use the correct existing volume-specific media URI.

### File operation requirements

- Use the existing MediaStore entry for same-volume moves.
- Keep collections within the selected screenshot root.
- Avoid copy-and-delete fallbacks.
- Avoid rewriting image contents.
- Avoid unnecessary EXIF modification.
- Preserve the original filename.
- Detect filename collisions before moving.
- Ask the user how to resolve collisions without silently overwriting files.
- Handle Android write authorization through supported MediaStore APIs.
- Use `MediaStore.createWriteRequest()` for grouped authorization when applicable.
- Handle permission denial, partial access and cancellation gracefully.
- Avoid requesting broad all-files access unless a demonstrated technical requirement emerges.
- Handle partial operation failures without corrupting database associations.
- Re-query affected media entries after operations.

### Technical research already completed

The previous Codex session inspected the actual source code of ReFra, Aves discussions and Android's MediaProvider.

Study these references before implementing storage operations.

**ReFra**

- [Repository](https://github.com/IacobIonut01/ReFra)
- [MediaRepositoryImpl.kt — moveMedia implementation](https://github.com/IacobIonut01/ReFra/blob/2da96cd815158984fc9eed3b2bf794d56d88457a/app/core/data/src/androidMain/kotlin/com/dot/gallery/data/repository/MediaRepositoryImpl.kt#L770-L825)
- [ContentResolverExt.kt — updateMedia implementation](https://github.com/IacobIonut01/ReFra/blob/2da96cd815158984fc9eed3b2bf794d56d88457a/app/core/data/src/androidMain/kotlin/com/dot/gallery/core/util/ext/ContentResolverExt.kt#L504-L539)
- [MediaStoreDirectoryPolicy.kt](https://github.com/IacobIonut01/ReFra/blob/2da96cd815158984fc9eed3b2bf794d56d88457a/app/core/domain/src/commonMain/kotlin/com/dot/gallery/domain/util/MediaStoreDirectoryPolicy.kt#L14-L34)

**Aves Gallery**

- [Issue #2144 — Move images by updating RELATIVE_PATH](https://github.com/deckerst/aves/issues/2144)
- [Issue #2395 — Semantic separation of date added from date created](https://github.com/deckerst/aves/issues/2395)

**Android**

- [MediaStore documentation](https://developer.android.com/reference/android/provider/MediaStore)
- [MediaColumns documentation](https://developer.android.com/reference/android/provider/MediaStore.MediaColumns)
- [Android 16 MediaProvider implementation](https://android.googlesource.com/platform/packages/providers/MediaProvider/+/refs/heads/android16-release/src/com/android/providers/media/MediaProvider.java)
- [Accessing shared media](https://developer.android.com/training/data-storage/shared/media)

The Android reference implementation uses `Os.rename()` for qualifying same-volume movements. This generally preserves file contents and modification time. Manufacturer-specific behaviour and third-party sorting still require testing.

Use these repositories as technical references and respect their licenses.

---

# 4. Initial development milestone — manual timestamp testing

**Implement this milestone before investing heavily in the rest of the application's storage-dependent features.**

Build an initial installable development APK containing:

- Media permissions.
- Screenshot directory detection.
- Basic screenshot gallery.
- Screenshot selection.
- Collection folder creation.
- Moving screenshots using `RELATIVE_PATH`.
- Moving screenshots back to the root.
- A temporary developer information panel.

The developer panel should display before-and-after values for:

| Property | Verification |
|---|---|
| `DATE_TAKEN` | Original capture date |
| `DATE_ADDED` | MediaStore insertion date |
| `DATE_MODIFIED` | Filesystem modification date |
| `_ID` | Media identity |
| `GENERATION_MODIFIED` | Media metadata change tracking |
| `RELATIVE_PATH` | Actual folder location |
| `DISPLAY_NAME` | Filename |
| `SIZE` | File size |
| Dimensions | Resolution |

Display raw values alongside human-readable timestamps. Allow optional checksum comparison for individual test images.

### Manual testing workflow

The user will install the APK on their iQOO Z9 and manually test the following:

1. Move an older disposable screenshot into a newly created collection.
2. Move another screenshot into an existing collection.
3. Move a screenshot between collections.
4. Move it back into the screenshot root.
5. Move multiple screenshots together.
6. Restart the device and inspect the results.

Check the resulting order in:

- OriginOS Gallery
- Google Photos
- WhatsApp
- Instagram
- Discord
- Android system photo picker

Distinguish between a newly created album appearing first in an album list and an old screenshot appearing first in a global media timeline. The second behaviour is the primary concern.

The user prefers manual compatibility testing during development.

Avoid building an automated compatibility system or virtual-collection fallback at this stage. If physical moves produce unacceptable results, discuss the findings with the user before redesigning the storage architecture.

---

# 5. Design language and visual experience

## 5.1 Material 3 Expressive

Create a visually distinctive, polished application following Google's modern **Material 3 Expressive** design system.

References:

- [Material 3 in Jetpack Compose](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [Material Design](https://m3.material.io/)
- [Material MotionScheme](https://developer.android.com/reference/kotlin/androidx/compose/material3/MotionScheme)
- [Androidify — building delightful interfaces with Compose](https://android-developers.googleblog.com/2025/05/androidify-building-delightful-ui-with-compose.html)

### Visual principles

- Content-first gallery experience.
- Edge-to-edge layouts.
- Generous, intentional use of rounded shapes.
- Expressive but readable typography.
- Proper tonal surface hierarchy.
- Rounded search fields.
- Material Symbols or equivalent native vector icons.
- Dynamic wallpaper-based colors.
- Customizable seed color.
- Dark mode only, including startup and system bars, regardless of the device theme.
- Use Material 3 Expressive across every screen. Apply the [component guidance](https://m3.material.io/blog/building-with-m3-expressive) and [Google Design research](https://design.google/library/expressive-material-design-google-research) to action placement, contrast, grouping, shapes and motion.
- Optional AMOLED black theme.
- Consistent spacing and visual hierarchy.
- Native Android predictive back behaviour.
- Correct handling of system bars, gestures and display cutouts.

Use Roboto Flex or an appropriate native Material typeface where compatible.

Avoid excessive gradients, unnecessary decorative elements, repetitive cards, visual clutter and generic dashboard interfaces.

### Motion and interaction

Use Material Expressive motion thoughtfully for:

- Opening and closing screenshots.
- Selecting items.
- Changing tabs.
- Opening collection selectors.
- Applying tags.
- Expanding search.
- Filing screenshots.
- Undoing actions.
- Showing contextual toolbars.

Include subtle haptic feedback where appropriate.

Keep scrolling responsive and respect system animation and accessibility preferences.

## 5.2 Main navigation

Use three primary destinations.

| Gallery | Organize | Library |
|---|---|---|
| All Screenshots | Random review | Pinned collections |
| Unsorted filter | Chronological review | All collections |
| Search | Resume previous review | Tags |
| Date scrollbar | Nearby comparison | Collection management |
| Multi-select | Pending deletion | Settings |

Use a Material 3 Expressive floating navigation bar or equivalent native navigation component.

Default launch destination should be Gallery. Preserve the user's previous browsing position and active filters where practical.

---

# 6. Gallery screen

The Gallery is the primary browsing experience.

### Core features

- Chronologically sorted thumbnail grid.
- Newest screenshots first.
- All and Unsorted filters.
- Search bar.
- Four columns by default on the target device.
- Adjustable grid density.
- Pinch-to-change grid density.
- Fast scrolling.
- Multi-selection.
- Long-press selection.
- Bulk collection assignment.
- Bulk tag assignment.
- Bulk deletion marking.
- Restore scroll position when returning from the image viewer.

Use a stable chronological ordering with `DATE_TAKEN` as the preferred date and `DATE_MODIFIED` as the fallback. Handle missing dates and equal timestamps consistently.

## 6.1 Date-aware fast scrollbar

The user has supplied two visual reference screenshots. Follow their interaction patterns while creating an original Material 3 Expressive implementation.

### Reference A

- Large, readable floating date bubble.
- Positioned to the left of the user's finger.
- Right-edge drag handle.
- Clear, high-contrast date text.

### Reference B

- Compact sticky month/year indicator.
- Year markers along the right side.
- A smaller floating month/year bubble beside the handle.
- Timeline-style navigation through many years.

### Intended behaviour

| Interaction | Result |
|---|---|
| Normal scrolling | Floating month/year indicator |
| Fast dragging | Year markers and month/year bubble |
| Slow dragging | Exact day, month and year |
| Release | Bubble fades away |
| Tap month indicator | Open month/year jump picker |
| Select a month | Jump directly to that period |

Example display formats:

```text
July 2025
Jul 2025
18 Jul 2025
```

Additional requirements:

- Keep the date visible beside the thumb.
- Provide a comfortable drag target of approximately 48dp.
- Prevent collisions with system edge gestures.
- Allocate timeline space according to screenshot distribution.
- Avoid overlapping year labels.
- Calculate target dates from lightweight metadata.
- Keep date feedback responsive during rapid scrolling.
- Avoid decoding every intermediate thumbnail while dragging.
- Support scrolling within filtered collections and tags.

Implementation references:

- [Compose Fast Scroll](https://github.com/jahirxtrap/composefastscroll)
- [Nextcloud fast-scroll implementation](https://github.com/nextcloud/android/pull/9985)
- [Nextcloud month timeline](https://github.com/nextcloud/android/pull/10050)
- [Now in Android scrollbar implementation](https://github.com/android/nowinandroid/pull/722)

Evaluate existing components for suitability before introducing dependencies.

---

# 7. Screenshot viewer

Opening a screenshot should provide a clean, immersive viewer.

### Features

- Fullscreen image display.
- Pinch-to-zoom.
- Double-tap zoom.
- Horizontal navigation between screenshots in the current browsing context.
- Swipe down to dismiss.
- Toggle controls by tapping the image.
- Original filename.
- Date and time.
- File size.
- Resolution.
- Current collection.
- Applied tags.
- Share through Android's native share sheet.
- Move to collection.
- Edit tags.
- Mark for deletion.
- Compare nearby screenshots.

Hide secondary metadata behind an expandable details panel to preserve viewing space.

Support very tall scrolling screenshots without decoding unnecessarily large full-resolution bitmaps.

---

# 8. Collections

Collections are actual folders underneath the selected Screenshots directory.

### Features

- Create a collection.
- Rename a collection.
- Open a collection.
- Move screenshots between collections.
- Move screenshots back into Unsorted.
- Search collection names.
- Display screenshot counts.
- Show representative thumbnail covers.
- Manage empty collections.
- Sort alphabetically, by recent activity or by item count.

Renaming or removing a physical collection must preserve its screenshots and metadata associations. For collection removal, provide a safe option to return contents to Unsorted before removing the empty folder.

## 8.1 Pinned collections

Allow a maximum of **five pinned collections**.

- Display pinned collections prominently at the top of Library.
- Show pinned collections first in filing interfaces.
- Allow drag-and-drop reordering.
- Allow unpinning.
- When pinning a sixth collection, prompt the user to choose a replacement.

The pinned collection shortcuts should make frequently used categories accessible with minimal interaction.

---

# 9. Tags

Tags are virtual labels stored entirely in Room.

Support:

- Multiple tags per screenshot.
- Creating tags.
- Renaming tags.
- Deleting tags.
- Optional tag colors.
- Searching tags.
- Viewing screenshots associated with a tag.
- Bulk tagging.
- Recently used tag suggestions.
- Autocomplete during tag entry.

Deleting a tag removes its associations while preserving the screenshots.

### Example

```text
Screenshot:
Screenshot_20250818_204200.png

Collection:
Finance

Tags:
#important
#receipt
#amazon
#2025
```

A screenshot can be organized by topic through its physical collection and retrieved through any associated tag.

---

# 10. Unified search

Provide a prominent, expandable search bar accessible from Gallery.

Search across:

- Original filenames.
- Collection names.
- Tag names.

Support partial, case-insensitive matching.

### Example

Searching for `travel` might produce:

```text
Collections
    Travel                         163

Tags
    #travel                         89
    #travel-planning                25

Screenshots
    Screenshot_Travel_202505.png
    TravelBooking.png
```

### Search behaviour

- Update results as the user types.
- Group matching collections, tags and filenames.
- Support filtering to Unsorted.
- Allow search within the currently open collection.
- Allow multiple tag filters.
- Support date-range filtering.
- Preserve the query when returning from an image.
- Provide clear empty states and filter-reset controls.

For approximately 6,000 screenshots, begin with lightweight metadata-based search. Introduce a dedicated full-text index only if profiling demonstrates a need.

OCR, semantic search and on-device AI are outside the initial release.

---

# 11. Organize screen

This is one of the application's most important features.

The user wants to gradually organize thousands of existing screenshots during short periods of free time.

The experience should feel effortless, allowing someone to organize a few screenshots, close the application and continue later.

## 11.1 Random review

Provide a prominent **Surprise me** or **Shuffle unsorted** action.

### Behaviour

- Select screenshots from the Unsorted pool.
- Display one screenshot at a time.
- Shuffle without repetition during a review pass.
- Remember review progress across application restarts.
- Exclude screenshots already filed into collections.
- Exclude screenshots pending deletion.
- Allow skipped screenshots to return during a subsequent pass.
- Include newly discovered unsorted screenshots.
- Resume unfinished sessions.
- Allow the user to restart a shuffle explicitly.

Use lightweight database IDs and a persisted shuffle order or equivalent efficient mechanism.

Avoid loading image contents into the randomization data structure.

## 11.2 Additional review modes

- Newest first.
- Oldest first.
- Continue previous session.
- Review selected screenshots from Gallery.

## 11.3 Review interface

Suggested structure:

```text
┌──────────────────────────────────┐
│ Close     Random Review     Undo │
│           4,200 unsorted         │
│                                  │
│    ┌────────────────────────┐    │
│    │                        │    │
│    │                        │    │
│    │    Screenshot preview  │    │
│    │                        │    │
│    │                        │    │
│    └────────────────────────┘    │
│                                  │
│  18 July 2025 · 8:42 PM          │
│  Screenshot_20250718...png       │
│                                  │
│  Finance    Memes    Shopping    │
│  Study      Chats    More        │
│                                  │
│  Add tags          Compare       │
│                                  │
│  Delete       Skip       Next    │
│                                  │
│  12 marked · 18.4 MB     Review  │
└──────────────────────────────────┘
```

This wireframe communicates functionality. Apply original Material 3 Expressive design styling.

### Gestures

| Gesture | Action |
|---|---|
| Swipe left | Mark for deletion |
| Swipe right | Skip |
| Swipe up | Open collection picker |
| Tap pinned collection | Assign and advance |
| Double tap | Zoom |
| Tap Undo | Reverse previous decision |

Provide visible controls for all essential gestures.

Keep ordinary gallery navigation and review-mode gestures distinct.

### Physical move authorization

Where Android would otherwise interrupt every filing action with a permission dialog, queue the user's decisions and request grouped authorization when applying the session.

Clearly indicate pending physical moves. Persist queued decisions, handle cancellation and update collection membership consistently after successful operations.

## 11.4 Nearby comparison

Provide a **Compare nearby** action.

Display screenshots captured within approximately five minutes of the current screenshot.

Allow the user to:

- Compare neighbouring screenshots.
- Expand the time window.
- Zoom images.
- Mark redundant screenshots.
- Keep preferred screenshots.
- Return to the same review position.

This feature should use capture timestamps and require minimal additional storage.

Automatic perceptual duplicate detection is outside the initial scope.

---

# 12. Deletion workflow

Use a two-stage deletion system.

### Stage one — Pending deletion

When the user marks a screenshot for deletion:

- Add a database reference to the pending deletion queue.
- Exclude it from active review sessions.
- Allow immediate undo.
- Preserve the file until confirmation.
- Persist the queue across application restarts.

Display the number of marked images and their combined file size.

### Stage two — Confirm deletion

Provide a dedicated review screen containing:

- Thumbnail grid of marked screenshots.
- Individual unmarking.
- Clear selection.
- Total file count.
- Estimated recoverable storage.
- Move to trash confirmation.

Use Android's `MediaStore.createTrashRequest()` for recoverable deletion.

Distinguish clearly between:

- Remove tag.
- Return to Unsorted.
- Remove collection.
- Move to trash.

Handle denied requests and partial results safely.

Avoid automatic permanent deletion.

---

# 13. Database and storage efficiency

Use Room for organization metadata.

### Suggested entities

| Entity | Purpose |
|---|---|
| Screenshot | Media identity and lightweight metadata |
| Collection | Folder identity and display preferences |
| Tag | Name and optional color |
| ScreenshotTag | Many-to-many relationships |
| ReviewSession | Current review state |
| ReviewItem | Shuffle order and review decisions |
| PendingDeletion | Marked screenshots |
| PendingMove | Queued physical operations |

Use stable internal identifiers with MediaStore volume and item ID mappings.

Handle external media changes, unavailable storage, reindexing, permission changes and missing files.

Use indexed relationships and Room transactions where appropriate.

### Storage targets

For approximately 6,000 screenshots, 100 collections, 150 tags and three tags per screenshot:

| Component | Target |
|---|---|
| Organization database | Approximately 1–3 MB where feasible |
| Full-resolution image duplication | Zero |
| Persistent thumbnail storage | Minimal |
| AI model storage | Zero |
| Additional image metadata writes | Zero during normal organization |

Treat database size as a benchmark target, not a guaranteed limit. Measure actual SQLite files, temporary WAL files, caches and total application storage separately.

Provide an export and restore feature for organization metadata, including tags, pins, preferences and screenshot associations.

Use filenames, relative paths, sizes and available dates to assist restoration when MediaStore IDs change. Require user resolution for ambiguous matches.

---

# 14. Performance requirements

The application must feel responsive on an iQOO Z9 with UFS 2.2 storage and 8 GB RAM.

### Gallery performance

- Use `LazyVerticalGrid` or an equivalent efficient native implementation.
- Keep lightweight metadata available for navigation.
- Decode thumbnails at the required display dimensions.
- Cancel obsolete thumbnail requests.
- Prefetch only nearby content.
- Use bounded image memory caching.
- Avoid large permanent disk caches.
- Use stable Compose item keys.
- Minimize unnecessary recomposition.
- Keep database queries and file operations off the main thread.
- Avoid repeated full-library rescans.
- Coalesce rapid MediaStore change notifications.
- Refresh incrementally where supported.
- Avoid expensive work for every scrollbar movement.

### Additional performance requirements

- Fast application startup.
- Responsive search.
- Smooth image transitions.
- Efficient handling of tall screenshots.
- Minimal idle battery consumption.
- No continuous background scanning.
- No unnecessary foreground services.
- Support efficient bulk operations.

Profile release-like builds with Android Macrobenchmark and Android Studio profiling tools.

Benchmark realistic libraries containing 6,000 screenshots and a larger dataset for scalability testing.

Measure startup time, scrolling frame overruns, memory consumption, database size, search responsiveness and bulk-move performance.

---

# 15. Design and feature references

Study these applications and repositories for interaction patterns and engineering approaches.

| Reference | Inspiration |
|---|---|
| Google Photos | Timeline navigation and date scrolling |
| OriginOS Gallery | Large floating date indicator |
| [ReFra](https://github.com/IacobIonut01/ReFra) | Native gallery architecture and file movement |
| [Aves](https://github.com/deckerst/aves) | Advanced filtering and metadata navigation |
| [Sponge](https://sponge.prismtree.com/) | Random review and resumable decluttering |
| [Slidebox](https://slidebox.co/) | One-at-a-time album assignment |
| [Shots Studio](https://github.com/AnsahMohammad/shots-studio) | Screenshot collections and tagging |
| [Fossify Gallery](https://github.com/FossifyOrg/Gallery) | Local Android gallery functionality |
| [Firefox ScreenshotGo](https://github.com/mozilla-tw/ScreenshotGo) | Unsorted screenshot workflow |

Create an original visual identity and implementation informed by these references.

---

# 16. Development roadmap

## Phase 1 — Technical foundation and timestamp prototype

- Inspect local development environment.
- Configure Android Studio project and dependencies.
- Establish native Compose application architecture.
- Implement media permissions.
- Detect screenshot directory.
- Display a basic gallery.
- Implement physical collection creation and moves.
- Add temporary timestamp diagnostics.
- Build a development APK.
- Conduct manual device testing with the user.

## Phase 2 — Design system and gallery

- Establish Material 3 Expressive theme.
- Implement primary navigation.
- Build the polished thumbnail gallery.
- Implement date-aware fast scrolling.
- Add month/year jump picker.
- Build the fullscreen viewer.
- Implement multi-selection.

## Phase 3 — Organization

- Implement Room database.
- Implement collections and collection management.
- Implement pinned collections.
- Implement tagging.
- Implement unified search and filters.
- Support metadata backup and restoration.

## Phase 4 — Review and decluttering

- Build random review.
- Implement persistent shuffle progress.
- Add chronological review.
- Add pinned filing shortcuts.
- Implement nearby comparison.
- Implement undo and skip.
- Implement pending deletion.
- Integrate Android trash.

## Phase 5 — Optimization and release

- Profile large screenshot libraries.
- Optimize thumbnail loading.
- Tune scrolling and animation performance.
- Test database migrations and recovery.
- Test permission revocation.
- Test external file changes.
- Test process death and session restoration.
- Polish the dark theme and optional AMOLED variant.
- Produce a stable, installable APK.

---

# 17. Definition of done

The application is considered complete when the user can:

- Browse 6,000 screenshots smoothly.
- Navigate rapidly across years using the date scrollbar.
- Find screenshots by filename, collection or tag.
- Create and manage 100 or more collections.
- Pin up to five collections.
- Manage 150 or more tags.
- Organize screenshots individually or in bulk.
- Review random unsorted screenshots without unnecessary repetition.
- Resume review after closing the application.
- Compare nearby screenshots.
- Remove unwanted screenshots through a recoverable deletion workflow.
- Preserve image contents and achieve the agreed timestamp behaviour.
- Back up and restore organization metadata.
- Use the complete application offline.
- Install and use the application independently of Android Studio.

---

# 18. Instructions for Codex

You are the primary Android engineer and product designer for this project.

Take ownership of implementation, architecture, debugging, Gradle configuration, dependency compatibility, performance and visual quality.

The user may have limited Android development experience. Explain important technical decisions in straightforward language.

### Working instructions

1. Inspect the local development environment and existing project files first.
2. Create the Android project if the directory is empty.
3. Save this specification as `SPEC.md` in the project root for continuity across Codex sessions.
4. Maintain a concise `PROGRESS.md` containing completed milestones, important decisions and outstanding issues.
5. Implement the application incrementally.
6. Build and verify each significant milestone.
7. Resolve compilation errors independently.
8. Use Android Studio, Gradle and ADB where available.
9. Provide installable development APKs for physical device testing.
10. Request user involvement when real-device interaction or meaningful product decisions require it.
11. Preserve the user's original screenshots during development.
12. Never perform bulk operations on the user's actual gallery during testing without explicit authorization.
13. Avoid unnecessary feature expansion.
14. Maintain the Material 3 Expressive visual direction throughout development.

**Begin with Phase 1 immediately.**

The first deliverable should be a functioning native Android development APK that demonstrates screenshot discovery, physical subfolder organization using MediaStore `RELATIVE_PATH`, and before-and-after timestamp inspection.

The user will manually evaluate the results on their iQOO Z9 before the remaining storage-dependent implementation is finalized.

