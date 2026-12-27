package dev.rez.screenshift

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun Organize(s: GalleryState, vm: GalleryViewModel, random: (List<Shot>) -> Unit = {}) {
    val root = s.root ?: return
    val review = s.org.review
    val mode = review.mode
    val eligible = remember(s.items, root, s.org.moves, s.org.trash) {
        s.items.filter { root.contains(it) && it.key !in s.org.moves && it.key !in s.org.trash }
    }
    val unsorted = remember(eligible, root) { eligible.filter { it.path == root.path } }
    val pool = remember(eligible, unsorted, mode) {
        (if (mode == ReviewMode.Selected) eligible else unsorted).associateBy { it.key }
    }
    val index = remember(review.queue, review.cursor, pool) {
        (review.cursor until review.queue.size).firstOrNull { review.queue[it] in pool }
    }
    val item = index?.let { pool[review.queue[it]] }
    var trash by rememberSaveable(root) { mutableStateOf(false) }
    var moves by rememberSaveable(root) { mutableStateOf(false) }
    var destination by rememberSaveable(item?.key) { mutableStateOf(false) }
    var replace by rememberSaveable(root) { mutableStateOf<ReviewMode?>(null) }
    val closeReview = { vm.change { it.copy(review = it.review.copy(active = false)) } }
    val restart: (ReviewMode) -> Unit = { next ->
        if (item == null || review.cursor == 0) {
            vm.change { it.copy(review = ReviewState.start(next, unsorted)) }
        } else {
            replace = next
        }
    }

    LaunchedEffect(mode, unsorted) {
        if (mode != null && mode != ReviewMode.Selected) {
            vm.change { org -> org.copy(review = org.review.include(unsorted)) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.coveredByOverlay(review.active || trash)) {
            ReviewHome(s, unsorted, item != null, random,
                { vm.change { it.copy(review = it.review.copy(active = true)) } },
                restart, { moves = true }, { trash = true })
        }
        if (review.active) MotionLayer(closeReview) { dismiss ->
            Box(Modifier.coveredByOverlay(trash)) {
                if (item != null) {
                    val currentIndex = requireNotNull(index)
                    val choose: (String?, Boolean) -> Unit = { target, mark ->
                        vm.change { org ->
                            val pass = org.review
                            if (!pass.active || pass.cursor > currentIndex || pass.queue.getOrNull(currentIndex) != item.key) {
                                org
                            } else {
                                val queued = target?.takeIf { it != item.path }
                                val undo = ReviewUndo(currentIndex, org.moves[item.key], item.key in org.trash, queued, mark)
                                org.copy(
                                    review = pass.copy(cursor = currentIndex + 1, undo = undo),
                                    moves = if (queued == null) org.moves - item.key else org.moves + (item.key to queued),
                                    trash = if (mark) org.trash + item.key else org.trash
                                )
                            }
                        }
                    }
                    ActiveReview(
                        s, root, item, currentIndex, dismiss, { undoReview(vm) },
                        skip = { choose(null, false) },
                        mark = { choose(null, true) },
                        pick = { destination = true },
                        file = { choose(it, false) },
                        tags = { vm.editTags(listOf(item)) },
                        showMoves = { moves = true },
                        showTrash = { trash = true }
                    )
                    if (destination) ReviewDestination(s, root, item, { destination = false }) {
                        destination = false
                        choose(it, false)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        ReviewTopBar(mode?.title ?: "Review", dismiss) {
                            FilledTonalIconButton({ undoReview(vm) }, enabled = review.undo != null && !s.busy) {
                                Icon(Icons.Rounded.Undo, "Undo last decision")
                            }
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Emblem(Modifier.size(68.dp)) { Icon(Icons.Rounded.Check, null, Modifier.size(34.dp)) }
                            Text(if (s.loading) "Checking for screenshots…" else "Pass complete",
                                style = MaterialTheme.typography.headlineLarge)
                            if (!s.loading && unsorted.isNotEmpty()) {
                                ActionButton({ restart(ReviewMode.Shuffle) }) { Text("Shuffle again") }
                            }
                            ReviewQueues(s, { moves = true }, { trash = true })
                        }
                    }
                }
            }
        }
        if (trash) MotionLayer({ trash = false }) { dismiss ->
            Box(Modifier.padding(bottom = if (review.active) 0.dp else 88.dp)) { PendingTrash(s, vm, dismiss) }
        }
    }

    if (moves) PendingMoves(s, root, vm) { moves = false }
    replace?.let { next ->
        AlertDialog(
            onDismissRequest = { replace = null },
            title = { Text("Start a new review pass?") },
            text = { Text("This replaces your current review position. Queued moves and pending trash are saved.") },
            dismissButton = { TextButton({ replace = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton({
                    replace = null
                    vm.change { it.copy(review = ReviewState.start(next, unsorted)) }
                }) { Text("Start new pass") }
            }
        )
    }
}

private fun undoReview(vm: GalleryViewModel) = vm.change { org ->
    val pass = org.review
    val saved = pass.undo
    val key = saved?.let { pass.queue.getOrNull(it.index) }
    if (key == null) org else {
        val moves = if (org.moves[key] != saved.queuedMove) org.moves
            else if (saved.previousMove == null) org.moves - key
            else org.moves + (key to saved.previousMove)
        val trash = if (saved.marked != (key in org.trash)) org.trash
            else if (saved.wasMarked) org.trash + key
            else org.trash - key
        org.copy(moves = moves, trash = trash, review = pass.copy(cursor = saved.index, undo = null))
    }
}

@Composable
private fun ReviewHome(
    s: GalleryState, pool: List<Shot>, canResume: Boolean, random: (List<Shot>) -> Unit, resume: () -> Unit,
    start: (ReviewMode) -> Unit, showMoves: () -> Unit, showTrash: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    val unsorted = pool.size
    val available = remember(s.items, s.org.trash) { s.items.filterNot { it.key in s.org.trash } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Organize", style = MaterialTheme.typography.displaySmall)
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (canResume) {
            val pass = s.org.review
            Surface(onClick = resume, enabled = !s.busy, shape = RoundedCornerShape(30.dp), color = c.tertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Column(Modifier.weight(1f)) {
                        Text("Continue review", style = MaterialTheme.typography.titleMedium)
                        Text("${pass.mode?.title.orEmpty()} · ${pass.cursor} of ${pass.queue.size} seen",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.ArrowForward, null)
                }
            }
        }
        if (unsorted > 0) {
            Surface(onClick = { start(ReviewMode.Shuffle) }, enabled = !s.busy,
                shape = RoundedCornerShape(36.dp, 36.dp, 16.dp, 16.dp), color = c.primaryContainer) {
                Row(Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Shuffle unsorted", style = MaterialTheme.typography.headlineSmall)
                        Text(screenshotCount(unsorted), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = CircleShape, color = c.primary) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Shuffle, null, Modifier.size(19.dp))
                                Text("Start", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    ShuffleDeck(pool)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (mode in listOf(ReviewMode.Newest, ReviewMode.Oldest)) {
                    Surface(onClick = { start(mode) }, enabled = !s.busy, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp), color = c.surfaceContainerHigh) {
                        Text(mode.title, Modifier.padding(vertical = 16.dp, horizontal = 14.dp),
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        } else if (!s.loading && !canResume) {
            Text("No unsorted screenshots to review.", color = c.onSurfaceVariant)
        }
        if (available.isNotEmpty()) {
            Surface({ random(available) }, enabled = !s.busy, color = c.tertiaryContainer,
                shape = RoundedCornerShape(26.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Casino, null, Modifier.size(30.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Random screenshot", style = MaterialTheme.typography.titleMedium)
                        Text("From all collections", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.ArrowForward, null)
                }
            }
        }
        ReviewQueues(s, showMoves, showTrash)
    }
}

@Composable
private fun ShuffleDeck(pool: List<Shot>) {
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current
    var open by remember { mutableStateOf(preview) }
    LaunchedEffect(Unit) { open = true }
    val spread by animateFloatAsState(if (open) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Shuffle deck")
    Box(Modifier.size(118.dp, 134.dp), contentAlignment = Alignment.Center) {
        for (i in 0..2) {
            val shot = pool[(i * (pool.size / 3).coerceAtLeast(1)) % pool.size]
            val tilt = listOf(-14f, 14f, 1f)[i]
            AsyncImage(shot.uri, null, Modifier.size(78.dp, 110.dp).graphicsLayer {
                rotationZ = tilt * spread
                translationX = tilt.dp.toPx() * spread
                translationY = if (i == 2) 6.dp.toPx() else 0f
                shadowElevation = 6.dp.toPx()
                shape = RoundedCornerShape(14.dp)
            }.background(MaterialTheme.colorScheme.surfaceBright, RoundedCornerShape(14.dp))
                .padding(3.dp).clip(RoundedCornerShape(11.dp)), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun ReviewTopBar(title: String, close: () -> Unit, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalIconButton(close) { Icon(Icons.Rounded.Close, "Close") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        end()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveReview(
    s: GalleryState, root: Root, item: Shot, index: Int,
    close: () -> Unit, undo: () -> Unit, skip: () -> Unit, mark: () -> Unit,
    pick: () -> Unit, file: (String) -> Unit, tags: () -> Unit,
    showMoves: () -> Unit, showTrash: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    val pass = s.org.review
    val pins = remember(s.org.pins, root) { s.org.pins.filter(root::allows).take(6) }
    Column(Modifier.fillMaxSize()) {
        ReviewTopBar(pass.mode?.title ?: "Review", close) {
            FilledTonalIconButton(undo, enabled = pass.undo != null && !s.busy) {
                Icon(Icons.Rounded.Undo, "Undo last decision")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1} of ${pass.queue.size}", Modifier.weight(1f),
                color = c.primary, style = MaterialTheme.typography.titleMedium)
            Text(date(item.time, "d MMM yyyy  ·  HH:mm"), color = c.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
        }
        val fraction by animateFloatAsState((index + 1f) / pass.queue.size,
            MaterialTheme.motionScheme.fastEffectsSpec(), label = "Review progress")
        LinearProgressIndicator(progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val previewHeight = (maxHeight * .76f).coerceIn(220.dp, 710.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                key(item.key) {
                    ReviewPhoto(item, Modifier.fillMaxWidth().height(previewHeight),
                        swipe = if (s.busy) null else { gesture ->
                            when (gesture) {
                                ReviewSwipe.Left -> mark()
                                ReviewSwipe.Right -> skip()
                                ReviewSwipe.Up -> pick()
                            }
                        })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (path in pins) {
                        SuggestionChip(onClick = { file(path) }, enabled = !s.busy,
                            label = { Text(root.label(path), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                    AssistChip(pick, label = { Text(if (pins.isEmpty()) "Collection" else "More collections") },
                        enabled = !s.busy, leadingIcon = { Icon(painterResource(R.drawable.folder), null, Modifier.size(18.dp)) })
                }
                ReviewQueues(s, showMoves, showTrash)
            }
        }
        Surface(color = c.surfaceContainer, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(mark, enabled = !s.busy, colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = c.errorContainer, contentColor = c.onErrorContainer)) {
                    Icon(Icons.Rounded.DeleteOutline, "Mark for trash")
                }
                FilledTonalIconButton(tags, enabled = !s.busy) { Icon(Icons.Rounded.Sell, "Edit tags") }
                FilledTonalButton(skip, Modifier.weight(1f), enabled = !s.busy,
                    contentPadding = PaddingValues(8.dp)) { Text("Skip") }
                Button(pick, Modifier.weight(1f), enabled = !s.busy,
                    contentPadding = PaddingValues(8.dp)) { Text("File…") }
            }
        }
    }
}

@Composable
private fun ReviewDestination(s: GalleryState, root: Root, item: Shot, close: () -> Unit, pick: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val name = input.trim()
    val folders = remember(s.items, s.org.pins, s.org.moves, s.org.folders, root) {
        val physical = s.items.map { it.path }.distinct()
        (s.org.pins + (listOf(root.path) + physical + s.org.moves.values + s.org.folders)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, root::label))).distinct().filter(root::allows)
    }
    val matching = folders.filter { it != item.path && root.label(it).contains(name, ignoreCase = true) }
    val newFolder = name.isNotEmpty() && validName(name) && folders.none { root.label(it).equals(name, true) }
    Panel("File in collection", close) {
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            label = { Text("Find or create a collection") }, singleLine = true, shape = CircleShape,
            isError = name.isNotEmpty() && !validName(name))
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (newFolder) item {
                FolderRow("Create “$name”", "Queues a move to a new folder", highlight = true) { pick(root.path + name + "/") }
            }
            items(matching, key = { it }) { path ->
                FolderRow(root.label(path), path, highlight = path in s.org.pins) { pick(path) }
            }
        }
    }
}
