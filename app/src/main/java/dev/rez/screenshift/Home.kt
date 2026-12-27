package dev.rez.screenshift

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import coil3.compose.AsyncImage

private data class ViewerSession(val items: List<Shot>, val page: Int, val anchor: GridAnchor?)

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
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentTab by rememberUpdatedState(route)
    var gliding by remember { mutableStateOf(false) }
    LaunchedEffect(s.navigate) {
        s.navigate?.let { open(it); vm.navigated() }
    }
    var currentKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<ViewerSession?>(null) }
    val backdrop = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var barOrigin by remember { mutableStateOf(Offset.Zero) }
    val glass = android.os.Build.VERSION.SDK_INT >= 31 && !androidx.compose.ui.platform.LocalInspectionMode.current
    Box(Modifier.fillMaxSize().coveredByOverlay(viewer != null)) {
        NavHost(nav, startDestination = "Gallery", modifier = Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawWithContent {
                if (glass) {
                    backdrop.record { this@drawWithContent.drawContent() }
                    drawLayer(backdrop)
                } else drawContent()
            },
            enterTransition = { fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 14 } },
            exitTransition = { fadeOut(tween(130)) + scaleOut(tween(180), targetScale = .97f) },
            popEnterTransition = { fadeIn(tween(200)) + scaleIn(tween(220), initialScale = .97f) },
            popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 10 } }
        ) {
            composable("Gallery") {
                Gallery(s, vm, ask, settings, if (viewer == null) currentKey else null) { items, page, anchor ->
                    currentKey = items[page].key
                    viewer = ViewerSession(items, page, anchor)
                }
            }
            composable("Organize") {
                Organize(s, vm) { pool ->
                    viewer = ViewerSession(pool.shuffled(), 0, null)
                }
            }
            composable("Library") { LibraryScreen(s, vm) }
        }
        AnimatedVisibility(s.selected.isEmpty() && !(route == "Organize" && s.org.review.active),
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 12.dp),
            enter = slideInVertically(tween(210)) { it } + fadeIn(),
            exit = slideOutVertically(tween(150)) { it } + fadeOut()) {
            val c = MaterialTheme.colorScheme
            val shape = CircleShape
            Box(Modifier.widthIn(max = 410.dp).fillMaxWidth().height(68.dp)
                .graphicsLayer { shadowElevation = 9.dp.toPx(); this.shape = shape }
                .clip(shape)
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.46f),
                    Color.White.copy(.08f), c.primary.copy(.32f))), shape)
                .onGloballyPositioned { barOrigin = it.positionInRoot() }
                .pointerInput(nav, rtl) {
                    var last = ""
                    fun glide(x: Float) {
                        val index = (x * tabs.size / size.width).toInt().coerceIn(tabs.indices)
                        val target = tabs[if (rtl) tabs.lastIndex - index else index]
                        if (target != last) {
                            last = target
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            open(target)
                        }
                    }
                    try {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                gliding = true
                                last = currentTab
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                glide(it.x)
                            },
                            onDragCancel = { gliding = false },
                            onDragEnd = { gliding = false }
                        ) { change, _ ->
                            change.consume()
                            glide(change.position.x)
                        }
                    } finally { gliding = false }
                }) {
                if (glass && android.os.Build.VERSION.SDK_INT >= 31) {
                    var barSize by remember { mutableStateOf(IntSize.Zero) }
                    val density = LocalDensity.current.density
                    val effect = remember(barSize, density) {
                        if (barSize == IntSize.Zero) null else glassEffect(barSize, density)
                    }
                    Box(Modifier.matchParentSize().onSizeChanged { barSize = it }.graphicsLayer {
                        renderEffect = effect
                    }.drawWithContent {
                        val delta = origin - barOrigin
                        translate(delta.x, delta.y) { drawLayer(backdrop) }
                    })
                }
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                    c.surfaceContainerHigh.copy(if (glass) .42f else .91f),
                    c.surface.copy(if (glass) .63f else .92f), c.surface.copy(if (glass) .47f else .89f)))))
                BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
                    val width = maxWidth / tabs.size
                    val position by animateFloatAsState(tabs.indexOf(route).coerceAtLeast(0).toFloat(),
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Glass tab")
                    val stretch by animateFloatAsState(if (gliding) 1.1f else 1f,
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Glass stretch")
                    Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((width.toPx() * position).toInt(), 0) }
                        .width(width).fillMaxHeight()
                        .graphicsLayer { scaleX = stretch; scaleY = 1f + (stretch - 1f) * .55f }.clip(shape)
                        .background(Brush.linearGradient(listOf(Color.White.copy(.32f),
                            c.primary.copy(.34f), c.primary.copy(.17f), Color.White.copy(.25f))))
                        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.48f),
                            Color.Transparent, c.primary.copy(.32f))), shape))
                    Row(Modifier.fillMaxSize().selectableGroup()) {
                        for (name in tabs) {
                            val active = route == name
                            val ink by animateColorAsState(if (active) Color.White else c.onSurface,
                                label = "Tab contrast")
                            Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
                                .selectable(active, role = Role.Tab, onClick = { if (!active) open(name) }),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                CompositionLocalProvider(LocalContentColor provides ink) {
                                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                        when (name) {
                                            "Gallery" -> Icon(painterResource(R.drawable.shift_mono), null, Modifier.requiredSize(40.dp))
                                            "Organize" -> Icon(Icons.Rounded.Shuffle, null)
                                            else -> Icon(painterResource(R.drawable.folder), null)
                                        }
                                    }
                                    Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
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
            mark = { item, marked -> vm.mark(listOf(item), marked) })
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
            Text("Merge tags and collections, and use the saved pins, colors and grid size. Images and pending actions stay untouched.",
                Modifier.padding(16.dp))
            ActionButton({ vm.finishRestore(result) }, Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { Text("Merge metadata") }
        } else {
            Text("Choose an image for ${match.labels.joinToString()} or skip it.", Modifier.padding(horizontal = 16.dp))
            TextButton({ next++ }) { Text("Skip this match") }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(match.candidates) { item ->
                    Row(Modifier.fillMaxWidth().clickable {
                        result = result.copy(tags = result.tags + (item.key to (result.tags[item.key].orEmpty() + match.labels)))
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
