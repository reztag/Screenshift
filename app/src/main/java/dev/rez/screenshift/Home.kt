package dev.rez.screenshift

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ViewerSession(val items: List<Shot>, val page: Int, val anchor: GridAnchor?)

private fun tabEmphasis(index: Int, position: Float) = (1f - abs(index - position)).coerceAtLeast(0f)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingTabs(tabs: List<String>, route: String, open: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val active = tabs.indexOf(route).coerceAtLeast(0)
    val latestActive by rememberUpdatedState(active)
    val latestOpen by rememberUpdatedState(open)
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val settle = motion.fastSpatialSpec<Float>()
    var position by remember { mutableFloatStateOf(active.toFloat()) }
    var gliding by remember { mutableStateOf(false) }
    LaunchedEffect(active, gliding) {
        if (!gliding) {
            animate(position, active.toFloat(), animationSpec = settle) { value, _ ->
                if (!gliding) position = value.coerceIn(0f, tabs.lastIndex.toFloat())
            }
        }
    }
    val stretch by animateFloatAsState(if (gliding) 1.04f else 1f, settle, label = "Tab press")
    val labelStyle = MaterialTheme.typography.labelLarge
    val height = maxOf(60.dp, with(density) { labelStyle.lineHeight.toDp() } + 20.dp)
    val slots = tabs.size + 1
    Surface(Modifier.widthIn(max = 338.dp).fillMaxWidth(.94f).height(height),
        shape = CircleShape, color = c.primaryContainer, shadowElevation = 8.dp) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp).pointerInput(tabs, rtl, haptic) {
            var grabbed = 0f
            var last = 0
            fun slotAt(x: Float): Float {
                val fromStart = if (rtl) size.width - x else x
                return fromStart / size.width * slots
            }
            try {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        val pressedSlot = slotAt(it.x)
                        var right = 0f
                        last = tabs.indices.firstOrNull { index ->
                            right += 1f + tabEmphasis(index, position)
                            pressedSlot < right
                        } ?: tabs.lastIndex
                        gliding = true
                        if (last != latestActive) {
                            position = last.toFloat()
                            latestOpen(tabs[last])
                        }
                        grabbed = position - pressedSlot
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragCancel = { gliding = false },
                    onDragEnd = { gliding = false }
                ) { change, _ ->
                    change.consume()
                    position = (slotAt(change.position.x) + grabbed).coerceIn(0f, tabs.lastIndex.toFloat())
                    // Give each boundary a small dead zone so a resting thumb cannot flip tabs.
                    val bias = if (position >= last) .42f else .58f
                    val target = (position + bias).toInt().coerceIn(tabs.indices)
                    if (target != last) {
                        last = target
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        latestOpen(tabs[target])
                    }
                }
            } finally {
                gliding = false
            }
        }) {
            val unit = maxWidth / slots
            val iconWithLabel = unit * 2 >= 132.dp && density.fontScale <= 1.2f
            val labelWidth = with(density) {
                val reserved = if (iconWithLabel) 45.dp else 14.dp
                (unit * 2 - reserved).roundToPx().coerceAtLeast(0)
            }
            Box(Modifier.offset { IntOffset((unit.toPx() * position).roundToInt(), 0) }
                .width(unit * 2).fillMaxHeight().graphicsLayer { scaleX = stretch }
                .background(c.primary, CircleShape))
            Row(Modifier.fillMaxSize().selectableGroup()) {
                var start = 0f
                tabs.forEachIndexed { index, name ->
                    val selected = index == active
                    val emphasis = tabEmphasis(index, position)
                    val weight = 1f + emphasis
                    val center = start + weight / 2
                    start += weight
                    val pillDepth = minOf(center - position, position + 2f - center)
                    val ink = lerp(c.onPrimaryContainer, c.onPrimary, ((pillDepth + .08f) / .16f).coerceIn(0f, 1f))
                    val labelVisibility by animateFloatAsState(if (selected || gliding) 1f else 0f,
                        motion.fastEffectsSpec(), label = "Tab label visibility")
                    val reveal = ((emphasis - .35f) / .65f).coerceIn(0f, 1f) * labelVisibility
                    val icon = when (index) {
                        0 -> Icons.Rounded.PhotoLibrary
                        1 -> Icons.Rounded.Shuffle
                        else -> Icons.Rounded.Folder
                    }
                    FloatingTabLabel(name, icon, ink, reveal, labelWidth, iconWithLabel,
                        Modifier.weight(weight).fillMaxHeight().clip(CircleShape)
                            .selectable(selected, role = Role.Tab, onClick = { if (!selected) open(name) })
                            .semantics { contentDescription = name })
                }
            }
        }
    }
}

@Composable
private fun FloatingTabLabel(name: String, icon: ImageVector, ink: Color, reveal: Float,
                             labelWidth: Int, iconWithLabel: Boolean, modifier: Modifier) {
    Layout(
        content = {
            Icon(icon, null, Modifier.size(24.dp).graphicsLayer {
                alpha = if (iconWithLabel) 1f else 1f - reveal
            }, tint = ink)
            Text(name, Modifier.graphicsLayer { alpha = reveal }.clearAndSetSemantics {},
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge)
        },
        modifier = modifier
    ) { measurables, bounds ->
        val glyph = measurables[0].measure(Constraints(maxWidth = bounds.maxWidth, maxHeight = bounds.maxHeight))
        // Keep the label at its final measured width while the pill and icon move.
        val label = measurables[1].measure(Constraints(maxWidth = labelWidth, maxHeight = bounds.maxHeight))
        val width = bounds.maxWidth
        val height = bounds.maxHeight
        layout(width, height) {
            val spacing = 7.dp.roundToPx()
            val revealedWidth = if (iconWithLabel) ((label.width + spacing) * reveal).roundToInt() else 0
            val iconStart = (width - glyph.width - revealedWidth) / 2
            glyph.placeRelative(iconStart, (height - glyph.height) / 2)
            val labelStart = if (iconWithLabel) iconStart + glyph.width + spacing else (width - label.width) / 2
            label.placeRelative(labelStart, (height - label.height) / 2)
        }
    }
}

// Give each destination a real, opaque surface. Otherwise both screens' text
// overlaps when NavHost lays out the previous destination during a back swipe.
@Composable
private fun AnimatedContentScope.Screen(content: @Composable () -> Unit) {
    val rounding by transition.animateFloat(
        transitionSpec = { tween(260, easing = LinearEasing) }, label = "Screen corners"
    ) { if (it == EnterExitState.Visible) 0f else 32f }
    Box(Modifier.fillMaxSize().graphicsLayer {
        clip = rounding > 0f
        if (clip) shape = RoundedCornerShape(rounding.dp)
    }.background(MaterialTheme.colorScheme.surface)) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Home(s: GalleryState, vm: GalleryViewModel, ask: () -> Unit, settings: () -> Unit) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "Gallery"
    fun open(target: String) {
        nav.navigate(target) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val tabs = remember { listOf("Gallery", "Organize", "Library") }
    LaunchedEffect(s.filter) {
        s.filter?.let {
            nav.navigate("Browse/${android.net.Uri.encode(it)}") { launchSingleTop = true }
            vm.consumeFilter()
        }
    }
    var currentKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<ViewerSession?>(null) }
    Box(Modifier.fillMaxSize().coveredByOverlay(viewer != null)) {
        NavHost(nav, startDestination = "Gallery", modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 14 } },
            exitTransition = { fadeOut(tween(130)) + scaleOut(tween(180), targetScale = .97f) },
            popEnterTransition = {
                fadeIn(tween(155)) + scaleIn(tween(260, easing = LinearEasing), initialScale = .95f)
            },
            popExitTransition = {
                // NavHost seeks these specs with Android's already-eased gesture progress.
                scaleOut(tween(260, easing = LinearEasing), targetScale = .86f) +
                    slideOutHorizontally(tween(260, easing = LinearEasing)) { it / 24 } +
                    fadeOut(keyframes { durationMillis = 260; .80f at 204 })
            }
        ) {
            composable("Gallery") {
                Screen {
                    Gallery(s, vm, ask, settings, if (viewer == null) currentKey else null) { items, page, anchor ->
                        currentKey = items[page].key
                        viewer = ViewerSession(items, page, anchor)
                    }
                }
            }
            composable("Organize") {
                Screen {
                    Organize(s, vm, openTrash = { nav.navigate("PendingTrash") { launchSingleTop = true } }) { pool ->
                        viewer = ViewerSession(pool.shuffled(), 0, null)
                    }
                }
            }
            composable("Library") { Screen { LibraryScreen(s, vm) } }
            composable("PendingTrash") {
                Screen { PendingTrash(s, vm) { nav.popBackStack() } }
            }
            composable("Browse/{filter}") { entry ->
                val filter = requireNotNull(entry.arguments?.getString("filter"))
                val tag = filter.startsWith("#")
                val shots = remember(s.items, filter, s.org.tags) {
                    if (tag) s.items.filter { filter.drop(1) in s.org.tags[it.key].orEmpty() }
                    else s.items.filter { it.path == filter }
                }
                val title = if (tag) filter else s.root?.label(filter).orEmpty()
                Screen {
                    Gallery(s.copy(items = shots), vm, ask, settings, if (viewer == null) currentKey else null,
                        libraryTitle = title, up = { nav.popBackStack() }) { items, page, anchor ->
                        currentKey = items[page].key
                        viewer = ViewerSession(items, page, anchor)
                    }
                }
            }
        }
        AnimatedVisibility(route in tabs && s.selected.isEmpty() && !(route == "Organize" && s.org.review.active),
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 12.dp),
            enter = fadeIn() + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
            exit = fadeOut() + slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it }) {
            FloatingTabs(tabs, route, ::open)
        }
    }
    viewer?.let { session ->
        ScreenshotViewer(session.items, session.page, session.anchor, s.root ?: return, s.org.tags, s.org.trash,
            close = { currentKey = null; viewer = null },
            pageChanged = { if (session.anchor != null) currentKey = it },
            move = if (s.access == Access.Full) ({ item ->
                currentKey = null
                viewer = null
                if (session.anchor == null) open("Gallery")
                vm.select(item)
                vm.destinations(true)
            }) else null,
            editTags = { vm.editTags(listOf(it)) },
            mark = { item, marked -> vm.mark(listOf(item), marked) },
            notes = s.org.notes,
            updateNotes = { item, list ->
                vm.change { org ->
                    org.copy(notes = if (list.isEmpty()) org.notes - item.key else org.notes + (item.key to list))
                }
            })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BusyPanel(label: String, progress: Pair<Int,Int>?) {
    // Avoid flashing a modal for quick reads and single-file operations.
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(240); visible = true }
    if (visible) Dialog(onDismissRequest = {}) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (progress == null) LoadingIndicator(Modifier.size(52.dp))
                Text(if (progress == null) label else "Moving screenshots", style = MaterialTheme.typography.headlineSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (progress != null) {
                    val fraction by animateFloatAsState(progress.first.toFloat() / progress.second,
                        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Files moved")
                    LinearProgressIndicator(progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(9.dp))
                    Text("${progress.first} of ${progress.second}", style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun RestorePanel(restore: Restore, vm: GalleryViewModel) {
    var next by remember(restore) { mutableIntStateOf(0) }
    var result by remember(restore) { mutableStateOf(restore.merged) }
    val match = restore.choices.getOrNull(next)
    Panel("Restore metadata", { vm.finishRestore(null) }) {
        Text("${restore.matched} matched  ·  ${restore.missing} unavailable  ·  ${restore.choices.size - next} to review",
            Modifier.padding(16.dp))
        if (match == null) {
            Text("Merge tags, notes and collections, and use the saved pins, colors and grid size. Images and pending actions stay untouched.",
                Modifier.padding(16.dp))
            ActionButton({ vm.finishRestore(result) }, Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { Text("Merge metadata") }
        } else {
            val metadata = (match.labels + listOfNotNull(if (match.notes.isEmpty()) null else "${match.notes.size} note(s)")).joinToString()
            Text("Choose an image for $metadata or skip it.", Modifier.padding(horizontal = 16.dp))
            TextButton({ next++ }) { Text("Skip this match") }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(match.candidates) { item ->
                    Row(Modifier.fillMaxWidth().clickable {
                        result = result.copy(
                            tags = if (match.labels.isEmpty()) result.tags else result.tags +
                                (item.key to (result.tags[item.key].orEmpty() + match.labels)),
                            notes = if (match.notes.isEmpty()) result.notes else result.notes +
                                (item.key to (result.notes[item.key].orEmpty() + match.notes).distinct()))
                        next++
                    }.padding(12.dp)) {
                        AsyncImage(item.uri, null, Modifier.size(64.dp))
                        Text(item.path + item.name + "\n" + date(item.time), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
