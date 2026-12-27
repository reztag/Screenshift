package dev.rez.screenshift

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlin.math.min

@Composable
fun ScreenshotViewer(
    items: List<Shot>, initialPage: Int, root: Root, tags: Map<String,Set<String>>, marked: Set<String>,
    pageChanged: (String) -> Unit, close: () -> Unit, move: ((Shot) -> Unit)?, editTags: (Shot) -> Unit,
    mark: (Shot,Boolean) -> Unit, compare: (Shot) -> Unit
) {
    val pager = rememberPagerState(initialPage) { items.size }
    val shot = items.getOrNull(pager.currentPage) ?: return
    LaunchedEffect(pager.settledPage) { pageChanged(items[pager.settledPage].key) }
    val ctx = LocalContext.current
    var controls by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf(false) }
    var zoom by remember(shot.key) { mutableFloatStateOf(1f) }
    var offset by remember(shot.key) { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(shot.key) { onDispose { zoomJob?.cancel() } }
    var pull by remember { mutableFloatStateOf(0f) }
    val slide by animateFloatAsState(pull, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Pull down")
    MotionLayer(close) { dismiss ->
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = zoom == 1f,
                key = { items[it].key }) { page ->
                val item = items[page]
                val current = item.key == shot.key
                BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
                    val distance = kotlin.math.abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                    translationY = slide
                    scaleX = 1f - .045f * distance - .15f * (slide / size.height).coerceIn(0f, 1f)
                    scaleY = scaleX
                    alpha = 1f - .28f * distance
                    clip = true
                }) {
                    val w = constraints.maxWidth.toFloat()
                    val h = constraints.maxHeight.toFloat()
                    val iw = item.width?.takeIf { it > 0 }?.toFloat() ?: w
                    val ih = item.height?.takeIf { it > 0 }?.toFloat() ?: h
                    val fit = min(w / iw, h / ih)
                    val readable = (w / (iw * fit)).coerceIn(2.6f, 30f)
                    fun adjust(scale: Float, shift: Offset) {
                        zoom = scale.coerceIn(1f, maxOf(6f, readable))
                        val dx = ((iw * fit * zoom - w) / 2).coerceAtLeast(0f)
                        val dy = ((ih * fit * zoom - h) / 2).coerceAtLeast(0f)
                        offset = Offset(shift.x.coerceIn(-dx, dx), shift.y.coerceIn(-dy, dy))
                    }
                    val transform = rememberTransformableState { centroid: Offset, factor: Float, pan: Offset, _: Float ->
                        if (current) {
                            zoomJob?.cancel()
                            val anchor = centroid - Offset(w / 2, h / 2)
                            adjust(zoom * factor, (offset - anchor) * factor + anchor + pan)
                        }
                    }
                    val request = remember(item.key, item.generation) {
                        ImageRequest.Builder(ctx).data(item.uri).size(2048, 6144).build()
                    }
                    AsyncImage(request, item.name, Modifier.fillMaxSize()
                        .pointerInput(item.key, current, w, h) {
                            detectTapGestures(onTap = { controls = !controls }, onDoubleTap = {
                                zoomJob?.cancel()
                                val from = zoom
                                val origin = offset
                                val target = if (from > 1f) 1f else readable
                                val end = (Offset(w/2, h/2) - it) * (target - 1f)
                                zoomJob = scope.launch {
                                    animate(0f, 1f, animationSpec = tween(220)) { t, _ ->
                                        adjust(from + (target - from) * t, origin + (end - origin) * t)
                                    }
                                    adjust(target, end)
                                }
                            })
                        }.pointerInput(item.key, current, zoom > 1f) {
                            if (zoom == 1f) {
                                try {
                                    detectVerticalDragGestures(
                                        onDragCancel = { pull = 0f },
                                        onDragEnd = { if (pull > 90.dp.toPx()) dismiss() else pull = 0f }
                                    ) { _, delta -> pull = (pull + delta).coerceAtLeast(0f) }
                                } finally { pull = 0f }
                            }
                        }.transformable(transform, canPan = { zoom > 1f }).graphicsLayer {
                            if (current) {
                                scaleX = zoom; scaleY = zoom
                                translationX = offset.x; translationY = offset.y
                            }
                        }, contentScale = ContentScale.Fit)
                }
            }
            androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter),
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically { -it / 3 }) {
                Row(Modifier.fillMaxWidth().background(Color.Black.copy(.78f)), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(dismiss) { Icon(Icons.Rounded.Close,"Close", tint = Color.White) }
                    Text("${pager.currentPage + 1} / ${items.size}", Modifier.weight(1f), color = Color.White)
                    IconButton({ details = true }) { Icon(Icons.Rounded.Info, "Image details", tint = Color.White) }
                    IconButton({
                        val share = Intent(Intent.ACTION_SEND).setType("image/*")
                            .putExtra(Intent.EXTRA_STREAM, shot.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(share, "Share screenshot"))
                    }) { Icon(Icons.Rounded.Share, "Share", tint = Color.White) }
                }
            }
            androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 4 }) {
                Surface(Modifier.padding(10.dp),
                    shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(date(shot.time, "d MMM yyyy  ·  HH:mm"), style = MaterialTheme.typography.titleMedium)
                        Text((listOf(root.label(shot.path)) + tags[shot.key].orEmpty().map { "#$it" }).joinToString("  "),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ editTags(shot) }) { Icon(Icons.Rounded.Edit,"Edit tags") }
                            IconButton({ compare(shot) }) { Icon(Icons.Rounded.Compare,"Compare nearby") }
                            val pending = shot.key in marked
                            IconButton({ mark(shot,!pending) }) {
                                Icon(if (pending) Icons.Rounded.RestoreFromTrash else Icons.Rounded.DeleteOutline,
                                    if (pending) "Unmark" else "Mark for deletion")
                            }
                            if (move != null) ActionButton({ move(shot) }) { Text("Move") }
                        }
                    }
                }
            }
        }
        if (details) Panel("Image details", { details = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(shot.name, style = MaterialTheme.typography.titleMedium)
                Text(shot.path)
                Text(date(shot.time))
                Text("${shot.width} × ${shot.height} px  ·  ${android.text.format.Formatter.formatFileSize(ctx, shot.bytes ?: 0)}")
                Text(tags[shot.key].orEmpty().joinToString(" ") { "#$it" })
            }
        }
    }
}
