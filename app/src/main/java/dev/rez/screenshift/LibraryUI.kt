package dev.rez.screenshift

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.core.content.edit
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal fun collectionPaths(root: Root, items: List<Shot>, org: Org): List<String> =
    (items.map { it.path } + org.folders).asSequence()
        .filter { it != root.path && it.startsWith(root.path) && Root.supported(it) }
        .distinct().sortedWith(String.CASE_INSENSITIVE_ORDER).toList()

private enum class CollectionOrder(val label: String) {
    Name("Name"), Recent("Recent activity"), Count("Screenshot count")
}

private data class CollectionCard(val path: String, val count: Int, val cover: Shot?, val activity: Long)

internal val libraryScrollPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 90.dp)

@Composable
fun LibraryScreen(s: GalleryState, vm: GalleryViewModel, openSettings: () -> Unit) {
    val context = LocalContext.current
    val layoutPrefs = remember(context) { context.getSharedPreferences("library_layout", Context.MODE_PRIVATE) }
    var showGrid by remember(layoutPrefs) { mutableStateOf(layoutPrefs.getBoolean("collections_grid", false)) }
    LibraryContent(s, vm, showGrid, openSettings) {
        showGrid = !showGrid
        layoutPrefs.edit { putBoolean("collections_grid", showGrid) }
    }
}

@Composable
internal fun LibraryContent(s: GalleryState, vm: GalleryViewModel, showGrid: Boolean,
                            openSettings: () -> Unit, toggleLayout: () -> Unit) {
    val root = s.root ?: return
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(root) { mutableStateOf("") }
    var tagQuery by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(CollectionOrder.Name) }
    var create by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<CollectionCard?>(null) }
    var remove by remember { mutableStateOf<CollectionCard?>(null) }
    var replacePin by remember { mutableStateOf<String?>(null) }
    val folders = remember(root, s.items, s.org.folders, s.org.collectionActivity) {
        val grouped = s.items.groupBy { it.path }
        collectionPaths(root, s.items, s.org).map { path ->
            val shots = grouped[path].orEmpty()
            val cover = shots.minWithOrNull(latestFirst)
            val activity = s.org.collectionActivity[path] ?: 0L
            CollectionCard(path, shots.size, cover, maxOf(cover?.time ?: 0L, activity))
        }
    }
    val byPath = remember(folders) { folders.associateBy { it.path } }
    val pins = s.org.pins.mapNotNull(byPath::get)
    val ordered = remember(folders, order) {
        when (order) {
            CollectionOrder.Name -> folders
            CollectionOrder.Recent -> folders.sortedByDescending { it.activity }
            CollectionOrder.Count -> folders.sortedByDescending { it.count }
        }
    }
    val matched = remember(ordered, root, query) {
        val term = query.trim()
        if (term.isEmpty()) ordered else ordered.filter { root.label(it.path).contains(term, ignoreCase = true) }
    }
    val fullAccess = s.access == Access.Full
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Library", Modifier.weight(1f), style = MaterialTheme.typography.displaySmall)
            Hint("Library settings") {
                FilledTonalIconButton(openSettings) { Icon(Icons.Rounded.Settings, "Library settings") }
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(CircleShape).background(colors.surfaceContainerHigh)
                .drawBehind {
                    val tabWidth = size.width / 2f
                    val progress = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    val pad = 4.dp.toPx()
                    val stretch = 8.dp.toPx() * (4f * progress * (1f - progress))
                    val x = tabWidth * progress + pad - stretch / 2f
                    val pillWidth = (tabWidth - pad * 2f + stretch).coerceAtLeast(0f)
                    val pillHeight = (size.height - pad * 2f).coerceAtLeast(0f)
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - x - pillWidth else x
                    drawRoundRect(
                        color = colors.secondaryContainer,
                        topLeft = Offset(left, pad),
                        size = Size(pillWidth, pillHeight),
                        cornerRadius = CornerRadius(pillHeight / 2f)
                    )
                }.selectableGroup()
        ) {
            Row(Modifier.fillMaxWidth()) {
                listOf("Collections", "Tags").forEachIndexed { index, label ->
                    val selected = pager.currentPage == index
                    Box(Modifier.weight(1f).height(44.dp).selectable(
                        selected = selected, role = Role.Tab,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } }
                    ), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant)
                    }
                }
            }
        }

        HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1) { page ->
            val tags = page == 1
            Column(Modifier.fillMaxSize()) {
                if (tags) {
                    LibraryTags(s, vm, tagQuery) { tagQuery = it }
                } else {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibrarySearch(query, { query = it }, "Find collections", Modifier.weight(1f))
                        Hint("Create collection") {
                            FilledIconButton({ create = true }, enabled = fullAccess, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Rounded.Add, "Create collection")
                            }
                        }
                    }
                    LazyVerticalGrid(
                        columns = if (showGrid) GridCells.Adaptive(136.dp) else GridCells.Fixed(1),
                        modifier = Modifier.weight(1f),
                        contentPadding = libraryScrollPadding,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (showGrid) 10.dp else 4.dp)
                    ) {
                        if (pins.isNotEmpty() && query.isBlank()) item(key = "pins", span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.padding(bottom = 12.dp)) {
                                LibrarySection("Pinned")
                                PinnedCollections(root, pins, vm::browse) { path, direction ->
                                    vm.change { org ->
                                        val visible = org.pins.filter(byPath::containsKey)
                                        val current = visible.indexOf(path)
                                        if (current == -1) return@change org
                                        val target = (current + direction).coerceIn(0, visible.lastIndex)
                                        val reordered = visible.toMutableList().apply { add(target, removeAt(current)) }
                                        val iterator = reordered.iterator()
                                        org.copy(pins = org.pins.map { if (it in byPath) iterator.next() else it })
                                    }
                                }
                            }
                        }
                        if (query.isBlank()) item(key = "unsorted", span = { GridItemSpan(maxLineSpan) }) {
                            val count = remember(s.items, root) { s.items.count { it.path == root.path } }
                            FolderRow("Unsorted", screenshotCount(count), highlight = true) { vm.browse(root.path) }
                        }
                        item(key = "collections-heading", span = { GridItemSpan(maxLineSpan) }) {
                            CollectionControls(order, { order = it }, showGrid, toggleLayout)
                        }
                        if (matched.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                            Text(if (query.isBlank()) "Create a collection to start filing screenshots." else "No matching collections.",
                                Modifier.padding(horizontal = 4.dp, vertical = 10.dp), color = colors.onSurfaceVariant)
                        }
                        itemsIndexed(matched, key = { _, folder -> folder.path }) { index, folder ->
                            val pinned = folder.path in s.org.pins
                            CollectionEntry(root, folder, pinned, fullAccess, showGrid, groupCorners(index, matched.size),
                                open = { vm.browse(folder.path) },
                                togglePin = {
                                    if (!pinned && s.org.pins.size >= 5) {
                                        replacePin = folder.path
                                    } else vm.change { org ->
                                        when {
                                            pinned -> org.copy(pins = org.pins - folder.path)
                                            folder.path in org.pins || org.pins.size >= 5 -> org
                                            else -> org.copy(pins = org.pins + folder.path)
                                        }
                                    }
                                },
                                rename = { rename = folder }, remove = { remove = folder })
                        }
                    }
                }
            }
        }
    }

    if (create || rename != null) {
        val source = rename?.path
        val dismiss = { create = false; rename = null }
        CollectionNameDialog(root, folders.map { it.path }, source, dismiss) { target ->
            dismiss()
            if (source == null) vm.change { it.copy(folders = it.folders + target) }
            else vm.renameFolder(source, target)
        }
    }
    remove?.let { folder ->
        val dismiss = { remove = null }
        AlertDialog(dismiss, title = { Text("Remove ${root.label(folder.path)}?") }, text = {
            Text(if (folder.count == 0) "Remove this empty collection?" else
                "Move ${screenshotCount(folder.count)} to Unsorted and remove the collection once it is empty.")
        }, dismissButton = { TextButton(dismiss) { Text("Cancel") } }, confirmButton = {
            TextButton({ dismiss(); vm.renameFolder(folder.path, root.path) }) {
                Text(if (folder.count == 0) "Remove" else "Move and remove")
            }
        })
    }
    replacePin?.let { target ->
        val dismiss = { replacePin = null }
        AlertDialog(dismiss, title = { Text("Replace a pin") }, text = {
            Column {
                Text("Choose a collection to unpin for ${root.label(target)}.")
                s.org.pins.forEach { path ->
                    TextButton({
                        vm.change { org ->
                            if (target in org.pins) org else org.copy(pins = org.pins.map { if (it == path) target else it })
                        }
                        dismiss()
                    }, Modifier.fillMaxWidth()) { Text(root.label(path), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }, confirmButton = { TextButton(dismiss) { Text("Cancel") } })
    }
}

@Composable
private fun CollectionControls(order: CollectionOrder, setOrder: (CollectionOrder) -> Unit,
                               showGrid: Boolean, toggleLayout: () -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { LibrarySection("Collections") }
        Box {
            Hint("Sort collections") {
                IconButton({ sortMenu = true }) { Icon(Icons.Rounded.Sort, "Sort collections") }
            }
            DropdownMenu(sortMenu, { sortMenu = false }) {
                CollectionOrder.entries.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(choice.label) },
                        onClick = { setOrder(choice); sortMenu = false },
                        trailingIcon = if (choice == order) {{ Icon(Icons.Rounded.Check, "Selected") }} else null
                    )
                }
            }
        }
        Hint(if (showGrid) "Switch to list" else "Switch to grid") {
            FilledTonalIconButton(toggleLayout) {
                if (showGrid) Icon(Icons.Rounded.ViewList, "Switch to collection list")
                else Icon(Icons.Rounded.GridView, "Switch to collection grid")
            }
        }
    }
}

@Composable
internal fun LibrarySearch(value: String, update: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    OutlinedTextField(value, update, modifier, singleLine = true, shape = CircleShape,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (value.isNotEmpty()) {{
            Hint("Clear search") {
                IconButton({ update("") }) { Icon(Icons.Rounded.Close, "Clear search") }
            }
        }} else null)
}

@Composable
internal fun LibrarySection(label: String) {
    Text(label, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

internal fun screenshotCount(count: Int) = if (count == 1) "1 screenshot" else "$count screenshots"

@Composable
private fun CollectionEntry(
    root: Root, folder: CollectionCard, pinned: Boolean, canManage: Boolean, grid: Boolean, listShape: RoundedCornerShape,
    open: () -> Unit, togglePin: () -> Unit, rename: () -> Unit, remove: () -> Unit
) {
    val label = root.label(folder.path)
    val colors = MaterialTheme.colorScheme
    val openCollection = Modifier.clickable(role = Role.Button, onClickLabel = "Open collection", onClick = open)
    val actions: @Composable () -> Unit = {
        CollectionActions(label, pinned, canManage && root.allows(folder.path), togglePin, rename, remove)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (grid) RoundedCornerShape(26.dp) else listShape,
        color = if (pinned) colors.secondaryContainer else colors.surfaceContainerHigh
    ) {
        if (grid) {
            Column(openCollection) {
                CollectionCover(folder.cover, Modifier.fillMaxWidth().padding(5.dp)
                    .aspectRatio(1.5f).clip(RoundedCornerShape(22.dp, 22.dp, 10.dp, 10.dp)))
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CollectionCaption(label, folder.count, pinned, Modifier.weight(1f).padding(vertical = 6.dp), compact = true)
                    actions()
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).then(openCollection)
                    .heightIn(min = 66.dp).padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CollectionCover(folder.cover, Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)))
                    CollectionCaption(label, folder.count, pinned, Modifier.weight(1f))
                }
                Box(Modifier.padding(end = 4.dp)) { actions() }
            }
        }
    }
}

@Composable
private fun CollectionActions(label: String, pinned: Boolean, canManage: Boolean, togglePin: () -> Unit,
                              rename: () -> Unit, remove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Hint("Options for $label") {
            IconButton({ menu = true }) {
                Icon(Icons.Rounded.MoreVert, "Options for $label", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(if (pinned) "Unpin collection" else "Pin collection") }, { menu = false; togglePin() })
            if (canManage) {
                DropdownMenuItem({ Text("Rename") }, { menu = false; rename() })
                DropdownMenuItem({ Text("Remove") }, { menu = false; remove() })
            }
        }
    }
}

@Composable
private fun CollectionCaption(label: String, count: Int, pinned: Boolean, modifier: Modifier = Modifier,
                              compact: Boolean = false, maxTitleLines: Int = 2) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, Modifier.weight(1f),
                style = if (compact) type.titleSmall.copy(fontWeight = FontWeight.SemiBold) else type.titleMedium,
                maxLines = maxTitleLines, overflow = TextOverflow.Ellipsis)
            if (pinned) Icon(Icons.Rounded.Star, "Pinned", Modifier.size(14.dp), tint = colors.primary)
        }
        Text(screenshotCount(count), style = type.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun CollectionCover(cover: Shot?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.folder), null, Modifier.fillMaxSize(.68f), tint = colors.tertiary)
        if (cover != null) {
            AsyncImage(cover.thumbnailRequest(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun PinnedCollections(root: Root, folders: List<CollectionCard>, open: (String) -> Unit,
                              move: (String, Int) -> Unit) {
    val cardWidth = 136.dp
    val gap = 8.dp
    val step = with(LocalDensity.current) { (cardWidth + gap).toPx() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val haptic = LocalHapticFeedback.current
    val reorder by rememberUpdatedState(move)
    var dragged by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
        itemsIndexed(folders, key = { _, folder -> folder.path }) { index, folder ->
            val label = root.label(folder.path)
            val isDragged = dragged == folder.path
            Surface(Modifier.zIndex(if (isDragged) 1f else 0f).offset {
                IntOffset(if (isDragged) dragOffset.roundToInt() else 0, 0)
            }.width(cardWidth).animateItem(), shape = RoundedCornerShape(20.dp),
                color = if (isDragged) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column {
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open collection") {
                        open(folder.path)
                    }) {
                        CollectionCover(folder.cover, Modifier.fillMaxWidth().height(76.dp))
                        CollectionCaption(label, folder.count, pinned = false,
                            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                            compact = true, maxTitleLines = 1)
                    }
                    if (folders.size > 1) {
                        Box(Modifier.fillMaxWidth().height(44.dp).pointerInput(folder.path, index, folders.size, step, direction) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    dragged = folder.path
                                    dragOffset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset = (dragOffset + amount.x * direction)
                                        .coerceIn(-index * step, (folders.lastIndex - index) * step)
                                },
                                onDragEnd = {
                                    val hops = (dragOffset / step).roundToInt()
                                    dragged = null
                                    dragOffset = 0f
                                    if (hops != 0) reorder(folder.path, hops)
                                },
                                onDragCancel = { dragged = null; dragOffset = 0f })
                        }.semantics {
                            contentDescription = "Reorder $label. Hold and drag to move."
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction("Move earlier") { reorder(folder.path, -1); true })
                                if (index < folders.lastIndex) add(CustomAccessibilityAction("Move later") { reorder(folder.path, 1); true })
                            }
                        }, contentAlignment = Alignment.Center) {
                            Box(Modifier.width(32.dp).height(4.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
                        }
                    } else Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun CollectionNameDialog(root: Root, paths: List<String>, source: String?, close: () -> Unit,
                                 save: (String) -> Unit) {
    var input by rememberSaveable(source) { mutableStateOf(source?.let(root::label).orEmpty()) }
    val name = input.trim()
    val target = root.path + name + "/"
    val duplicate = paths.any { it != source && it.equals(target, ignoreCase = true) }
    val error = when {
        name.isEmpty() -> null
        !validName(name) -> "Use a folder name without slashes, special characters or leading dots."
        duplicate -> "A collection with this name already exists."
        else -> null
    }
    AlertDialog(close, title = { Text(if (source == null) "New collection" else "Rename collection") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("Collection name") },
                singleLine = true, isError = error != null,
                supportingText = error?.let { message -> { Text(message) } })
            if (source == null) Text("Android creates the folder on the first move.", style = MaterialTheme.typography.bodySmall)
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } }, confirmButton = {
        TextButton({ save(target) }, enabled = error == null && name.isNotEmpty() && target != source) {
            Text(if (source == null) "Create" else "Rename")
        }
    })
}
