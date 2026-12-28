package dev.rez.screenshift

import androidx.compose.animation.AnimatedVisibility

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
fun Organize(s: GalleryState, vm: GalleryViewModel, openTrash: () -> Unit = {}, random: (List<Shot>) -> Unit = {}) {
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
        Box(Modifier.coveredByOverlay(review.active)) {
            ReviewHome(s, unsorted, item != null, random,
                { vm.change { it.copy(review = it.review.copy(active = true)) } },
                restart, { moves = true }, openTrash)
        }
        if (review.active) MotionLayer(closeReview) { dismiss ->
            Box {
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
                        showTrash = openTrash
                    )
                    if (destination) ReviewDestination(s, root, item, { destination = false }) {
                        destination = false
                        choose(it, false)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        ReviewTopBar(mode?.title ?: "Review", dismiss) {
                            Hint("Undo last decision") {
                                FilledTonalIconButton({ undoReview(vm) }, enabled = review.undo != null && !s.busy) {
                                    Icon(Icons.Rounded.Undo, "Undo last decision")
                                }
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
                            ReviewQueues(s, { moves = true }, openTrash)
                        }
                    }
                }
            }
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
    val pass = s.org.review
    val available = remember(s.items, s.org.trash) { s.items.filterNot { it.key in s.org.trash } }
    var order by rememberSaveable { mutableStateOf(ReviewMode.Shuffle) }
    var choosingOrder by rememberSaveable { mutableStateOf(false) }
    val marked = s.org.trash.size
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Organize", Modifier.weight(1f), style = MaterialTheme.typography.displaySmall)
            if (marked > 0) {
                FilledTonalButton(showTrash,
                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = c.errorContainer, contentColor = c.onErrorContainer)) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Trash")
                    Spacer(Modifier.width(7.dp))
                    Surface(shape = CircleShape, color = c.error, contentColor = c.onError) {
                        Text(marked.toString(), Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (canResume || pool.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(32.dp), color = c.surfaceContainer) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Review unsorted", style = MaterialTheme.typography.headlineSmall)
                            if (canResume) {
                                Text(pass.mode?.title ?: "Review in progress", style = MaterialTheme.typography.titleSmall,
                                    color = c.primary)
                                Text("${pass.cursor} of ${pass.queue.size} seen", style = MaterialTheme.typography.bodyMedium,
                                    color = c.onSurfaceVariant)
                            } else {
                                Text(screenshotCount(pool.size), style = MaterialTheme.typography.titleMedium, color = c.primary)
                            }
                        }
                        if (pool.isNotEmpty() && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f) {
                            ShuffleDeck(pool, order)
                        }
                    }
                    if (canResume) {
                        val progress = if (pass.queue.isEmpty()) 0f
                            else (pass.cursor.toFloat() / pass.queue.size).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp))
                        Button(resume, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !s.busy) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("Continue review")
                        }
                        if (pool.isNotEmpty()) {
                            FilledTonalButton({ choosingOrder = !choosingOrder },
                                Modifier.fillMaxWidth(), enabled = !s.busy) {
                                Text(if (choosingOrder) "Hide review options" else "New review")
                                Spacer(Modifier.width(6.dp))
                                Icon(if (choosingOrder) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                            }
                        }
                    }
                    AnimatedVisibility(pool.isNotEmpty() && (!canResume || choosingOrder)) {
                        ReviewOrderControls(order, { order = it }, enabled = !s.busy) {
                            choosingOrder = false
                            start(order)
                        }
                    }
                }
            }
        } else if (!s.loading) {
            Surface(shape = RoundedCornerShape(26.dp), color = c.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Review unsorted", style = MaterialTheme.typography.titleLarge)
                    Text("No unsorted screenshots to review.", color = c.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (available.isNotEmpty()) {
            Surface({ random(available) }, enabled = !s.busy, color = c.surfaceContainerLow,
                shape = RoundedCornerShape(28.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Emblem(Modifier.size(38.dp)) { Icon(Icons.Rounded.Casino, null, Modifier.size(20.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text("Random screenshot", style = MaterialTheme.typography.titleMedium)
                        Text("From all collections", style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ArrowForward, null, Modifier.size(19.dp))
                }
            }
        }
        if (s.org.moves.isNotEmpty()) ReviewQueues(s, showMoves, showTrash, includeTrash = false)
    }
}

@Composable
private fun ReviewOrderControls(order: ReviewMode, choose: (ReviewMode) -> Unit, enabled: Boolean, start: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Review order", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (choice in listOf(ReviewMode.Shuffle, ReviewMode.Newest, ReviewMode.Oldest)) {
                val active = order == choice
                val radius by animateDpAsState(if (active) 28.dp else 9.dp,
                    MaterialTheme.motionScheme.fastSpatialSpec(), label = "Order shape")
                val tint by animateColorAsState(if (active) c.tertiaryContainer else c.surfaceContainerHigh,
                    MaterialTheme.motionScheme.fastEffectsSpec(), label = "Order color")
                val ink = if (active) c.onTertiaryContainer else c.onSurfaceVariant
                Column(Modifier.weight(1f).clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
                    .background(tint).selectable(active, role = Role.RadioButton, onClick = {
                        if (!active) feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                        choose(choice)
                    })
                    .padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(when (choice) {
                        ReviewMode.Newest -> Icons.Rounded.ArrowDownward
                        ReviewMode.Oldest -> Icons.Rounded.ArrowUpward
                        else -> Icons.Rounded.Shuffle
                    }, null, Modifier.size(19.dp), tint = ink)
                    Text(choice.name, color = ink, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(when (order) {
            ReviewMode.Newest -> "Start with your most recent screenshot."
            ReviewMode.Oldest -> "Start with your earliest screenshot."
            else -> "See each screenshot once, in random order."
        }, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Button(start, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Start review")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ArrowForward, null, Modifier.size(19.dp))
        }
    }
}

@Composable
private fun ShuffleDeck(pool: List<Shot>, order: ReviewMode) {
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current
    var open by remember { mutableStateOf(preview) }
    LaunchedEffect(Unit) { open = true }
    val spread by animateFloatAsState(if (open) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Shuffle deck")
    val direction by animateFloatAsState(when (order) {
        ReviewMode.Oldest -> -1f
        ReviewMode.Newest -> 1f
        else -> 0f
    }, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Deck order")
    val ends = remember(pool) { pool.minWithOrNull(latestFirst) to pool.maxWithOrNull(latestFirst) }
    Box(Modifier.size(112.dp, 106.dp), contentAlignment = Alignment.Center) {
        for (i in 0..2) {
            val sample = pool[(i * (pool.size / 3).coerceAtLeast(1)) % pool.size]
            val shot = when {
                i != 2 -> sample
                order == ReviewMode.Newest -> ends.first ?: sample
                order == ReviewMode.Oldest -> ends.second ?: sample
                else -> sample
            }
            val tilt = listOf(-14f, 14f, 1f)[i]
            androidx.compose.animation.Crossfade(shot, Modifier.size(61.dp, 84.dp).graphicsLayer {
                rotationZ = tilt * spread + direction * 6f
                translationX = tilt.dp.toPx() * spread * (1f - .45f * kotlin.math.abs(direction))
                translationY = if (i == 2) 6.dp.toPx() else 0f
                shadowElevation = 6.dp.toPx()
                shape = RoundedCornerShape(14.dp)
            }.background(MaterialTheme.colorScheme.surfaceBright, RoundedCornerShape(14.dp))
                .padding(3.dp).clip(RoundedCornerShape(11.dp)), label = "Review cover") { cover ->
                AsyncImage(cover.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
fun ReviewTopBar(title: String, close: () -> Unit, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Hint("Close") {
            FilledTonalIconButton(close) { Icon(Icons.Rounded.Close, "Close") }
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        end()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    var controls by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val top by animateDpAsState(if (controls) 68.dp else 0.dp, label = "Review header")
        val bottom by animateDpAsState(if (!controls) 0.dp else if (pins.isEmpty()) 84.dp else 134.dp,
            label = "Review actions")
        key(item.key) {
            ReviewPhoto(item, Modifier.fillMaxSize().padding(top = top, bottom = bottom)) { controls = !controls }
        }
        androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter)) {
            Column {
                Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Hint("Close review") {
                        FilledTonalIconButton(close) { Icon(Icons.Rounded.Close, "Close review") }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text("${index + 1} of ${pass.queue.size}", style = MaterialTheme.typography.titleMedium)
                        val compact = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
                        Text(date(item.time, if (compact) "d MMM yyyy" else "d MMM yyyy  ·  HH:mm"), color = c.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    Hint("Undo last decision") {
                        IconButton(undo, enabled = pass.undo != null && !s.busy) {
                            Icon(Icons.Rounded.Undo, "Undo last decision")
                        }
                    }
                    Box {
                        Hint("Pending changes") {
                            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Pending changes") }
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Queued moves (${s.org.moves.size})") },
                                { menu = false; showMoves() }, enabled = s.org.moves.isNotEmpty())
                            DropdownMenuItem({ Text("Pending trash (${s.org.trash.size})") },
                                { menu = false; showTrash() })
                        }
                    }
                }
                val fraction by animateFloatAsState((index + 1f) / pass.queue.size,
                    MaterialTheme.motionScheme.fastEffectsSpec(), label = "Review progress")
                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    waveSpeed = 0.dp)
            }
        }
        androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter)) {
            Column {
                if (pins.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().height(50.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(pins) { path ->
                        ChoicePill(root.label(path), { file(path) }, enabled = !s.busy,
                            leading = { Icon(painterResource(R.drawable.folder), null, Modifier.size(17.dp)) })
                    }
                }
                Row(Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReviewAction("Move", Icons.Rounded.DriveFileMove, c.primary, c.onPrimary, !s.busy, pick)
                    ReviewAction("Tags", Icons.Rounded.Sell, c.surfaceContainerHigh, c.onSurface, !s.busy, tags)
                    ReviewAction("Skip", Icons.Rounded.SkipNext, c.surfaceContainerHigh, c.onSurface, !s.busy, skip)
                    ReviewAction("Trash", Icons.Rounded.DeleteOutline, c.surfaceContainerHigh, c.error, !s.busy, mark)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.ReviewAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                                 color: Color, ink: Color, enabled: Boolean, click: () -> Unit) {
    Button(click, modifier = Modifier.weight(1f).height(68.dp), enabled = enabled,
        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(22.dp), pressedShape = RoundedCornerShape(14.dp)),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink),
        contentPadding = PaddingValues(0.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Icon(icon, null, Modifier.size(24.dp))
            Text(label, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(11.sp, 15.sp))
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
    Panel("Queue a move", close) {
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
