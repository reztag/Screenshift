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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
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
            restoreViewer: String? = null, openViewer: (List<Shot>, Int, GridAnchor) -> Unit = { _, _, _ -> }) {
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
            if (page >= 0) openViewer(visible, page, anchor)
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
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(if (selected) "${selectedItems.size} selected" else "Screenshift",
                    Modifier.weight(1f), style = if (selected) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (selected) {
                    FilledTonalButton(vm::clear) { Text("Clear") }
                } else {
                    FilledIconButton({ searchOpen = !searchOpen; if (!searchOpen) clearSearch() },
                        shape = RoundedCornerShape(if (searchOpen) 14.dp else 25.dp)) {
                        Icon(if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            if (searchOpen) "Close search" else "Search screenshots")
                    }
                    Box {
                        IconButton({ menu = true }) {
                            Icon(Icons.Rounded.MoreVert, "Gallery options")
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
                    Column {
                        SearchControls(
                            query = query,
                            updateQuery = { query = it; goToTop() },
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
                    }
                } else Spacer(Modifier.fillMaxWidth())
            }
            val tools: @Composable RowScope.() -> Unit = {
                Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterEnd) {
                    Surface(onClick = { pickingFolder = true },
                        modifier = Modifier.graphicsLayer {
                            if (!selected && !searchOpen) alpha = 1f - .55f * retreat.value
                        },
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
                IconButton({ densityMenu = true }) {
                    GridGlyph()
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
                Timeline(visible, grid, tools) { dragging ->
                    LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize()
                        .onGloballyPositioned { anchor.origin = it.positionInRoot() }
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
                        contentPadding = PaddingValues(bottom = if (selected) 78.dp else 98.dp),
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
                move = if (allowMove) ({ vm.destinations(true) }) else null,
                tag = { vm.editTags(selectedItems) },
                mark = { vm.mark(selectedItems, !allMarked) },
                marked = allMarked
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
        placeholder = { Text("Filename, collection or tag") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton({ updateQuery("") }) {
                Icon(Icons.Rounded.Close, "Clear query")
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

