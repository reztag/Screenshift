package dev.rez.screenshift

import android.text.format.Formatter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun trashEstimate(items: List<Shot>, marked: Int): String {
    val estimate = remember(items) { items.sumOf { (it.bytes ?: 0L).coerceAtLeast(0L) } }
    val size = Formatter.formatShortFileSize(LocalContext.current, estimate)
    return if (items.count { it.bytes != null } == marked) size
        else if (estimate > 0L) "at least $size" else "size unavailable"
}

@Composable
fun ReviewQueues(s: GalleryState, moves: () -> Unit, trash: () -> Unit, includeTrash: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (s.org.moves.isNotEmpty()) {
            Surface(onClick = moves, color = c.secondaryContainer,
                shape = if (!includeTrash) RoundedCornerShape(24.dp) else RoundedCornerShape(24.dp, 24.dp, 8.dp, 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.folder), null)
                    Text("${s.org.moves.size} queued for filing", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.Rounded.ArrowForward, null)
                }
            }
        }
        if (includeTrash) TrashShortcut(s, trash, joined = s.org.moves.isNotEmpty())
    }
}

@Composable
internal fun TrashShortcut(s: GalleryState, trash: () -> Unit, joined: Boolean = false) {
    val items = remember(s.items, s.org.trash) { s.items.filter { it.key in s.org.trash } }
    val count = s.org.trash.size
    val c = MaterialTheme.colorScheme
    Surface(onClick = trash, color = c.surfaceContainerHigh,
            shape = if (!joined) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp, 8.dp, 24.dp, 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.DeleteOutline, null, tint = c.error)
                Column(Modifier.weight(1f)) {
                    Text("Pending trash", style = MaterialTheme.typography.titleMedium)
                    if (count > 0) Text("$count marked · ${trashEstimate(items, count)}", style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.ArrowForward, null)
            }
    }
}

@Composable
internal fun ConfirmTrash(batch: List<Shot>, cancel: () -> Unit, proceed: () -> Unit) {
    val c = MaterialTheme.colorScheme
    androidx.compose.ui.window.Dialog(onDismissRequest = cancel,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 22.dp).widthIn(max = 380.dp).fillMaxWidth(),
            shape = RoundedCornerShape(30.dp), color = c.surfaceContainerHigh) {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    batch.take(3).forEach { shot ->
                        AsyncImage(shot.thumbnailRequest(), null, Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop)
                    }
                    if (batch.size > 3) {
                        Surface(shape = CircleShape, color = c.secondaryContainer) {
                            Text("+${batch.size - 3}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Text("Move ${screenshotCount(batch.size)} to trash?", style = MaterialTheme.typography.headlineSmall)
                Text("Android will ask you to confirm. You can recover these images from your gallery until the trash is emptied.",
                    color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(cancel, Modifier.weight(1f).heightIn(min = 50.dp),
                        contentPadding = PaddingValues(6.dp)) { Text("Cancel") }
                    Button(proceed, Modifier.weight(1.5f).heightIn(min = 50.dp),
                        contentPadding = PaddingValues(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.error, contentColor = c.onError)) {
                        Text("Move to trash")
                    }
                }
            }
        }
    }
}

@Composable
fun PendingTrash(s: GalleryState, vm: GalleryViewModel, close: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val marked = remember(s.items, s.org.trash, s.org.identities) {
        s.items.filter { it.key in s.org.trash && s.org.identities[it.key]?.matchesSource(it) == true }
    }
    val available = remember(marked) { marked.mapTo(linkedSetOf(), Shot::key) }
    val missing = s.org.trash - available
    var picked by remember { mutableStateOf(emptySet<String>()) }
    val selected = picked.intersect(available)
    var preview by remember { mutableStateOf<String?>(null) }
    val page = preview?.let { key -> marked.indexOfFirst { it.key == key } } ?: -1
    val batch = remember(marked, selected) { marked.filter { it.key in selected } }
    val canAct = !s.busy && !s.loading
    LaunchedEffect(available) { picked = picked.intersect(available) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Back") {
                FilledTonalIconButton(close) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
            }
            Text("Pending trash", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        }
        if (s.org.trash.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Emblem(Modifier.size(84.dp)) { Icon(Icons.Rounded.Done, null, Modifier.size(38.dp)) }
                Text("Nothing pending", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall)
                Text("Screenshots you mark for trash will appear here.", Modifier.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                FilledTonalButton(close) { Text("Done") }
            }
        } else {
            LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(shape = RoundedCornerShape(26.dp), color = c.secondaryContainer) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("${marked.size} ready · ${trashEstimate(marked, marked.size)}",
                                style = MaterialTheme.typography.titleLarge)
                            Text(if (s.access != Access.Full) "Allow full photo access to move images to Android trash."
                                else "These are still in your gallery. Tap a screenshot to preview it or use the circles to select.",
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (missing.isNotEmpty() && !s.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainerHigh) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${missing.size} changed or unavailable", Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium)
                            TextButton({ vm.change { it.copy(trash = it.trash - missing) } }, enabled = canAct) {
                                Text("Clear marks")
                            }
                        }
                    }
                }
                if (marked.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (selected.isEmpty()) screenshotCount(marked.size) else "${selected.size} selected",
                            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        val full = selected.size == minOf(2000, available.size)
                        TextButton({ picked = if (full) emptySet() else available.take(2000).toSet() }) {
                            Text(if (full) "Clear" else if (available.size > 2000) "Select first 2,000" else "Select all")
                        }
                    }
                }
                items(marked, key = Shot::key) { shot ->
                    val checked = shot.key in selected
                    val inset by animateDpAsState(if (checked) 5.dp else 0.dp,
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Trash selection")
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(c.primaryContainer)) {
                        Surface({ preview = shot.key }, Modifier.fillMaxSize().padding(inset.coerceAtLeast(0.dp)),
                            shape = RoundedCornerShape(15.dp), color = c.surfaceContainerHigh) {
                            AsyncImage(shot.thumbnailRequest(), "Preview ${shot.name}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Box(Modifier.align(Alignment.TopEnd)) {
                            Hint(if (checked) "Deselect" else "Select") {
                                IconToggleButton(checked, { add ->
                                    if (!add) picked = selected - shot.key
                                    else if (selected.size < 2000) picked = selected + shot.key
                                    else vm.notifyUser(SELECTION_LIMIT_MESSAGE)
                                }) {
                                    Surface(Modifier.size(28.dp), shape = CircleShape,
                                        color = if (checked) c.primary else c.surfaceContainerLowest.copy(.85f),
                                        border = BorderStroke(1.5.dp, if (checked) c.primary else c.onSurface)) {
                                        if (checked) Icon(Icons.Rounded.Check, "Deselect", Modifier.padding(4.dp))
                                        else Spacer(Modifier.semantics { contentDescription = "Select" })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (marked.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = c.surfaceContainer) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val whole = selected.isEmpty()
                        val targets = if (whole) marked.take(2000) else batch
                        Text(if (whole && marked.size > 2000) "First 2,000 ready for review"
                            else if (whole) "Choose individual screenshots above or review all."
                            else "${trashEstimate(batch, batch.size)} selected · Keep clears the mark.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton({ vm.mark(targets, false); picked = emptySet() },
                                Modifier.weight(1f).heightIn(min = 52.dp), enabled = canAct,
                                contentPadding = PaddingValues(6.dp)) { Text(if (whole && marked.size <= 2000) "Keep all" else "Keep ${targets.size}") }
                            Button({ vm.confirmTrash(targets.mapTo(linkedSetOf(), Shot::key)) }, Modifier.weight(1.6f).heightIn(min = 52.dp),
                                enabled = canAct && s.access == Access.Full,
                                contentPadding = PaddingValues(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer)) {
                                Text("Trash ${targets.size}")
                            }
                        }
                    }
                }
            }
        }
    }
    if (page >= 0) SelectionPreview(marked, page, close = { preview = null }, keep = { shot ->
        vm.mark(listOf(shot), false)
        preview = null
    })
}

@Composable
internal fun TrashResultDialog(outcome: TrashOutcome, close: () -> Unit) {
    val remaining = outcome.requested - outcome.moved
    val complete = remaining == 0
    val title = when {
        complete -> "Moved to trash"
        outcome.moved == 0 -> "Move couldn’t be verified"
        else -> "Some screenshots moved"
    }
    ResultCard(close) {
        Emblem(Modifier.size(52.dp)) {
            Icon(if (complete) Icons.Rounded.Check else Icons.Rounded.Info, null, Modifier.size(25.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall)
        val detail = if (complete) {
            "You can recover ${if (outcome.moved == 1) "this screenshot" else "these screenshots"} from your gallery’s trash."
        } else {
            "${outcome.moved} of ${outcome.requested} confirmed. The rest are still marked in Pending trash."
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ActionButton(close, Modifier.fillMaxWidth()) {
            Text(if (complete) "Done" else "Back to review")
        }
    }
}

@Composable
internal fun MoveResultDialog(outcome: MoveOutcome, root: Root, close: () -> Unit, view: (String) -> Unit) {
    val path = outcome.destinations.singleOrNull()
    val colors = MaterialTheme.colorScheme
    ResultCard(close) {
        Emblem(Modifier.size(52.dp)) { Icon(Icons.Rounded.Done, null, Modifier.size(27.dp)) }
        Text("Moved ${screenshotCount(outcome.moved)}", style = MaterialTheme.typography.headlineSmall)
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = colors.secondaryContainer) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.folder), null, Modifier.size(20.dp))
                Text(if (path != null) root.label(path) else "${outcome.destinations.size} collections",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        if (outcome.skipped > 0) {
            Text("Skipped ${screenshotCount(outcome.skipped)} with matching filenames.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (path == null) ActionButton(close, Modifier.fillMaxWidth()) { Text("Done") }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(close, Modifier.heightIn(min = 52.dp)) { Text("Done") }
            ActionButton({ view(path) }, Modifier.weight(1f)) { Text("View collection") }
        }
    }
}

@Composable
private fun ResultCard(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 22.dp).widthIn(max = 380.dp).fillMaxWidth(),
            shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrashMarkedNotice(count: Int, undo: () -> Unit, review: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(modifier.widthIn(max = 420.dp).fillMaxWidth()
        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        shape = RoundedCornerShape(26.dp), color = c.surfaceContainerHighest, shadowElevation = 6.dp) {
        Column(Modifier.padding(start = 12.dp, top = 10.dp, end = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Emblem(Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(19.dp))
                }
                Text("$count marked for trash", style = MaterialTheme.typography.titleMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(undo, shapes = ButtonDefaults.shapes(
                    shape = RoundedCornerShape(22.dp, 12.dp, 12.dp, 22.dp), pressedShape = CircleShape)) {
                    Text("Undo")
                }
                Button(review, shapes = ButtonDefaults.shapes(
                    shape = RoundedCornerShape(12.dp, 22.dp, 22.dp, 12.dp), pressedShape = CircleShape)) {
                    Text("Review")
                }
            }
        }
    }
}

@Composable
fun PendingMoves(s: GalleryState, root: Root, vm: GalleryViewModel, close: () -> Unit) {
    val items = remember(s.items, s.org.moves, s.org.identities, s.org.trash) {
        s.items.filter { it.key in s.org.moves && it.key !in s.org.trash &&
            s.org.identities[it.key]?.matchesSource(it) == true }
    }
    val unavailable = remember(items, s.org.moves) { s.org.moves.keys - items.mapTo(hashSetOf(), Shot::key) }
    val batch = remember(items) { items.take(2000).map(Shot::key) }
    val c = MaterialTheme.colorScheme
    Panel("Queued moves", close) {
        Text("Apply to file screenshots in their physical folders.", Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        if (items.isEmpty()) Text("No accessible screenshots are queued.", Modifier.padding(18.dp))
        if (unavailable.isNotEmpty() && !s.loading) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${unavailable.size} changed or unavailable", Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton({ vm.change { it.copy(moves = it.moves - unavailable) } }, enabled = !s.busy) {
                    Text("Clear")
                }
            }
        }
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(items, key = { it.key }) { shot ->
                val target = s.org.moves.getValue(shot.key)
                Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(shot.thumbnailRequest(), null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Text(root.label(target), style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(shot.name, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Hint("Cancel move") {
                            IconButton({ vm.change { it.copy(moves = it.moves - shot.key) } }, enabled = !s.busy) {
                                Icon(Icons.Rounded.Remove, "Cancel move for ${shot.name}")
                            }
                        }
                    }
                }
            }
        }
        Button({
            close()
            vm.applyMoves(batch)
        }, enabled = batch.isNotEmpty() && !s.busy && !s.loading && s.access == Access.Full,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            Text(if (items.size > batch.size) "Apply first ${batch.size}" else "Apply ${batch.size} queued moves")
        }
    }
}
