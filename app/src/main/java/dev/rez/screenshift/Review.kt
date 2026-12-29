package dev.rez.screenshift

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
    val closeReview = { vm.change { it.copy(review = it.review.copy(active = false)) } }
    val openReview: (ReviewMode) -> Unit = { next ->
        if (next == review.mode && item != null) {
            vm.change { it.copy(review = it.review.copy(active = true)) }
        } else {
            vm.change { it.copy(review = ReviewState.start(next, unsorted)) }
        }
    }

    LaunchedEffect(mode, unsorted) {
        if (mode != null && mode != ReviewMode.Selected) {
            vm.change { org -> org.copy(review = org.review.include(unsorted)) }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.coveredByOverlay(review.active)) {
            ReviewHome(s, unsorted, random, openReview, { moves = true }, openTrash)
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
                        s, root, item, dismiss, { undoReview(vm) },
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
                            Text(if (s.loading) "Checking for screenshots…" else "All caught up",
                                style = MaterialTheme.typography.headlineLarge)
                            if (!s.loading && unsorted.isNotEmpty()) {
                                ActionButton({ vm.change { it.copy(review = ReviewState.start(ReviewMode.Shuffle, unsorted)) } }) {
                                    Text("Shuffle again")
                                }
                            }
                            ReviewQueues(s, { moves = true }, openTrash)
                        }
                    }
                }
            }
        }
    }

    if (moves) PendingMoves(s, root, vm) { moves = false }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReviewHome(
    s: GalleryState, pool: List<Shot>, random: (List<Shot>) -> Unit,
    start: (ReviewMode) -> Unit, showMoves: () -> Unit, showTrash: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    val available = remember(s.items, s.org.trash) { s.items.filterNot { it.key in s.org.trash } }
    val markedItems = remember(s.items, s.org.trash) { s.items.filter { it.key in s.org.trash } }
    val marked = s.org.trash.size
    val queuedMoves = s.org.moves.size
    val savedOrder = s.org.review.mode?.takeIf { it != ReviewMode.Selected } ?: ReviewMode.Shuffle
    var order by rememberSaveable { mutableStateOf(savedOrder) }
    val countFormat = remember { java.text.NumberFormat.getIntegerInstance() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fontScale = density.fontScale
        val twoUp = maxWidth >= 330.dp && fontScale <= 1.25f
        val spacious = maxHeight >= 580.dp && twoUp
        val bodyHeight = (maxHeight - 190.dp).coerceAtLeast(360.dp)
        val movesAllowance = if (queuedMoves > 0) 76.dp else 0.dp
        val bentoHeight = if (spacious) (bodyHeight * 0.28f).coerceIn(154.dp, 192.dp) else 86.dp
        val heroMinHeight = if (spacious) (bodyHeight - bentoHeight - movesAllowance - 12.dp).coerceAtLeast(310.dp) else 0.dp
        val artworkHeight = if (spacious) {
            (heroMinHeight * 0.38f).coerceIn(118.dp, 178.dp)
        } else 108.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Organize", style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.padding(bottom = 4.dp))
            if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            // Primary Hero: Spontaneous Review Unsorted
            Surface(
                shape = RoundedCornerShape(34.dp),
                color = c.surfaceContainer,
                modifier = Modifier.fillMaxWidth().then(if (spacious) Modifier.heightIn(min = heroMinHeight) else Modifier)
            ) {
                if (pool.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (spacious) Modifier.heightIn(min = heroMinHeight) else Modifier)
                            .padding(20.dp),
                        verticalArrangement = if (spacious) Arrangement.SpaceBetween
                        else Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = CircleShape,
                                    color = c.surfaceContainerHigh,
                                    contentColor = c.onSurfaceVariant
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            when (order) {
                                                ReviewMode.Newest -> Icons.Rounded.ArrowDownward
                                                ReviewMode.Oldest -> Icons.Rounded.ArrowUpward
                                                else -> Icons.Rounded.Shuffle
                                            },
                                            null,
                                            Modifier.size(14.dp)
                                        )
                                        Text(
                                            order.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text("Review unsorted", style = MaterialTheme.typography.headlineMedium)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    countFormat.format(pool.size),
                                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                    color = c.primary,
                                    maxLines = 1
                                )
                                Text(
                                    if (pool.size == 1) "left" else "unsorted",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = c.onSurfaceVariant
                                )
                            }
                        }

                        if (fontScale <= 1.3f) {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = if (spacious) 4.dp else 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ShuffleDeck(pool, order, artworkHeight)
                            }
                        }

                        ReviewOrderControls(order, { order = it }, enabled = !s.busy) {
                            start(order)
                        }
                    }
                } else if (!s.loading) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (spacious) Modifier.heightIn(min = heroMinHeight) else Modifier)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                    ) {
                        Emblem(Modifier.size(72.dp)) {
                            Icon(Icons.Rounded.DoneAll, null, Modifier.size(34.dp))
                        }
                        Text("All caught up", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "No unsorted screenshots waiting in this folder.",
                            color = c.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            // Conditional Queued Moves banner
            if (queuedMoves > 0) {
                Surface(
                    onClick = showMoves,
                    enabled = !s.busy,
                    shape = RoundedCornerShape(26.dp),
                    color = c.secondaryContainer,
                    contentColor = c.onSecondaryContainer
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(shape = RoundedCornerShape(14.dp), color = c.secondary, contentColor = c.onSecondary) {
                            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.folder), null, Modifier.size(20.dp))
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Queued moves", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${screenshotCount(queuedMoves)} ready to file",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSecondaryContainer.copy(alpha = 0.82f)
                            )
                        }
                        Icon(Icons.Rounded.ArrowForward, null, Modifier.size(20.dp))
                    }
                }
            }

            // Secondary Bento Pair: Random screenshot + Red Pending trash card
            val randomCard: @Composable (Modifier) -> Unit = { cardModifier ->
                RandomBentoCard(
                    available = available,
                    enabled = available.isNotEmpty() && !s.busy,
                    compact = !twoUp,
                    onClick = { random(available) },
                    modifier = cardModifier
                )
            }
            val trashCard: @Composable (Modifier) -> Unit = { cardModifier ->
                PendingTrashCard(
                    marked = marked,
                    estimate = if (marked > 0) trashEstimate(markedItems, marked) else null,
                    enabled = !s.busy,
                    compact = !twoUp,
                    onClick = showTrash,
                    modifier = cardModifier
                )
            }
            if (twoUp) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    randomCard(Modifier.weight(1f).height(bentoHeight))
                    trashCard(Modifier.weight(1f).height(bentoHeight))
                }
            } else {
                trashCard(Modifier.fillMaxWidth().heightIn(min = bentoHeight))
                randomCard(Modifier.fillMaxWidth().heightIn(min = bentoHeight))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RandomBentoCard(
    available: List<Shot>,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = c.tertiaryContainer,
        contentColor = c.onTertiaryContainer
    ) {
        if (compact) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(46.dp).background(c.tertiary, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Casino, null, Modifier.size(24.dp), tint = c.onTertiary)
                }
                Column(Modifier.weight(1f)) {
                    Text("Random screenshot", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (available.isEmpty()) "No screenshots" else "From all collections",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onTertiaryContainer.copy(alpha = 0.82f)
                    )
                }
                Icon(Icons.Rounded.ArrowForward, null, Modifier.size(20.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        Modifier.size(52.dp).background(c.tertiary, MaterialShapes.Cookie9Sided.toShape()),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Casino, null, Modifier.size(26.dp), tint = c.onTertiary)
                    }
                    Icon(
                        Icons.Rounded.ArrowOutward,
                        null,
                        Modifier.size(20.dp),
                        tint = c.onTertiaryContainer.copy(alpha = 0.72f)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "Random",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (available.isEmpty()) "No screenshots" else "From all collections",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onTertiaryContainer.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingTrashCard(
    marked: Int,
    estimate: String?,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.colorScheme
    val active = marked > 0
    val container = if (active) lerp(c.surfaceContainerHigh, c.errorContainer, 0.76f)
    else lerp(c.surfaceContainer, c.errorContainer, 0.16f)
    val content = if (active) c.onErrorContainer else c.onSurface
    val subtext = if (active) c.onErrorContainer.copy(alpha = 0.84f) else c.onSurfaceVariant
    val badgeFill = if (active) c.error else lerp(c.surfaceContainerHigh, c.errorContainer, 0.42f)
    val badgeInk = if (active) c.onError else c.error
    val stroke = BorderStroke(1.dp, c.error.copy(alpha = if (active) 0.36f else 0.16f))
    val detail = when {
        active && estimate != null -> "${screenshotCount(marked)} · $estimate"
        active -> "${screenshotCount(marked)} marked"
        else -> "Nothing marked"
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = container,
        contentColor = content,
        border = stroke
    ) {
        if (compact) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = badgeFill, contentColor = badgeInk) {
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(24.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Pending trash", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = subtext,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ArrowForward, null, Modifier.size(20.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(shape = RoundedCornerShape(18.dp), color = badgeFill, contentColor = badgeInk) {
                        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(26.dp))
                        }
                    }
                    if (active) {
                        Surface(
                            shape = CircleShape,
                            color = c.errorContainer,
                            contentColor = c.onErrorContainer,
                            border = BorderStroke(1.dp, c.error.copy(alpha = 0.45f))
                        ) {
                            Text(
                                marked.toString(),
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    } else {
                        Icon(
                            Icons.Rounded.ArrowOutward,
                            null,
                            Modifier.size(20.dp),
                            tint = c.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "Pending trash",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(16.sp, 22.sp)
                    )
                    Text(
                        if (active) (estimate ?: "${screenshotCount(marked)} marked") else "None marked",
                        style = MaterialTheme.typography.bodySmall,
                        color = subtext,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        Button(
            start,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(16.dp))
        ) {
            Text("Start review")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ArrowForward, null, Modifier.size(19.dp))
        }
    }
}

@Composable
private fun ShuffleDeck(pool: List<Shot>, order: ReviewMode, height: androidx.compose.ui.unit.Dp = 106.dp) {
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
    val scale = height / 106.dp
    val outerCorner = (14.dp * scale).coerceIn(14.dp, 20.dp)
    val innerCorner = (outerCorner - 3.dp).coerceAtLeast(11.dp)
    Box(Modifier.size(124.dp * scale, height), contentAlignment = Alignment.Center) {
        for (i in 0..2) {
            val sample = pool[(i * (pool.size / 3).coerceAtLeast(1)) % pool.size]
            val shot = when {
                i != 2 -> sample
                order == ReviewMode.Newest -> ends.first ?: sample
                order == ReviewMode.Oldest -> ends.second ?: sample
                else -> sample
            }
            val tilt = listOf(-14f, 14f, 1f)[i]
            androidx.compose.animation.Crossfade(shot, Modifier.size(64.dp * scale, 86.dp * scale).graphicsLayer {
                rotationZ = tilt * spread + direction * 6f
                translationX = tilt.dp.toPx() * scale * spread * (1f - .45f * kotlin.math.abs(direction))
                translationY = if (i == 2) 6.dp.toPx() * scale else 0f
                shadowElevation = 8.dp.toPx()
                shape = RoundedCornerShape(outerCorner)
            }.background(MaterialTheme.colorScheme.surfaceBright, RoundedCornerShape(outerCorner))
                .padding(3.dp).clip(RoundedCornerShape(innerCorner)), label = "Review cover") { cover ->
                AsyncImage(cover.thumbnailRequest(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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
    s: GalleryState, root: Root, item: Shot,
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
        AnimatedContent(
            targetState = item,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(tween(220), initialScale = .97f)) togetherWith
                    (fadeOut(tween(150)) + scaleOut(tween(160), targetScale = .97f))
            },
            contentKey = { it.key },
            label = "Review photo"
        ) { current ->
            ReviewPhoto(current, Modifier.fillMaxSize()) { controls = !controls }
        }
        AnimatedVisibility(
            controls,
            Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 5 },
            exit = fadeOut(tween(190)) + slideOutVertically(tween(190)) { -it / 5 }
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(
                        Color.Black.copy(.88f), Color.Black.copy(.58f), Color.Transparent
                    )))
                    .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Hint("Close review") {
                    FilledTonalIconButton(close) { Icon(Icons.Rounded.Close, "Close review") }
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(
                        date(item.time, "d MMM yyyy"),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        date(item.time, "HH:mm"),
                        color = Color.White.copy(.84f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
                Hint("Undo last decision") {
                    IconButton(undo, enabled = pass.undo != null && !s.busy) {
                        Icon(
                            Icons.Rounded.Undo,
                            "Undo last decision",
                            tint = Color.White.copy(if (pass.undo != null && !s.busy) 1f else .38f)
                        )
                    }
                }
                Box {
                    Hint("Pending changes") {
                        IconButton({ menu = true }) {
                            Icon(Icons.Rounded.MoreVert, "Pending changes", tint = Color.White)
                        }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Queued moves (${s.org.moves.size})") },
                            { menu = false; showMoves() }, enabled = s.org.moves.isNotEmpty())
                        DropdownMenuItem({ Text("Pending trash (${s.org.trash.size})") },
                            { menu = false; showTrash() })
                    }
                }
            }
        }
        AnimatedVisibility(
            controls,
            Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 },
            exit = fadeOut(tween(190)) + slideOutVertically(tween(190)) { it / 5 }
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(
                        Color.Transparent, Color.Black.copy(.72f), Color.Black.copy(.92f)
                    )))
                    .padding(top = 24.dp, bottom = 4.dp)
            ) {
                if (pins.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().height(50.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(pins) { path ->
                        ChoicePill(root.label(path), { file(path) }, enabled = !s.busy,
                            leading = { Icon(painterResource(R.drawable.folder), null, Modifier.size(17.dp)) })
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReviewPillAction("Move", Icons.Rounded.DriveFileMove, c.primary, c.onPrimary, !s.busy, pick)
                        ReviewPillAction("Skip", Icons.Rounded.SkipNext, c.secondaryContainer, c.onSecondaryContainer, !s.busy, skip)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReviewPillAction("Tags", Icons.Rounded.Sell, c.surfaceContainerHigh, c.onSurface, !s.busy, tags)
                        ReviewPillAction(
                            "Mark for trash",
                            Icons.Rounded.DeleteOutline,
                            lerp(c.surfaceContainerHigh, c.errorContainer, 0.36f),
                            c.onSurface,
                            !s.busy,
                            mark,
                            iconTint = c.error
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.ReviewPillAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    ink: Color,
    enabled: Boolean,
    click: () -> Unit,
    iconTint: Color = ink
) {
    Button(
        onClick = click,
        modifier = Modifier.weight(1f).height(48.dp),
        enabled = enabled,
        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(14.dp)),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = iconTint)
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(11.sp, 14.sp)
        )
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
