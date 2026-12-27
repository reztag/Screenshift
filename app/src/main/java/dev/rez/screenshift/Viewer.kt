package dev.rez.screenshift

import android.content.Intent
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    items: List<Shot>, initialPage: Int, anchor: GridAnchor?, root: Root, tags: Map<String,Set<String>>, marked: Set<String>,
    pageChanged: (String) -> Unit, close: () -> Unit, move: ((Shot) -> Unit)?, editTags: (Shot) -> Unit,
    mark: (Shot,Boolean) -> Unit
) {
    val pager = rememberPagerState(initialPage) { items.size }
    val shot = items.getOrNull(pager.currentPage) ?: return
    LaunchedEffect(pager.settledPage) {
        val key = items[pager.settledPage].key
        pageChanged(key)
        anchor?.follow(key, pager.settledPage)
        anchor?.hiddenKey = key
    }
    DisposableEffect(anchor) { onDispose { anchor?.hiddenKey = null } }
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
    val top by animateDpAsState(if (controls) 64.dp else 0.dp, tween(190), label = "Viewer header")
    val bottom by animateDpAsState(if (controls) 76.dp else 0.dp, tween(190), label = "Viewer actions")
    PhotoLayer(close) { progress, dismiss ->
        Box(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.fillMaxSize().padding(top = top, bottom = bottom)
                .photoBounds(anchor, shot, progress), userScrollEnabled = zoom == 1f,
                key = { items[it].key }) { page ->
                val item = items[page]
                val current = item.key == shot.key
                BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
                    val distance = kotlin.math.abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                    translationY = slide * progress.value.coerceIn(0f, 1f)
                    scaleX = 1f - .045f * distance - .15f * (translationY / size.height).coerceIn(0f, 1f)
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
                        ImageRequest.Builder(ctx).data(item.uri).size(2048, 6144)
                            .placeholderMemoryCacheKey(item.thumbnailKey()).build()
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
                                val open = progress.value.coerceIn(0f, 1f)
                                scaleX = 1f + (zoom - 1f) * open
                                scaleY = scaleX
                                translationX = offset.x * open
                                translationY = offset.y * open
                            }
                        }, contentScale = ContentScale.Fit)
                }
            }
            val chrome = Modifier.graphicsLayer { alpha = ((progress.value - .55f) / .45f).coerceIn(0f, 1f) }
            androidx.compose.animation.AnimatedVisibility(controls, chrome.align(Alignment.TopCenter),
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically { -it / 3 }) {
                Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(dismiss, shape = CircleShape) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to gallery")
                    }
                    Surface({ details = true }, Modifier.weight(1f).semantics { contentDescription = "Image details" },
                        color = Color.Transparent, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f, fill = false)) {
                                Text(date(shot.time, "d MMM yyyy"), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(date(shot.time, "HH:mm") + "  ·  ${pager.currentPage + 1} / ${items.size}",
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(20.dp))
                        }
                    }
                    FilledTonalIconButton({
                        val view = Intent(Intent.ACTION_VIEW).setDataAndType(shot.uri, "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(view, "Open in"))
                    }, shape = RoundedCornerShape(18.dp, 6.dp, 6.dp, 18.dp)) {
                        Icon(painterResource(R.drawable.open_in), "Open in another gallery")
                    }
                    FilledTonalIconButton({
                        val share = Intent(Intent.ACTION_SEND).setType("image/*")
                            .putExtra(Intent.EXTRA_STREAM, shot.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(share, "Share screenshot"))
                    }, shape = RoundedCornerShape(6.dp, 18.dp, 18.dp, 6.dp)) {
                        Icon(painterResource(R.drawable.send_photo), "Share screenshot")
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(controls, chrome.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 4 }) {
                Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
                    val pending = shot.key in marked
                    SelectionTools(
                        move = move?.let { action -> { action(shot) } },
                        tag = { editTags(shot) },
                        mark = { mark(shot, !pending) },
                        marked = pending
                    )
                }
            }
        }
        if (details) Panel("Image details", { details = false }) {
            ImageDetails(shot, root, tags[shot.key].orEmpty()) {
                details = false
                editTags(shot)
            }
        }
    }
}

@Composable
private fun ImageDetails(shot: Shot, root: Root, labels: Set<String>, editTags: () -> Unit) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val dimensions = if ((shot.width ?: 0) > 0 && (shot.height ?: 0) > 0)
        "${shot.width} × ${shot.height} px" else "Unknown"
    val size = shot.bytes?.let { android.text.format.Formatter.formatFileSize(ctx, it) } ?: "Unknown"
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(24.dp), color = c.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(date(shot.time, "EEEE, d MMM yyyy"), style = MaterialTheme.typography.titleLarge)
                if (shot.time > 0) {
                    val source = if ((shot.taken ?: 0) > 0) "Captured" else "Modified"
                    Text("$source at ${date(shot.time, "HH:mm:ss")}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Dimensions" to dimensions, "File size" to size).forEach { (label, value) ->
                Surface(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(18.dp),
                    color = c.surfaceContainerHigh) {
                    Column(Modifier.padding(14.dp)) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = c.primary)
                        Text(value, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FileDetail("File name", shot.name, 0)
            FileDetail("Folder · ${root.label(shot.path)}", shot.path, 1)
            Surface(editTags, shape = groupCorners(2, 3), color = c.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tags", style = MaterialTheme.typography.labelMedium, color = c.primary)
                        Text(labels.sorted().joinToString("  ·  ").ifEmpty { "Add tags" },
                            style = MaterialTheme.typography.bodyLarge)
                    }
                    Icon(Icons.Rounded.Edit, "Edit tags", tint = c.primary)
                }
            }
        }
    }
}

@Composable
private fun FileDetail(label: String, value: String, index: Int) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    Surface(shape = groupCorners(index, 3), color = c.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = c.primary)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton({
                ctx.getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText(label, value))
                if (android.os.Build.VERSION.SDK_INT < 33)
                    android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            }) { Icon(Icons.Rounded.ContentCopy, if (index == 0) "Copy file name" else "Copy folder path", tint = c.primary) }
        }
    }
}
