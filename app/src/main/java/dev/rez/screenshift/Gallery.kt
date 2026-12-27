package dev.rez.screenshift

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun date(ms: Long, pattern: String = "d MMM yyyy, HH:mm:ss"): String =
    if (ms <= 0L) "Unknown date" else DateTimeFormatter.ofPattern(pattern)
        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Gallery(s: GalleryState, vm: GalleryViewModel, ask: () -> Unit, settings: () -> Unit) {
    val root = requireNotNull(s.root)
    val selected = s.selected.isNotEmpty()
    var menu by remember { mutableStateOf(false) }
    var folder by rememberSaveable(root) { mutableStateOf<String?>(null) }
    var preview by rememberSaveable(root) { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()
    val counts = remember(s.items, root) { s.items.groupingBy { it.path }.eachCount() }
    val filters = remember(counts, folder, root) {
        listOf(null, root.path) + (counts.keys + listOfNotNull(folder) - root.path).sorted()
    }
    val visible = remember(s.items, folder) {
        if (folder == null) s.items else s.items.filter { it.path == folder }
    }
    val current = remember(s.items, preview) { s.items.find { it.key == preview } }
    BackHandler(selected || folder != null) {
        if (selected) vm.clear() else { folder = null; grid.requestScrollToItem(0) }
    }
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Screenshift", style = MaterialTheme.typography.headlineLarge)
                Text("${visible.size} images  ·  ${root.path.trimEnd('/')}", color = c.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (s.report != null) FilledTonalIconButton({ vm.showReport(true) }) {
                Icon(painterResource(R.drawable.history), "Last move report")
            }
            Box {
                FilledTonalIconButton({ menu = true }, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(22.dp)) {
                    DropdownMenuItem({ Text("Change screenshot folder") }, { menu = false; vm.refresh(true) },
                        leadingIcon = { Icon(painterResource(R.drawable.folder), null) })
                    DropdownMenuItem({ Text("Refresh gallery") }, { menu = false; vm.refresh() },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                    DropdownMenuItem({ Text("Photo permissions") }, { menu = false; settings() },
                        leadingIcon = { Icon(Icons.Rounded.Lock, null) })
                }
            }
        }
        if (s.access == Access.Selected) LimitedAccess(ask, settings)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            items(filters, key = { it ?: "all" }) { path ->
                val label = if (path == null) "All" else root.label(path)
                FolderFilter(label, path == folder, path == null, path == filters.last(),
                    counts[path] ?: if (path == null) s.items.size else 0) {
                    folder = path
                    grid.requestScrollToItem(0)
                }
            }
        }
        if (visible.isEmpty() && !s.loading) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Emblem(Modifier.size(86.dp)) { Icon(painterResource(R.drawable.folder), null, Modifier.size(36.dp)) }
                Text("No images here", Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                if (folder != null) ActionButton({ folder = null }) { Text("See all screenshots") }
                else TextButton({ vm.refresh(true) }) { Text("Choose folder") }
            }
        } else if (visible.isNotEmpty()) {
            val haptic = LocalHapticFeedback.current
            Timeline(visible, grid, s.access == Access.Full && !selected) {
                LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), state = grid,
                    contentPadding = PaddingValues(bottom = if (selected) 100.dp else 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visible, key = { it.key }) { item ->
                        val checked = item.key in s.selected
                        val inset by animateDpAsState(if (checked) 7.dp else 0.dp,
                            MaterialTheme.motionScheme.fastSpatialSpec(), label = "Thumbnail inset")
                        Box(Modifier.aspectRatio(1f).semantics { this.selected = checked }
                            .background(if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .combinedClickable(
                                onClick = { if (selected) vm.select(item) else preview = item.key },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (s.access == Access.Full) vm.select(item) else preview = item.key
                                })) {
                            AsyncImage(model = item.uri, contentDescription = item.name,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                                    .padding(inset.coerceAtLeast(0.dp))
                                    .clip(RoundedCornerShape(3.dp + inset.coerceAtLeast(0.dp) * 2)))
                            if (checked) Emblem(Modifier.padding(3.dp).size(28.dp)) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
      }
      AnimatedVisibility(visible = selected, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
          enter = fadeIn() + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it },
          exit = fadeOut() + slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it }) {
          SelectionTools(s.selected.size, vm::clear) { vm.destinations(true) }
      }
    }
    if (current != null) {
        Dialog({ preview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton({ preview = null }) { Icon(Icons.Rounded.Close, "Close") }
                    Text(current.name, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                AsyncImage(current.uri, current.name, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit)
                Surface(color = c.surfaceContainerHigh, shape = RoundedCornerShape(30.dp)) {
                  Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(date(current.time, "d MMM yyyy  ·  HH:mm"), style = MaterialTheme.typography.titleMedium)
                        Text(root.label(current.path), color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (s.access == Access.Full) ActionButton({
                        preview = null
                        vm.select(current)
                        vm.destinations(true)
                    }) { Text("Move") }
                  }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderFilter(label: String, active: Boolean, first: Boolean, last: Boolean, count: Int,
                         choose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val radius by animateDpAsState(if (active) 26.dp else 6.dp, MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Filter corners")
    val start = if (first) 26.dp else radius.coerceAtLeast(0.dp)
    val end = if (last) 26.dp else radius.coerceAtLeast(0.dp)
    val background by animateColorAsState(if (active) c.primary else c.surfaceContainerHigh,
        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Filter fill")
    Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(start, end, end, start))
        .background(background).selectable(active, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val ink = if (active) c.onPrimary else c.onSurfaceVariant
        if (active) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = ink)
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
        if (!first) Text(count.toString(), color = ink, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SelectionTools(count: Int, clear: () -> Unit, move: () -> Unit) {
    HorizontalFloatingToolbar(expanded = true, contentPadding = PaddingValues(7.dp),
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(clear) { Icon(Icons.Rounded.Close, "Clear selection") }
            Text("$count selected", Modifier.padding(start = 2.dp, end = 16.dp).weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium)
            ActionButton(move) {
                Icon(painterResource(R.drawable.folder), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Move")
            }
        }
    }
}
