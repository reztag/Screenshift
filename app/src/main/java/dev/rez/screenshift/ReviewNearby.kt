package dev.rez.screenshift

import androidx.compose.animation.core.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.min

enum class ReviewSwipe { Left, Right, Up }

internal fun reviewAction(delta: Offset, threshold: Float): ReviewSwipe? = when {
    abs(delta.x) >= abs(delta.y) && delta.x < -threshold -> ReviewSwipe.Left
    abs(delta.x) >= abs(delta.y) && delta.x > threshold -> ReviewSwipe.Right
    abs(delta.y) > abs(delta.x) && delta.y < -threshold -> ReviewSwipe.Up
    else -> null
}

@Composable
fun ReviewPhoto(item: Shot, modifier: Modifier, swipe: ((ReviewSwipe) -> Unit)? = null) {
    var zoomed by remember(item.key) { mutableStateOf(false) }
    var translation by remember(item.key) { mutableStateOf(Offset.Zero) }
    var pane by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    var action by remember(item.key) { mutableStateOf<ReviewSwipe?>(null) }
    var drag by remember(item.key) { mutableStateOf(Offset.Zero) }
    val shift by animateOffsetAsState(drag, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Swipe")
    val magnification by animateFloatAsState(if (zoomed) 2.75f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Review zoom")
    val latestSwipe by rememberUpdatedState(swipe)
    val toggle = {
        zoomed = !zoomed
        translation = Offset.Zero
    }
    val shape = RoundedCornerShape(24.dp)
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current
    val reveal = remember(item.key) { Animatable(if (preview) 1f else 0f) }
    LaunchedEffect(item.key) { reveal.animateTo(1f, tween(165)) }

    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .onSizeChanged { pane = it }
        .pointerInput(item.key) { detectTapGestures(onDoubleTap = { toggle() }) }
        .pointerInput(item.key, zoomed, swipe != null) {
            if (!zoomed && swipe == null) return@pointerInput
            fun reset() {
                drag = Offset.Zero
                action = null
            }
            try {
                detectDragGestures(
                    onDragStart = { reset() },
                    onDragCancel = { reset() },
                    onDragEnd = {
                        val decision = action
                        reset()
                        decision?.let { latestSwipe?.invoke(it) }
                    }
                ) { change, motion ->
                    change.consume()
                    if (!zoomed) {
                        drag += motion
                        val next = reviewAction(drag, 58.dp.toPx())
                        if (next != null && next != action) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        action = next
                    } else {
                        val width = item.width?.takeIf { it > 0 } ?: pane.width.coerceAtLeast(1)
                        val height = item.height?.takeIf { it > 0 } ?: pane.height.coerceAtLeast(1)
                        val fit = min(pane.width.toFloat() / width, pane.height.toFloat() / height)
                        val boundX = ((width * fit * 2.75f - pane.width) / 2f).coerceAtLeast(0f)
                        val boundY = ((height * fit * 2.75f - pane.height) / 2f).coerceAtLeast(0f)
                        translation = Offset((translation.x + motion.x).coerceIn(-boundX, boundX),
                            (translation.y + motion.y).coerceIn(-boundY, boundY))
                    }
                }
            } finally { reset() }
        }) {
        AsyncImage(item.uri, item.name, Modifier.fillMaxSize().graphicsLayer {
            alpha = reveal.value
            scaleX = magnification * (.975f + .025f * reveal.value)
            scaleY = scaleX
            translationX = translation.x + shift.x.coerceIn(-160.dp.toPx(), 160.dp.toPx()) * .24f
            translationY = translation.y + shift.y.coerceIn(-160.dp.toPx(), 160.dp.toPx()) * .2f
            rotationZ = (shift.x / 100.dp.toPx()).coerceIn(-1.5f, 1.5f)
        }, contentScale = ContentScale.Fit)
        androidx.compose.animation.AnimatedContent(action, Modifier.align(Alignment.TopCenter).padding(12.dp),
            label = "Swipe action") { decision ->
            if (decision != null) {
                val colors = MaterialTheme.colorScheme
                Surface(shape = MaterialTheme.shapes.extraLarge,
                    color = if (decision == ReviewSwipe.Left) colors.errorContainer else colors.primaryContainer) {
                    Text(when (decision) {
                        ReviewSwipe.Left -> "Mark for trash"
                        ReviewSwipe.Right -> "Skip"
                        ReviewSwipe.Up -> "File…"
                    }, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        FilledTonalIconButton(toggle, Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
            Icon(if (zoomed) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn, if (zoomed) "Reset zoom" else "Zoom in")
        }
    }
}

@Composable
fun Nearby(s: GalleryState, vm: GalleryViewModel, item: Shot) {
    var minutes by rememberSaveable(item.key) { mutableIntStateOf(5) }
    var neighbourKey by rememberSaveable(item.key) { mutableStateOf<String?>(null) }
    var preferred by rememberSaveable(item.key) { mutableStateOf<String?>(null) }
    val nearby = remember(s.items, item, minutes) {
        if (item.time <= 0L) emptyList() else s.items.filter { candidate ->
            candidate.key != item.key && candidate.time > 0L &&
                abs(candidate.time - item.time) <= minutes * 60_000L
        }.sortedBy { abs(it.time - item.time) }
    }
    val neighbour = nearby.find { it.key == neighbourKey } ?: nearby.firstOrNull()
    val close = { vm.compare(null) }
    val c = MaterialTheme.colorScheme
    MotionLayer(close) { dismiss ->
        Column(Modifier.fillMaxSize().background(c.surface).safeDrawingPadding()) {
            ReviewTopBar("Compare nearby", dismiss)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${nearby.size} within $minutes minutes", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (minutes < 60 && item.time > 0L) TextButton({ minutes = when (minutes) {
                    5 -> 15
                    15 -> 30
                    else -> 60
                } }) { Text("Expand window") }
            }
            if (item.taken == null || item.taken <= 0L) {
                Text(if (item.time <= 0L) "This screenshot has no recorded time." else "Using file time when capture time is unavailable.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val height = (maxHeight * .73f).coerceIn(180.dp, 560.dp)
                Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComparePhoto(s, vm, item, preferred == item.key, {
                        preferred = item.key
                        vm.mark(listOf(item), false)
                    }, Modifier.weight(1f), Modifier.height(height))
                    if (neighbour != null) {
                        ComparePhoto(s, vm, neighbour, preferred == neighbour.key, {
                            preferred = neighbour.key
                            vm.mark(listOf(neighbour), false)
                        }, Modifier.weight(1f), Modifier.height(height))
                    } else {
                        Box(Modifier.weight(1f).height(height).background(c.surfaceContainer, RoundedCornerShape(24.dp)),
                            contentAlignment = Alignment.Center) {
                            Text("No nearby screenshots", Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (nearby.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(nearby, key = { it.key }) { shot ->
                        val current = shot.key == neighbour?.key
                        Surface(onClick = { neighbourKey = shot.key }, shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(62.dp).semantics { selected = current },
                            color = if (current) c.primary else c.surfaceContainerHigh) {
                            Box {
                                AsyncImage(shot.uri, shot.name, Modifier.fillMaxSize().padding(if (current) 4.dp else 0.dp)
                                    .clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                                if (shot.key in s.org.trash) Surface(Modifier.align(Alignment.BottomEnd),
                                    shape = RoundedCornerShape(topStart = 8.dp), color = c.errorContainer) {
                                    Icon(Icons.Rounded.DeleteOutline, "Marked for trash", Modifier.size(20.dp).padding(2.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparePhoto(s: GalleryState, vm: GalleryViewModel, item: Shot, preferred: Boolean,
                         keep: () -> Unit, modifier: Modifier, image: Modifier) {
    val marked = item.key in s.org.trash
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ReviewPhoto(item, image.fillMaxWidth())
        Text(date(item.time, "d MMM · HH:mm:ss"), style = MaterialTheme.typography.titleMedium)
        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(keep, Modifier.weight(1f), enabled = !s.busy,
                contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(if (preferred && !marked) "Kept" else "Keep")
            }
            FilledTonalIconButton({ vm.mark(listOf(item), !marked) }, enabled = !s.busy,
                colors = if (marked) IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer)
                else IconButtonDefaults.filledTonalIconButtonColors()) {
                Icon(if (marked) Icons.Rounded.RestoreFromTrash else Icons.Rounded.DeleteOutline,
                    if (marked) "Unmark ${item.name}" else "Mark ${item.name} for trash")
            }
        }
    }
}
