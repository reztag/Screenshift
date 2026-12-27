package dev.rez.screenshift

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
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

@Composable
fun LibraryScreen(s: GalleryState, vm: GalleryViewModel) {
    val root = s.root ?: return
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var settings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(root) { mutableStateOf("") }
    var tagQuery by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(CollectionOrder.Name) }
    var sortMenu by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<CollectionCard?>(null) }
    var remove by remember { mutableStateOf<CollectionCard?>(null) }
    var replacePin by remember { mutableStateOf<String?>(null) }
    val folders = remember(root, s.items, s.org.folders, s.report) {
        val grouped = s.items.groupBy { it.path }
        val lastMoves = s.report?.items.orEmpty().asSequence().filter { it.moved }
            .mapNotNull { it.after?.path }.toSet()
        collectionPaths(root, s.items, s.org).map { path ->
            val shots = grouped[path].orEmpty()
            val cover = shots.minWithOrNull(latestFirst)
            val activity = if (path in lastMoves) s.report?.created ?: 0L else 0L
            CollectionCard(path, shots.size, cover, maxOf(cover?.time ?: 0L, activity))
        }
    }
    val byPath = remember(folders) { folders.associateBy { it.path } }
    val pins = s.org.pins.mapNotNull(byPath::get)
    val matched = remember(folders, root, query, order) {
        val matches = folders.filter { root.label(it.path).contains(query.trim(), ignoreCase = true) }
        when (order) {
            CollectionOrder.Name -> matches
            CollectionOrder.Recent -> matches.sortedByDescending { it.activity }
            CollectionOrder.Count -> matches.sortedByDescending { it.count }
        }
    }
    val fullAccess = s.access == Access.Full
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Library", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
            FilledTonalIconButton({ settings = true }) { Icon(Icons.Rounded.Settings, "Library settings") }
        }
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(CircleShape).background(colors.surfaceContainerHigh).selectableGroup()
        ) {
            val tabWidth = maxWidth / 2
            val progress = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val stretch = 8.dp * (4f * progress * (1f - progress))
            Box(Modifier.offset(x = tabWidth * progress + 4.dp - stretch / 2)
                .width(tabWidth - 8.dp + stretch).height(44.dp)
                .padding(vertical = 4.dp).background(colors.secondaryContainer, CircleShape))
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
                        Box {
                            FilledTonalIconButton({ sortMenu = true }) { Icon(Icons.Rounded.List, "Sort collections") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                CollectionOrder.entries.forEach { choice ->
                                    DropdownMenuItem({ Text(choice.label) }, { order = choice; sortMenu = false },
                                        trailingIcon = if (choice == order) {{ Icon(Icons.Rounded.Check, "Selected") }} else null)
                                }
                            }
                        }
                        FilledIconButton({ create = true }, enabled = fullAccess) {
                            Icon(Icons.Rounded.Add, "Create collection")
                        }
                    }
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (pins.isNotEmpty() && query.isBlank()) item(key = "pins") {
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
                        if (query.isBlank()) item(key = "unsorted") {
                            val count = remember(s.items, root) { s.items.count { it.path == root.path } }
                            FolderRow("Unsorted", screenshotCount(count), highlight = true) { vm.browse(root.path) }
                        }
                        item(key = "collections-heading") { LibrarySection("Collections") }
                        if (matched.isEmpty()) item(key = "empty") {
                            Text(if (query.isBlank()) "Create a collection to start filing screenshots." else "No matching collections.",
                                Modifier.padding(horizontal = 4.dp, vertical = 10.dp), color = colors.onSurfaceVariant)
                        }
                        itemsIndexed(matched, key = { _, folder -> folder.path }) { index, folder ->
                            val pinned = folder.path in s.org.pins
                            CollectionRow(root, folder, pinned, fullAccess, groupCorners(index, matched.size),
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

    if (settings) LibrarySettings(s, vm) { settings = false }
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
internal fun LibrarySearch(value: String, update: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    OutlinedTextField(value, update, modifier, singleLine = true, shape = CircleShape,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (value.isNotEmpty()) {{
            IconButton({ update("") }) { Icon(Icons.Rounded.Close, "Clear search") }
        }} else null)
}

@Composable
internal fun LibrarySection(label: String) {
    Text(label, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

internal fun screenshotCount(count: Int) = if (count == 1) "1 screenshot" else "$count screenshots"

@Composable
private fun CollectionRow(
    root: Root, folder: CollectionCard, pinned: Boolean, canManage: Boolean, shape: RoundedCornerShape,
    open: () -> Unit, togglePin: () -> Unit, rename: () -> Unit, remove: () -> Unit
) {
    val label = root.label(folder.path)
    var menu by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Open collection", onClick = open)
                .heightIn(min = 66.dp).padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CollectionCover(folder.cover, Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(screenshotCount(folder.count), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (pinned) Icon(Icons.Rounded.Star, "Pinned", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Box(Modifier.padding(end = 4.dp)) {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for $label") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(if (pinned) "Unpin collection" else "Pin collection") }, { menu = false; togglePin() })
                    if (canManage && root.allows(folder.path)) {
                        DropdownMenuItem({ Text("Rename") }, { menu = false; rename() })
                    }
                    if (canManage && root.allows(folder.path)) DropdownMenuItem({ Text("Remove") }, { menu = false; remove() })
                }
            }
        }
    }
}

@Composable
private fun CollectionCover(cover: Shot?, modifier: Modifier) {
    if (cover == null) {
        Box(modifier.background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.folder), null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    } else {
        AsyncImage(cover.uri, null, modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentScale = ContentScale.Crop)
    }
}

@Composable
private fun PinnedCollections(root: Root, folders: List<CollectionCard>, open: (String) -> Unit,
                              move: (String, Int) -> Unit) {
    val cardWidth = 128.dp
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
                        CollectionCover(folder.cover, Modifier.fillMaxWidth().height(68.dp))
                        Column(Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 2.dp)) {
                            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(screenshotCount(folder.count), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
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

@Composable
private fun LibrarySettings(s: GalleryState, vm: GalleryViewModel, close: () -> Unit) {
    Panel("Settings", close) {
        var hue by remember(s.org.hue) { mutableFloatStateOf((s.org.hue ?: 265).toFloat()) }
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item {
                Column(Modifier.padding(horizontal = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("AMOLED black", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(s.org.black, { enabled -> vm.change { it.copy(black = enabled) } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Custom accent", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(s.org.hue != null, { enabled -> vm.change { it.copy(hue = if (enabled) hue.toInt() else null) } })
                    }
                    if (s.org.hue != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).background(androidx.compose.ui.graphics.Color.hsl(hue,.62f,.81f), CircleShape))
                            Slider(hue, { hue = it }, Modifier.weight(1f).padding(start = 12.dp),
                                valueRange = 0f..359f, onValueChangeFinished = { vm.change { it.copy(hue = hue.toInt()) } })
                        }
                    }
                    Text("Gallery columns", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        for (n in 3..6) SegmentedButton(s.org.columns == n, { vm.columns(n) },
                            SegmentedButtonDefaults.itemShape(n - 3, 4)) { Text(n.toString()) }
                    }
                }
            }
            item {
                FolderRow("Screenshot folder", s.root?.path.orEmpty().trimEnd('/')) { close(); vm.refresh(true) }
            }
            item {
                FolderRow("Last move report", if (s.report == null) "No report available" else date(s.report.created)) {
                    if (s.report != null) { close(); vm.showReport(true) }
                }
            }
            item {
                FolderRow("Back up library metadata", "Save tags, pins, collections and preferences") { close(); vm.backup() }
            }
            item {
                FolderRow("Restore library metadata", "Open a Screenshift backup") { close(); vm.restore() }
            }
        }
    }
}
