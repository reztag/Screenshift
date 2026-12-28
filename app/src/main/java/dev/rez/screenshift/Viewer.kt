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
import kotlinx.coroutines.flow.first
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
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
    mark: (Shot,Boolean) -> Unit,
    notes: Map<String, List<PhotoNote>>, updateNotes: (Shot, List<PhotoNote>) -> Unit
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
    var placing by remember(shot.key) { mutableStateOf(false) }
    var draft by remember(shot.key) { mutableStateOf<NoteDraft?>(null) }
    val pins = notes[shot.key].orEmpty()
    val showTools = controls && !placing
    val topInset by animateDpAsState(if (showTools) 64.dp else 0.dp, tween(185), label = "Viewer header")
    val bottomInset by animateDpAsState(if (showTools) 76.dp else 0.dp, tween(185), label = "Viewer actions")
    val openingPainter = remember(anchor) { anchor?.openingPainter }
    DisposableEffect(anchor) { onDispose { anchor?.openingPainter = null } }
    PhotoLayer(close) { progress, dismiss ->
        // Hold the pixels already on screen through the morph. Upgrade once it lands.
        var opened by remember { mutableStateOf(false) }
        LaunchedEffect(progress) {
            snapshotFlow { progress.value }.first { it >= 1f }
            opened = true
            anchor?.openingPainter = null
        }
        Box(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)
                .photoBounds(anchor, shot, progress), userScrollEnabled = zoom == 1f && !placing,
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
                    val preview = if (page == initialPage) openingPainter else null
                    val request = remember(item.key, item.generation, opened, preview) {
                        if (!opened && preview != null) null else {
                            val limit = if (opened) 2048 else 480
                            ImageRequest.Builder(ctx).data(item.uri).size(limit, limit * 3)
                                .placeholderMemoryCacheKey(item.thumbnailKey()).build()
                        }
                    }
                    AsyncImage(request, item.name, Modifier.fillMaxSize()
                        .pointerInput(item.key, current, w, h, placing) {
                            detectTapGestures(onTap = { point ->
                                if (placing) {
                                    val local = (point - Offset(w/2, h/2) - offset) / zoom
                                    val x = .5f + local.x / (iw * fit)
                                    val y = .5f + local.y / (ih * fit)
                                    if (x in 0f..1f && y in 0f..1f) {
                                        draft = NoteDraft(null, PhotoNote(x, y, ""))
                                        placing = false
                                    }
                                } else controls = !controls
                            }, onDoubleTap = {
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
                        }, placeholder = preview, fallback = preview, contentScale = ContentScale.Fit)
                    if (current && showTools) {
                        pins.forEachIndexed { i, note ->
                            val x = w / 2 + (note.x - .5f) * iw * fit * zoom + offset.x
                            val y = h / 2 + (note.y - .5f) * ih * fit * zoom + offset.y
                            if (x in 0f..w && y in 0f..h) {
                                Box(Modifier.offset {
                                    val r = 24.dp.toPx()
                                    IntOffset((x - r).coerceIn(0f, (w - 2*r).coerceAtLeast(0f)).roundToInt(),
                                        (y - r).coerceIn(0f, (h - 2*r).coerceAtLeast(0f)).roundToInt())
                                }.size(48.dp).graphicsLayer { alpha = ((progress.value - .8f) * 5).coerceIn(0f, 1f) }
                                    .clip(CircleShape).clickable(onClickLabel = "Read note ${i + 1}") {
                                        draft = NoteDraft(i, note)
                                    }, contentAlignment = Alignment.Center) {
                                    NotePin(i + 1)
                                }
                            }
                        }
                    }
                }
            }
            val chrome = Modifier.graphicsLayer { alpha = ((progress.value - .72f) / .28f).coerceIn(0f, 1f) }
            androidx.compose.animation.AnimatedVisibility(showTools, chrome.align(Alignment.TopCenter),
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically { -it / 3 }) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    Color.Black.copy(.92f), Color.Black.copy(.7f), Color.Transparent)))
                    .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 30.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Hint("Back to gallery") {
                        FilledTonalIconButton(dismiss, shape = CircleShape) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to gallery")
                        }
                    }
                    Surface({ details = true }, Modifier.weight(1f).semantics { contentDescription = "Image details" },
                        color = Color.Transparent, contentColor = Color.White, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f, fill = false)) {
                                Text(date(shot.time, "d MMM yyyy"), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(date(shot.time, "HH:mm") + "  ·  ${pager.currentPage + 1} / ${items.size}",
                                    style = MaterialTheme.typography.labelMedium, color = Color.White.copy(.86f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(20.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        ViewerIcon("Add note", RoundedCornerShape(24.dp, 6.dp, 6.dp, 24.dp), { placing = true }) {
                            Icon(Icons.Rounded.AddComment, "Add note", Modifier.size(21.dp))
                        }
                        ViewerIcon("Open in another gallery", RoundedCornerShape(6.dp), {
                            val view = Intent(Intent.ACTION_VIEW).setDataAndType(shot.uri, "image/*")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(view, "Open in"))
                        }) {
                            Icon(painterResource(R.drawable.open_in), "Open in another gallery")
                        }
                        ViewerIcon("Share screenshot", RoundedCornerShape(6.dp, 24.dp, 24.dp, 6.dp), {
                            val share = Intent(Intent.ACTION_SEND).setType("image/*")
                                .putExtra(Intent.EXTRA_STREAM, shot.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(share, "Share screenshot"))
                        }) {
                            Icon(painterResource(R.drawable.send_photo), "Share screenshot")
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(showTools, chrome.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 4 }) {
                Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    Color.Transparent, Color.Black.copy(.73f)))).padding(top = 26.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center) {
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
        androidx.activity.compose.BackHandler(placing) { placing = false }
        if (placing) {
            // Keep the entire image available for placement, including the area behind the hint.
            Box(Modifier.align(Alignment.TopCenter).padding(10.dp)) {
                Text("Tap to pin a note · Back to cancel",
                    Modifier.background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.labelLarge)
            }
        }
        draft?.let { entry ->
            NoteEditor(entry, pins.size, { draft = null }) { text ->
                val updated = pins.toMutableList()
                when {
                    text == null && entry.index != null -> updated.removeAt(entry.index)
                    text != null && entry.index != null -> updated[entry.index] = entry.note.copy(text = text)
                    text != null -> updated.add(entry.note.copy(text = text))
                }
                updateNotes(shot, updated)
                draft = null
            }
        }
        if (details) Panel("Image details", { details = false }) {
            ImageDetails(shot, root, tags[shot.key].orEmpty(), pins, { index ->
                details = false
                draft = NoteDraft(index, pins[index])
            }) {
                details = false
                editTags(shot)
            }
        }
    }
}

@Composable
private fun ViewerIcon(label: String, shape: RoundedCornerShape, click: () -> Unit, icon: @Composable () -> Unit) {
    Hint(label) {
        Surface(click, Modifier.size(48.dp), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
    }
}

private data class NoteDraft(val index: Int?, val note: PhotoNote)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotePin(number: Int) {
    val c = MaterialTheme.colorScheme
    val shape = MaterialShapes.Cookie9Sided.toShape()
    Surface(shape = shape, shadowElevation = 3.dp, border = BorderStroke(1.5.dp, c.surface),
        color = c.tertiary, contentColor = c.onTertiary) {
        Box(Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Black)
        }
    }
}

private enum class NoteMode { Read, Edit, Delete }

@Composable
private fun NoteEditor(entry: NoteDraft, count: Int, dismiss: () -> Unit, save: (String?) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable(entry) { mutableStateOf(entry.note.text) }
    var mode by androidx.compose.runtime.saveable.rememberSaveable(entry) {
        mutableStateOf(if (entry.index == null) NoteMode.Edit else NoteMode.Read)
    }
    val number = (entry.index ?: count) + 1
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val c = MaterialTheme.colorScheme
    fun cancel() {
        if (entry.index == null || mode == NoteMode.Read) dismiss()
        else {
            text = entry.note.text
            mode = NoteMode.Read
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = ::cancel,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 22.dp).widthIn(max = 356.dp).fillMaxWidth(),
            shape = RoundedCornerShape(26.dp), color = c.surfaceContainerHigh) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotePin(number)
                    if (mode == NoteMode.Read) {
                        Spacer(Modifier.weight(1f))
                        Hint("Edit note") {
                            FilledTonalIconButton({ mode = NoteMode.Edit }) {
                                Icon(Icons.Rounded.Edit, "Edit note", Modifier.size(19.dp))
                            }
                        }
                        Hint("Delete note") {
                            IconButton({ mode = NoteMode.Delete }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete note", Modifier.size(21.dp), tint = c.error)
                            }
                        }
                    } else {
                        Text(when {
                            mode == NoteMode.Delete -> "Delete note?"
                            entry.index == null -> "Add note"
                            else -> "Edit note"
                        }, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (mode == NoteMode.Edit) {
                    TextField(text, { if (it.length <= 2000) text = it },
                        Modifier.fillMaxWidth().focusRequester(focus), shape = RoundedCornerShape(16.dp),
                        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = c.surfaceContainerLowest,
                            unfocusedContainerColor = c.surfaceContainerLowest),
                        placeholder = { Text("Write a note…") }, minLines = 1, maxLines = 5)
                    LaunchedEffect(Unit) { focus.requestFocus() }
                } else {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(entry.note.text, Modifier.fillMaxWidth().heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()).padding(start = 5.dp, end = 5.dp, bottom = 5.dp),
                            style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (mode != NoteMode.Read) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                        TextButton(::cancel) { Text("Cancel") }
                        if (mode == NoteMode.Delete) {
                            Button({ save(null) }, colors = ButtonDefaults.buttonColors(
                                containerColor = c.errorContainer, contentColor = c.onErrorContainer)) { Text("Delete") }
                        } else Button({ save(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageDetails(shot: Shot, root: Root, labels: Set<String>, notes: List<PhotoNote>,
                         readNote: (Int) -> Unit, editTags: () -> Unit) {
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
        if (notes.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            notes.forEachIndexed { index, note ->
                Surface({ readNote(index) }, shape = groupCorners(index, notes.size),
                    color = c.tertiaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${index + 1}", style = MaterialTheme.typography.titleMedium)
                        Text(note.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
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
            Hint(if (index == 0) "Copy file name" else "Copy folder path") {
                IconButton({
                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText(label, value))
                    if (android.os.Build.VERSION.SDK_INT < 33)
                        android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Rounded.ContentCopy, if (index == 0) "Copy file name" else "Copy folder path", tint = c.primary) }
            }
        }
    }
}
