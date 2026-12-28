package dev.rez.screenshift

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

fun date(ms: Long, pattern: String = "d MMM yyyy, HH:mm:ss"): String =
    if (ms <= 0L) "Unknown date" else DateTimeFormatter.ofPattern(pattern)
        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

internal const val FIRST_DENSITY = 3
internal const val LAST_DENSITY = 6

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Gallery(s: GalleryState, vm: GalleryViewModel, ask: () -> Unit, settings: () -> Unit,
            restoreViewer: String? = null, libraryTitle: String? = null, up: () -> Unit = {},
            reviewTrash: () -> Unit = {}, openViewer: (List<Shot>, Int, GridAnchor) -> Unit = { _, _, _ -> }) {
    val root = requireNotNull(s.root)
    val byKey = remember(s.items) { s.items.associateBy(Shot::key) }
    val selectedItems = remember(byKey, s.selected) { s.selected.mapNotNull(byKey::get) }
    val selected = selectedItems.isNotEmpty()
    val allMarked = selected && selectedItems.all { it.key in s.org.trash }
    var undoMarks by remember(root) { mutableStateOf<Set<String>>(emptySet()) }
    var priorMoves by remember(root) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(undoMarks, selected) {
        if (undoMarks.isNotEmpty()) {
            if (!selected) delay(5000)
            undoMarks = emptySet()
        }
    }
    val allowMove = s.access == Access.Full
    var previewKey by remember(root) { mutableStateOf<String?>(null) }
    val previewPage = previewKey?.let { key -> selectedItems.indexOfFirst { it.key == key } } ?: -1
    var menu by remember { mutableStateOf(false) }
    var densityMenu by remember { mutableStateOf(false) }
    var folder by rememberSaveable(root) { mutableStateOf<String?>(null) }
    var tags by rememberSaveable(root) { mutableStateOf<List<String>>(emptyList()) }
    var query by rememberSaveable(root) { mutableStateOf("") }
    var searchOpen by rememberSaveable(root) { mutableStateOf(false) }
    var tagPicker by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    var fromDate by rememberSaveable(root) { mutableStateOf<Long?>(null) }
    var toDate by rememberSaveable(root) { mutableStateOf<Long?>(null) }
    var columns by remember(root) { mutableIntStateOf(s.org.columns.coerceIn(FIRST_DENSITY, LAST_DENSITY)) }
    val grid = rememberLazyGridState()
    val anchor = remember(grid) { GridAnchor(grid) }
    var pickingFolder by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val goToTop = { grid.requestScrollToItem(0) }
    val counts = remember(s.items) { s.items.groupingBy { it.path }.eachCount() }
    val filters = remember(counts, folder, root) {
        listOf(null, root.path) + (counts.keys + listOfNotNull(folder) - root.path)
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val tagCounts = remember(s.items, s.org.tags, folder) {
        s.items.asSequence().filter { folder == null || it.path == folder }
            .flatMap { s.org.tags[it.key].orEmpty().asSequence() }
            .groupingBy { it }.eachCount()
    }
    val matchingFolders = remember(counts, query, root) {
        val term = query.trim()
        if (term.isEmpty()) emptyList() else counts.keys
            .filter { root.label(it).contains(term, ignoreCase = true) }
            .sortedBy { root.label(it).lowercase() }
    }
    val matchingTags = remember(tagCounts, query) {
        val term = query.trim().removePrefix("#")
        if (term.isEmpty()) emptyList() else tagCounts.keys
            .filter { it.contains(term, ignoreCase = true) }.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val dateBounds = remember(fromDate, toDate) {
        val zone = ZoneId.systemDefault()
        fun localStart(utcDay: Long, nextDay: Boolean): Long {
            val day = Instant.ofEpochMilli(utcDay).atZone(ZoneOffset.UTC).toLocalDate()
            return (if (nextDay) day.plusDays(1) else day).atStartOfDay(zone).toInstant().toEpochMilli()
        }
        fromDate?.let { localStart(it, false) } to toDate?.let { localStart(it, true) }
    }
    val filtered = remember(s.items, s.org.tags, folder, tags, dateBounds) {
        val (start, end) = dateBounds
        if (folder == null && tags.isEmpty() && start == null && end == null) s.items
        else s.items.filter { shot ->
            val applied = s.org.tags[shot.key].orEmpty()
            (folder == null || shot.path == folder) &&
                (tags.isEmpty() || applied.containsAll(tags)) &&
                (start == null || shot.time >= start) &&
                (end == null || (shot.time > 0 && shot.time < end))
        }
    }
    val term = query.trim()
    var results by remember(filtered, s.org.tags, s.org.notes) { mutableStateOf<List<Shot>?>(null) }
    LaunchedEffect(term, filtered, s.org.tags, s.org.notes) {
        if (term.isEmpty()) {
            results = null
        } else {
            delay(95)
            val tagTerm = term.removePrefix("#")
            results = withContext(Dispatchers.Default) {
                filtered.filter { shot ->
                    ensureActive()
                    shot.name.contains(term, ignoreCase = true) ||
                    root.label(shot.path).contains(term, ignoreCase = true) ||
                    s.org.notes[shot.key].orEmpty().any { it.text.contains(term, ignoreCase = true) } ||
                    s.org.tags[shot.key].orEmpty().any { it.contains(tagTerm, ignoreCase = true) }
                }
            }
            goToTop()
        }
    }
    val visible = if (term.isEmpty()) filtered else results ?: filtered
    val hasSearch = query.isNotBlank() || tags.isNotEmpty() || fromDate != null
    val clearSearch = {
        query = ""
        tags = arrayListOf()
        fromDate = null
        toDate = null
        focus.clearFocus()
        goToTop()
    }
    val openFolder: (String?) -> Unit = { path ->
        folder = path
        goToTop()
    }
    LaunchedEffect(s.org.columns) {
        columns = s.org.columns.coerceIn(FIRST_DENSITY, LAST_DENSITY)
    }
    LaunchedEffect(restoreViewer, visible) {
        if (restoreViewer != null) {
            val page = visible.indexOfFirst { it.key == restoreViewer }
            if (page >= 0) openViewer(visible, page, anchor)
        }
    }
    BackHandler(previewPage < 0 && (selected || searchOpen || folder != null)) {
        when {
            selected -> vm.clear()
            searchOpen -> { clearSearch(); searchOpen = false }
            else -> openFolder(null)
        }
    }

    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!selected && libraryTitle != null) Hint("Back to Library") {
                    FilledTonalIconButton(up) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Library") }
                }
                Text(if (selected) "${selectedItems.size} selected" else libraryTitle ?: "Screenshift",
                    Modifier.weight(1f), style = when {
                        selected -> MaterialTheme.typography.headlineLarge
                        libraryTitle != null -> MaterialTheme.typography.headlineSmall
                        else -> MaterialTheme.typography.displaySmall
                    }, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (selected) {
                    FilledTonalButton(vm::clear) { Text("Clear") }
                } else {
                    Hint(if (searchOpen) "Close search" else "Search screenshots") {
                        FilledIconButton({ searchOpen = !searchOpen; if (!searchOpen) clearSearch() },
                            shape = RoundedCornerShape(if (searchOpen) 14.dp else 25.dp)) {
                            Icon(if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                                if (searchOpen) "Close search" else "Search screenshots")
                        }
                    }
                    Box {
                        Hint("Gallery options") {
                            IconButton({ menu = true }) {
                                Icon(Icons.Rounded.MoreVert, "Gallery options")
                            }
                        }
                        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp)) {
                            DropdownMenuItem({ Text("Change screenshot folder") }, { menu = false; vm.refresh(true) },
                                leadingIcon = { Icon(painterResource(R.drawable.folder), null) })
                            DropdownMenuItem({ Text("Refresh gallery") }, { menu = false; vm.refresh() },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                            DropdownMenuItem({ Text("Photo permissions") }, { menu = false; settings() },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) })
                        }
                    }
                }
            }
            if (s.access == Access.Selected) LimitedAccess(ask, settings)
            AnimatedContent(searchOpen, transitionSpec = {
                (fadeIn(tween(135)) togetherWith fadeOut(tween(80))).using(null)
            }, label = "Search controls") { expanded ->
                if (expanded) {
                    Column {
                        SearchControls(
                            query = query,
                            updateQuery = { query = it },
                            openTags = { focus.clearFocus(); tagPicker = true },
                            openDates = { focus.clearFocus(); datePicker = true },
                            tags = tags,
                            removeTag = { tags = ArrayList(tags - it); goToTop() },
                            dateStart = dateBounds.first,
                            dateEnd = toDate?.let {
                                Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                                    .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            },
                            clearDates = { fromDate = null; toDate = null; goToTop() },
                            tagMatches = matchingTags,
                            folderMatches = if (libraryTitle == null) matchingFolders else emptyList(),
                            root = root,
                            folderCounts = counts,
                            tagCounts = tagCounts,
                            chooseTag = {
                                tags = ArrayList((tags + it).distinct())
                                query = ""
                                focus.clearFocus()
                                goToTop()
                            },
                            chooseFolder = {
                                query = ""
                                focus.clearFocus()
                                openFolder(it)
                            }
                        )
                    }
                } else Spacer(Modifier.fillMaxWidth())
            }
            val tools: @Composable RowScope.() -> Unit = {
                Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterEnd) {
                    if (libraryTitle != null) {
                        Text(visible.size.toString(), color = c.primary, style = MaterialTheme.typography.labelLarge)
                    } else Surface(onClick = { pickingFolder = true },
                        shape = CircleShape,
                        color = if (folder == null) c.surfaceContainerHigh else c.tertiaryContainer) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(painterResource(R.drawable.folder), "Filter by collection", Modifier.size(18.dp))
                            Text(folder?.let(root::label) ?: "All", style = MaterialTheme.typography.labelLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Hint("Grid columns") {
                    IconButton({ densityMenu = true }) {
                        GridGlyph()
                    }
                }
            }
            if (densityMenu) DensityPicker(columns, { densityMenu = false }) { n ->
                columns = n
                vm.columns(n)
            }
            if (pickingFolder) Panel("Collections", { pickingFolder = false }) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filters, key = { it ?: "all" }) { path ->
                        val active = folder == path
                        Surface({ openFolder(path); pickingFolder = false }, shape = RoundedCornerShape(18.dp),
                            color = if (active) c.primaryContainer else c.surfaceContainerHigh) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (active) Icon(Icons.Rounded.Check, "Current collection")
                                else Icon(painterResource(R.drawable.folder), null)
                                Text(path?.let(root::label) ?: "All screenshots", Modifier.weight(1f))
                                Text((if (path == null) s.items.size else counts[path] ?: 0).toString())
                            }
                        }
                    }
                }
            }
            if (visible.isEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End, content = tools)
            if (visible.isEmpty() && !s.loading) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Emblem(Modifier.size(80.dp)) {
                        if (hasSearch) Icon(Icons.Rounded.Search, null, Modifier.size(34.dp))
                        else Icon(painterResource(R.drawable.folder), null, Modifier.size(54.dp))
                    }
                    Text(if (hasSearch) "No matching screenshots" else "No screenshots here",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                    if (hasSearch) TextButton(clearSearch) { Text("Reset search") }
                    if (folder != null) TextButton({ openFolder(null) }) { Text("See all screenshots") }
                    else if (!hasSearch && libraryTitle != null) TextButton(up) { Text("Back to Library") }
                    else if (!hasSearch) TextButton({ vm.refresh(true) }) { Text("Choose folder") }
                }
            } else if (visible.isNotEmpty()) {
                val haptic = LocalHapticFeedback.current
                val latestColumns by rememberUpdatedState(columns)
                Timeline(visible, grid, tools) { dragging ->
                    LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize()
                        .onGloballyPositioned { anchor.origin = it.positionInRoot() }
                        .galleryGestures(grid, visible, vm, haptic, { latestColumns }, { columns = it }),
                        state = grid,
                        contentPadding = PaddingValues(bottom = if (selected || libraryTitle != null) 0.dp else 98.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(visible, key = { _, item -> item.key }) { index, item ->
                            Thumbnail(item, item.key in s.selected, item.key in s.org.trash, dragging,
                                Modifier.graphicsLayer { alpha = if (anchor.hiddenKey == item.key) 0f else 1f }
                                    .animateItem(fadeInSpec = null, placementSpec = tween(190), fadeOutSpec = null),
                                open = {
                                    if (selected) vm.select(item) else {
                                        focus.clearFocus()
                                        openViewer(visible, index, anchor)
                                    }
                                },
                                select = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    vm.select(item)
                                })
                        }
                    }
                }
            }
            AnimatedVisibility(visible = selected, modifier = Modifier.fillMaxWidth(),
                enter = fadeIn() + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
                exit = fadeOut() + slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it }
            ) {
                SelectionTray(
                    items = selectedItems,
                    preview = { previewKey = it.key },
                    remove = vm::deselect,
                    move = if (allowMove) ({ vm.destinations(true) }) else null,
                    tag = { vm.editTags(selectedItems) },
                    mark = {
                        if (!allMarked) {
                            undoMarks = s.selected - s.org.trash
                            priorMoves = s.org.moves.filterKeys { it in undoMarks }
                        }
                        vm.mark(selectedItems, !allMarked)
                        vm.clear()
                    },
                    marked = allMarked
                )
            }
        }
        if (!selected && undoMarks.isNotEmpty()) {
            Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 8.dp)
                .padding(bottom = if (libraryTitle == null) 80.dp else 0.dp),
                action = {
                    Row {
                        TextButton({
                            val keys = undoMarks
                            vm.change { org ->
                                val restore = priorMoves.filterKeys { it in org.trash && it !in org.moves }
                                org.copy(trash = org.trash - keys, moves = org.moves + restore)
                            }
                            undoMarks = emptySet()
                        }) { Text("Undo", color = c.inversePrimary) }
                        TextButton({ undoMarks = emptySet(); reviewTrash() }) {
                            Text("Review", color = c.inversePrimary)
                        }
                    }
                }) { Text("${undoMarks.size} marked for trash") }
        }
    }

    if (previewPage >= 0) {
        SelectionPreview(selectedItems, previewPage) { previewKey = null }
    } else if (previewKey != null) {
        LaunchedEffect(previewKey) { previewKey = null }
    }

    if (tagPicker) {
        GalleryTagPicker(tagCounts.keys.sortedWith(String.CASE_INSENSITIVE_ORDER), tags,
            close = { tagPicker = false },
            toggle = {
                tags = ArrayList(if (it in tags) tags - it else tags + it)
                goToTop()
            })
    }
    if (datePicker) {
        GalleryDatePicker(fromDate, toDate, close = { datePicker = false }) { startDay, endDay ->
            fromDate = startDay
            toDate = endDay
            datePicker = false
            goToTop()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Thumbnail(item: Shot, checked: Boolean, marked: Boolean, dragging: Boolean,
                      modifier: Modifier, open: () -> Unit, select: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val inset by animateDpAsState(if (checked) 6.dp else 0.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Thumbnail inset")
    Box(modifier.aspectRatio(1f).semantics {
        this.selected = checked
        onLongClick(if (checked) "Deselect screenshot" else "Select screenshot") {
            select()
            true
        }
    }
        .background(if (checked) c.primaryContainer else c.surfaceContainerHigh)
        .clickable(onClick = open)) {
        val context = LocalContext.current
        val thumbnail = remember(item.key, item.generation, dragging) {
            if (dragging) coil3.request.ImageRequest.Builder(context).data(item.uri).size(112,112).build()
            else coil3.request.ImageRequest.Builder(context).data(item.uri).memoryCacheKey(item.thumbnailKey()).build()
        }
        val padding = inset.coerceAtLeast(0.dp)
        AsyncImage(thumbnail, item.name, Modifier.fillMaxSize().padding(padding)
            .clip(RoundedCornerShape(3.dp + padding * 2)), contentScale = ContentScale.Crop)
        androidx.compose.animation.AnimatedVisibility(checked, Modifier.align(Alignment.TopStart).padding(3.dp),
            enter = scaleIn(initialScale = .65f) + fadeIn(), exit = scaleOut(targetScale = .7f) + fadeOut()) {
            Emblem(Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
            }
        }
        if (marked) Surface(Modifier.align(Alignment.BottomEnd).padding(4.dp), shape = CircleShape,
            color = c.errorContainer) {
            Icon(Icons.Rounded.Delete, "Pending deletion", Modifier.padding(4.dp).size(14.dp))
        }
    }
}

@Composable
private fun SearchControls(
    query: String,
    updateQuery: (String) -> Unit,
    openTags: () -> Unit,
    openDates: () -> Unit,
    tags: List<String>,
    removeTag: (String) -> Unit,
    dateStart: Long?,
    dateEnd: Long?,
    clearDates: () -> Unit,
    tagMatches: List<String>,
    folderMatches: List<String>,
    root: Root,
    folderCounts: Map<String, Int>,
    tagCounts: Map<String, Int>,
    chooseTag: (String) -> Unit,
    chooseFolder: (String) -> Unit
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(value = query, onValueChange = updateQuery, singleLine = true,
        placeholder = { Text("Search screenshots", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) Hint("Clear search") {
                IconButton({ updateQuery("") }) {
                    Icon(Icons.Rounded.Close, "Clear query")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        shape = CircleShape, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(horizontal = 16.dp)) {
        item {
            ChoicePill("Tags", openTags, leading = { Icon(Icons.Rounded.Sell, null, Modifier.size(17.dp)) })
        }
        item {
            val range = dateStart?.let { start ->
                dateEnd?.takeIf { it != start }?.let { end ->
                    "${date(start, "d MMM yy")} – ${date(end, "d MMM yy")}"
                } ?: date(start, "d MMM yyyy")
            }
            ChoicePill(range ?: "Date range", if (range == null) openDates else clearDates,
                selected = range != null, removable = range != null,
                leading = { Icon(Icons.Rounded.DateRange, null, Modifier.size(17.dp)) })
        }
        items(tags, key = { "tag:$it" }) {
            ChoicePill("#$it", { removeTag(it) }, selected = true, removable = true)
        }
    }
    if (folderMatches.isNotEmpty() || tagMatches.isNotEmpty()) {
        LazyRow(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)) {
            if (folderMatches.isNotEmpty()) item { SearchGroupLabel("Collections") }
            items(folderMatches, key = { "collection:$it" }) {
                ChoicePill("${root.label(it)} · ${folderCounts[it] ?: 0}", { chooseFolder(it) })
            }
            if (tagMatches.isNotEmpty()) item { SearchGroupLabel("Tags") }
            items(tagMatches, key = { "match:$it" }) {
                ChoicePill("#$it · ${tagCounts[it] ?: 0}", { chooseTag(it) })
            }
        }
    }
}

@Composable
private fun SearchGroupLabel(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun GalleryTagPicker(available: List<String>, active: List<String>, close: () -> Unit,
                             toggle: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val ordered = remember(available, active) { (active + available).distinct() }
    val tags = remember(ordered, query) {
        val term = query.trim().removePrefix("#")
        if (term.isEmpty()) ordered else ordered.filter { it.contains(term, ignoreCase = true) }
    }
    Panel("Filter by tags", close) {
        OutlinedTextField(query, { query = it }, placeholder = { Text("Find a tag") }, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        if (tags.isEmpty()) Text(if (available.isEmpty()) "No tags yet" else "No matching tags",
            Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(tags, key = { it }) { tag ->
                val checked = tag in active
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .toggleable(checked, role = Role.Checkbox, onValueChange = { toggle(tag) })
                    .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Checkbox(checked, onCheckedChange = null)
                    Text("#$tag", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        ActionButton(close, Modifier.align(Alignment.End).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Done")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryDatePicker(start: Long?, end: Long?, close: () -> Unit, apply: (Long?, Long?) -> Unit) {
    val state = rememberDateRangePickerState(initialSelectedStartDateMillis = start,
        initialSelectedEndDateMillis = end)
    DatePickerDialog(onDismissRequest = close,
        confirmButton = {
            TextButton(onClick = {
                apply(state.selectedStartDateMillis, state.selectedEndDateMillis ?: state.selectedStartDateMillis)
            }, enabled = state.selectedStartDateMillis != null) { Text("Apply") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } }) {
        DateRangePicker(state, modifier = Modifier.fillMaxWidth().heightIn(max = 490.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GridGlyph() {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(21.dp).semantics { contentDescription = "Grid density" }) {
        val step = size.width / 3
        val side = step * .78f
        repeat(9) { i ->
            drawRoundRect(ink, androidx.compose.ui.geometry.Offset(i % 3 * step, i / 3 * step),
                androidx.compose.ui.geometry.Size(side, side), androidx.compose.ui.geometry.CornerRadius(side * .28f))
        }
    }
}

@Composable
internal fun SelectionTools(move: (() -> Unit)?, tag: () -> Unit, mark: () -> Unit, marked: Boolean) {
    val c = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = c.surfaceContainerLowest, shadowElevation = 8.dp) {
        Row(Modifier.widthIn(max = if (move == null) 226.dp else 338.dp).fillMaxWidth(.94f).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (move != null) SelectionAction("Move", move, c.primary, c.onPrimary, first = true) {
                Icon(painterResource(R.drawable.folder), null, Modifier.size(19.dp))
            }
            SelectionAction("Tags", tag, c.secondaryContainer, c.onSecondaryContainer, first = move == null) {
                Icon(Icons.Rounded.Sell, null, Modifier.size(18.dp))
            }
            SelectionAction(if (marked) "Unmark" else "Trash", mark, c.surfaceContainerHigh,
                if (marked) c.onSurface else c.error, last = true) {
                Icon(if (marked) Icons.Rounded.RestoreFromTrash else Icons.Rounded.DeleteOutline, null, Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.SelectionAction(label: String, action: () -> Unit,
    fill: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color,
    first: Boolean = false, last: Boolean = false, icon: @Composable () -> Unit) {
    val start = if (first) 28.dp else 8.dp
    val end = if (last) 28.dp else 8.dp
    Button(action, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(start, end, end, start), pressedShape = CircleShape),
        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink)) {
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f && label != "Unmark") {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

