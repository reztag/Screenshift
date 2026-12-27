package dev.rez.screenshift

import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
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
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

fun date(ms: Long, pattern: String = "d MMM yyyy, HH:mm:ss"): String =
    if (ms <= 0L) "Unknown date" else DateTimeFormatter.ofPattern(pattern)
        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

private const val FIRST_DENSITY = 3
private const val LAST_DENSITY = 6

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Gallery(s: GalleryState, vm: GalleryViewModel, ask: () -> Unit, settings: () -> Unit,
            restoreViewer: String? = null, openViewer: (List<Shot>, Int) -> Unit = { _, _ -> }) {
    val root = requireNotNull(s.root)
    val selectedItems = remember(s.items, s.selected) { s.items.filter { it.key in s.selected } }
    val selected = selectedItems.isNotEmpty()
    val allMarked = selected && selectedItems.all { it.key in s.org.trash }
    val allowMove = s.access == Access.Full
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
    val visible = remember(s.items, s.org.tags, folder, query, tags, dateBounds) {
        val term = query.trim()
        val (start, end) = dateBounds
        if (folder == null && term.isEmpty() && tags.isEmpty() && start == null && end == null) s.items
        else s.items.filter { shot ->
            val applied = s.org.tags[shot.key].orEmpty()
            (folder == null || shot.path == folder) &&
                (tags.isEmpty() || applied.containsAll(tags)) &&
                (start == null || shot.time >= start) &&
                (end == null || (shot.time > 0 && shot.time < end)) &&
                (term.isEmpty() || shot.name.contains(term, ignoreCase = true) ||
                    root.label(shot.path).contains(term, ignoreCase = true) ||
                    applied.any { it.contains(term.removePrefix("#"), ignoreCase = true) })
        }
    }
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
    LaunchedEffect(s.filter) {
        val requested = s.filter ?: return@LaunchedEffect
        clearSearch()
        if (requested.startsWith("#")) {
            folder = null
            tags = arrayListOf(requested.removePrefix("#"))
            searchOpen = true
        } else {
            folder = requested
        }
        vm.consumeFilter()
    }
    LaunchedEffect(restoreViewer, visible) {
        if (restoreViewer != null) {
            val page = visible.indexOfFirst { it.key == restoreViewer }
            if (page >= 0) openViewer(visible, page)
        }
    }
    val retreat = remember { Animatable(0f) }
    val returnSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val backScope = rememberCoroutineScope()
    PredictiveBackHandler(selected || searchOpen || folder != null) { events ->
        try {
            events.collect { retreat.snapTo(it.progress) }
        } catch (cancelled: CancellationException) {
            backScope.launch { retreat.animateTo(0f, returnSpec) }
            throw cancelled
        }
        retreat.snapTo(0f)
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
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (selected) "${selectedItems.size} selected" else "Screenshift",
                        style = MaterialTheme.typography.headlineLarge, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    val location = folder?.let(root::label) ?: "All screenshots"
                    Text(if (selected) location else "$location  ·  ${visible.size}",
                        color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    FilledTonalIconButton({ densityMenu = true }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.List, "Grid density")
                    }
                    DropdownMenu(densityMenu, { densityMenu = false }) {
                        (FIRST_DENSITY..LAST_DENSITY).forEach { n ->
                            DropdownMenuItem({ Text("$n columns") }, {
                                columns = n
                                vm.columns(n)
                                densityMenu = false
                            }, leadingIcon = {
                                if (n == columns) Icon(Icons.Rounded.Check, "Current density")
                                else Spacer(Modifier.size(24.dp))
                            })
                        }
                    }
                }
                Box {
                    FilledTonalIconButton({ menu = true }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.MoreVert, "Gallery options")
                    }
                    DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(22.dp)) {
                        if (s.report != null) DropdownMenuItem({ Text("Last move report") }, {
                            menu = false
                            vm.showReport(true)
                        }, leadingIcon = { Icon(painterResource(R.drawable.history), null) })
                        DropdownMenuItem({ Text("Change screenshot folder") }, { menu = false; vm.refresh(true) },
                            leadingIcon = { Icon(painterResource(R.drawable.folder), null) })
                        DropdownMenuItem({ Text("Refresh gallery") }, { menu = false; vm.refresh() },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                        DropdownMenuItem({ Text("Photo permissions") }, { menu = false; settings() },
                            leadingIcon = { Icon(Icons.Rounded.Lock, null) })
                    }
                }
            }
            if (s.access == Access.Selected) LimitedAccess(ask, settings)
            AnimatedContent(searchOpen, Modifier.graphicsLayer {
                if (!selected && searchOpen) {
                    alpha = 1f - .45f * retreat.value
                    scaleX = 1f - .04f * retreat.value
                    scaleY = scaleX
                }
            }, transitionSpec = {
                fadeIn(tween(150, 45)) togetherWith fadeOut(tween(90))
            }, label = "Search controls") { expanded ->
                if (expanded) {
                    SearchControls(
                        query = query,
                        updateQuery = { query = it; goToTop() },
                        close = { clearSearch(); searchOpen = false },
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
                        folderMatches = matchingFolders,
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
                } else {
                    Surface(
                        onClick = { searchOpen = true },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                        shape = CircleShape,
                        color = c.surfaceContainerHigh
                    ) {
                        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Rounded.Search, null, tint = c.onSurfaceVariant)
                            Text("Search screenshots", color = c.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            LazyRow(Modifier.graphicsLayer {
                if (!selected && !searchOpen) alpha = 1f - .55f * retreat.value
            }, horizontalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
            ) {
                items(filters, key = { it ?: "all" }) { path ->
                    FolderFilter(path?.let(root::label) ?: "All", path == folder, path == null,
                        path == filters.last(), counts[path] ?: 0) { openFolder(path) }
                }
            }
            if (visible.isEmpty() && !s.loading) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Emblem(Modifier.size(80.dp)) {
                        if (hasSearch) Icon(Icons.Rounded.Search, null, Modifier.size(34.dp))
                        else Icon(painterResource(R.drawable.folder), null, Modifier.size(34.dp))
                    }
                    Text(if (hasSearch) "No matching screenshots" else "No screenshots here",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                    if (hasSearch) TextButton(clearSearch) { Text("Reset search") }
                    if (folder != null) TextButton({ openFolder(null) }) { Text("See all screenshots") }
                    else if (!hasSearch) TextButton({ vm.refresh(true) }) { Text("Choose folder") }
                }
            } else if (visible.isNotEmpty()) {
                val haptic = LocalHapticFeedback.current
                val latestColumns by rememberUpdatedState(columns)
                Timeline(visible, grid, !selected) { dragging ->
                    LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize()
                        .pointerInput(root) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var value = latestColumns
                                var factor = 1f
                                var pinched = false
                                var changed = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val pointers = event.changes.count { it.pressed }
                                    if (pointers >= 2) {
                                        pinched = true
                                        factor *= event.calculateZoom()
                                        val next = when {
                                            factor > 1.20f -> (value - 1).coerceAtLeast(FIRST_DENSITY)
                                            factor < 0.83f -> (value + 1).coerceAtMost(LAST_DENSITY)
                                            else -> value
                                        }
                                        if (next != value) {
                                            value = next
                                            columns = next
                                            changed = true
                                            factor = 1f
                                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        }
                                    }
                                    if (pinched) event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                                if (changed) vm.columns(value)
                            }
                        }, state = grid,
                        contentPadding = PaddingValues(bottom = if (selected) 92.dp else 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(visible, key = { _, item -> item.key }) { index, item ->
                            Thumbnail(item, item.key in s.selected, item.key in s.org.trash, dragging,
                                Modifier.animateItem(fadeInSpec = null, placementSpec = tween(190), fadeOutSpec = null),
                                open = {
                                    if (selected) vm.select(item) else {
                                        focus.clearFocus()
                                        openViewer(visible, index)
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
        }
        AnimatedVisibility(visible = selected, modifier = Modifier.align(Alignment.BottomCenter)
            .padding(horizontal = 6.dp, vertical = 12.dp).graphicsLayer {
                translationY = size.height * retreat.value * .5f
                alpha = 1f - retreat.value * .6f
            },
            enter = fadeIn() + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
            exit = fadeOut() + slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it }
        ) {
            SelectionTools(
                clear = vm::clear,
                move = if (allowMove) ({ vm.destinations(true) }) else null,
                tag = { vm.editTags(selectedItems) },
                mark = { vm.mark(selectedItems, !allMarked) },
                marked = allMarked,
                review = { vm.reviewSelected(selectedItems) }
            )
        }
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
    Box(modifier.aspectRatio(1f).semantics { this.selected = checked }
        .background(if (checked) c.primaryContainer else c.surfaceContainerHigh)
        .combinedClickable(onClick = open, onLongClick = select, onLongClickLabel = "Select screenshot")) {
        val context = LocalContext.current
        val thumbnail = remember(item.key, item.generation, dragging) {
            if (dragging) coil3.request.ImageRequest.Builder(context).data(item.uri).size(112,112).build()
            else item.uri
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
    close: () -> Unit,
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
        placeholder = { Text("Filename, collection or tag") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            IconButton({ if (query.isEmpty()) close() else updateQuery("") }) {
                Icon(Icons.Rounded.Close, if (query.isEmpty()) "Close search" else "Clear query")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        shape = CircleShape, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(horizontal = 16.dp)) {
        item {
            AssistChip(onClick = openTags, label = { Text("Tags") },
                leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) })
        }
        item {
            val range = dateStart?.let { start ->
                dateEnd?.takeIf { it != start }?.let { end ->
                    "${date(start, "d MMM yy")} – ${date(end, "d MMM yy")}"
                } ?: date(start, "d MMM yyyy")
            }
            InputChip(selected = range != null, onClick = if (range == null) openDates else clearDates,
                label = { Text(range ?: "Date range") },
                leadingIcon = { Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp)) },
                trailingIcon = if (range == null) null else {
                    { Icon(Icons.Rounded.Close, "Clear date range", Modifier.size(16.dp)) }
                })
        }
        items(tags, key = { "tag:$it" }) {
            InputChip(selected = true, onClick = { removeTag(it) }, label = { Text("#$it") },
                trailingIcon = { Icon(Icons.Rounded.Close, "Remove $it filter", Modifier.size(16.dp)) })
        }
    }
    if (folderMatches.isNotEmpty() || tagMatches.isNotEmpty()) {
        LazyRow(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)) {
            if (folderMatches.isNotEmpty()) item { SearchGroupLabel("Collections") }
            items(folderMatches, key = { "collection:$it" }) {
                SuggestionChip({ chooseFolder(it) }, { Text("${root.label(it)} · ${folderCounts[it] ?: 0}") })
            }
            if (tagMatches.isNotEmpty()) item { SearchGroupLabel("Tags") }
            items(tagMatches, key = { "match:$it" }) {
                SuggestionChip({ chooseTag(it) }, { Text("#$it · ${tagCounts[it] ?: 0}") })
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
    val tags = remember(available, active, query) {
        (active + available).distinct().filter { it.contains(query.trim().removePrefix("#"), ignoreCase = true) }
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
private fun FolderFilter(label: String, active: Boolean, first: Boolean, last: Boolean, count: Int,
                         choose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val radius by animateDpAsState(if (active) 26.dp else 6.dp, MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Filter corners")
    val start = if (first) 26.dp else radius.coerceAtLeast(0.dp)
    val end = if (last) 26.dp else radius.coerceAtLeast(0.dp)
    val background by animateColorAsState(if (active) c.primary else c.surfaceContainerHigh,
        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Filter fill")
    Row(Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(start, end, end, start))
        .background(background).selectable(active, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val ink = if (active) c.onPrimary else c.onSurfaceVariant
        if (active) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = ink)
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
        if (!first) Text(count.toString(), color = ink, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionTools(clear: () -> Unit, move: (() -> Unit)?, tag: () -> Unit, mark: () -> Unit,
                           marked: Boolean, review: () -> Unit) {
    HorizontalFloatingToolbar(expanded = true, contentPadding = PaddingValues(5.dp),
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(clear) { Icon(Icons.Rounded.Close, "Clear selection") }
            if (move != null) IconButton(move) {
                Icon(painterResource(R.drawable.folder), "Move selected")
            }
            IconButton(tag) { Icon(Icons.Rounded.Edit, "Edit tags for selected") }
            IconButton(mark) {
                Icon(if (marked) Icons.Rounded.Check else Icons.Rounded.Delete,
                    if (marked) "Unmark selected for deletion" else "Mark selected for deletion")
            }
            if (LocalDensity.current.fontScale > 1.1f ||
                androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width < with(LocalDensity.current) { 350.dp.roundToPx() }) {
                FilledIconButton(review) { Icon(Icons.Rounded.PlayArrow, "Review selected") }
            } else ActionButton(review) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Review")
            }
        }
    }
}

