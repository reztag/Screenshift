package dev.rez.screenshift

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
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
private fun trashEstimate(items: List<Shot>, marked: Int): String {
    val estimate = remember(items) { items.sumOf { (it.bytes ?: 0L).coerceAtLeast(0L) } }
    val size = Formatter.formatShortFileSize(LocalContext.current, estimate)
    return if (items.count { it.bytes != null } == marked) size
        else if (estimate > 0L) "at least $size" else "size unavailable"
}

@Composable
fun ReviewQueues(s: GalleryState, moves: () -> Unit, trash: () -> Unit) {
    val items = remember(s.items, s.org.trash) { s.items.filter { it.key in s.org.trash } }
    val count = s.org.trash.size
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (s.org.moves.isNotEmpty()) {
            Surface(onClick = moves, color = c.secondaryContainer,
                shape = if (count == 0) RoundedCornerShape(24.dp) else RoundedCornerShape(24.dp, 24.dp, 8.dp, 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.folder), null)
                    Text("${s.org.moves.size} queued for filing", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.Rounded.ArrowForward, null)
                }
            }
        }
        Surface(onClick = trash, color = c.surfaceContainerHigh,
            shape = if (s.org.moves.isEmpty()) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp, 8.dp, 24.dp, 24.dp)) {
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
}

@Composable
fun PendingTrash(s: GalleryState, vm: GalleryViewModel, close: () -> Unit) {
    val marked = remember(s.items, s.org.trash) { s.items.filter { it.key in s.org.trash } }
    val estimate = trashEstimate(marked, s.org.trash.size)

    val c = MaterialTheme.colorScheme
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize()) {
        ReviewTopBar("Pending trash", close)
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp)) {
            Text("${s.org.trash.size} marked · $estimate", style = MaterialTheme.typography.titleLarge)
            if (s.org.trash.isNotEmpty()) {
                Text("Estimated recoverable storage", color = c.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (marked.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Emblem(Modifier.size(72.dp)) { Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(34.dp)) }
                Text(if (s.org.trash.isEmpty()) "Nothing marked" else "Marked screenshots aren’t accessible",
                    Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(marked, key = { it.key }) { shot ->
                    Surface(shape = RoundedCornerShape(16.dp), color = c.surfaceContainerHigh) {
                        Box(Modifier.aspectRatio(1f)) {
                            AsyncImage(shot.uri, shot.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            FilledTonalIconButton({ vm.mark(listOf(shot), false) }, enabled = !s.busy,
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                                Icon(Icons.Rounded.Remove, "Unmark ${shot.name}")
                            }
                        }
                    }
                }
            }
        }
        if (s.org.trash.isNotEmpty()) {
            Surface(color = c.surfaceContainer, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ vm.change { it.copy(trash = emptySet()) } }, enabled = !s.busy) { Text("Clear marks") }
                    Button({ vm.confirmTrash() }, Modifier.weight(1f), enabled = marked.isNotEmpty() && !s.busy && s.access == Access.Full,
                        colors = ButtonDefaults.buttonColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer)) {
                        Icon(Icons.Rounded.DeleteOutline, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Move to trash")
                    }
                }
            }
        }
    }
}

@Composable
fun PendingMoves(s: GalleryState, root: Root, vm: GalleryViewModel, close: () -> Unit) {
    val items = remember(s.items, s.org.moves) { s.items.filter { it.key in s.org.moves } }
    val c = MaterialTheme.colorScheme
    Panel("Queued moves", close) {
        Text("Apply to file screenshots in their physical folders.", Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        if (items.isEmpty()) Text("No accessible screenshots are queued.", Modifier.padding(18.dp))
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(items, key = { it.key }) { shot ->
                val target = s.org.moves.getValue(shot.key)
                Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(shot.uri, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Text(root.label(target), style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(shot.name, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton({ vm.change { it.copy(moves = it.moves - shot.key) } }, enabled = !s.busy) {
                            Icon(Icons.Rounded.Remove, "Cancel move for ${shot.name}")
                        }
                    }
                }
            }
        }
        Button({
            close()
            vm.applyMoves()
        }, enabled = items.isNotEmpty() && !s.busy && s.access == Access.Full,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            Text("Apply ${items.size} queued moves")
        }
    }
}
