package dev.rez.screenshift

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable

@Composable
fun FolderPicker(s: GalleryState, vm: GalleryViewModel, ask: () -> Unit, settings: () -> Unit,
                 close: () -> Unit = { vm.refresh(false) }) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(s.choices, query) { s.choices.filter { it.root.path.contains(query.trim(), true) } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Screenshot folder", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold)
            Hint("Scan again") {
                FilledTonalIconButton({ vm.refresh(true) }) { Icon(Icons.Rounded.Refresh, "Scan again") }
            }
            if (s.root != null) Hint("Cancel") {
                IconButton(close) { Icon(Icons.Rounded.Close, "Cancel") }
            }
        }
        Text("Choose the folder that holds your screenshots. Its subfolders will appear as collections.",
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (s.access == Access.Selected) LimitedAccess(ask, settings)
        if (s.choices.size > 5 || query.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 6.dp),
                singleLine = true, shape = CircleShape, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Find a folder") })
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (results.isEmpty() && !s.loading) item {
                Text(if (query.isNotEmpty()) "No matching folders." else
                    "No visible images in subfolders of Pictures or DCIM. Take a screenshot or check photo access, then scan again.")
                TextButton(settings) { Text("App settings") }
            }
            itemsIndexed(results) { index, choice ->
                val volume = if (choice.root.volume == "external_primary") "Internal storage" else choice.root.volume
                FolderRow(choice.root.path.trimEnd('/'), "$volume  ·  ${choice.count} images",
                    choice.suggested, choice.root == s.root, index, results.size) { vm.choose(choice.root) }
            }
        }
    }
}

fun groupCorners(index: Int, count: Int): RoundedCornerShape {
    val head = if (index == 0) 26.dp else 6.dp
    val tail = if (index == count - 1) 26.dp else 6.dp
    return RoundedCornerShape(head, head, tail, tail)
}

@Composable
fun FolderRow(name: String, detail: String, highlight: Boolean = false, checked: Boolean = false,
              index: Int = 0, count: Int = 1, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val prominent = highlight || checked
    Surface(onClick = onClick, shape = groupCorners(index, count),
        color = if (prominent) c.primaryContainer else c.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (prominent) {
                Emblem(Modifier.size(52.dp)) { Icon(painterResource(R.drawable.folder), null) }
            } else {
                Box(Modifier.size(48.dp).background(c.surface, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.folder), null, tint = c.primary)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (checked) Icon(Icons.Rounded.Check, "Current folder")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet,
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).padding(bottom = 14.dp)) {
            Row(Modifier.padding(start = 22.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            }
            content()
        }
    }
}

@Composable
fun DestinationPicker(s: GalleryState, vm: GalleryViewModel) {
    val root = requireNotNull(s.root)
    var input by rememberSaveable { mutableStateOf("") }
    var checksum by rememberSaveable { mutableStateOf(false) }
    val folders = remember(s.items, root, s.org.pins, s.org.folders) {
        (s.org.pins + collectionPaths(root, s.items, s.org)).filter(root::allows)
            .distinct().map(root::label)
    }
    val name = input.trim()
    val existing = folders.find { it.equals(name, true) }
    val matches = folders.filter { it.contains(name, true) }
    Panel("Move ${s.selected.size} to…", { vm.destinations(false) }) {
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (s.selected.size == 1) item {
                Row(Modifier.fillMaxWidth().toggleable(checksum, role = Role.Switch, onValueChange = { checksum = it })
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Compare SHA-256", style = MaterialTheme.typography.titleMedium)
                        Text("Check that the image bytes match.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checksum, null, thumbContent = if (checksum) {{
                        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                    }} else null)
                }
            }
            item {
                OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    label = { Text("Find or create a collection") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = CircleShape, isError = name.isNotEmpty() && !validName(name))
            }
            if (name.isNotEmpty() && existing == null) item {
                if (validName(name)) {
                    ActionButton({ vm.prepare(root.path + name + "/", checksum) }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, null)
                        Text("Use “$name”")
                    }
                    Text("Android creates the folder on the first move.", Modifier.padding(6.dp),
                        style = MaterialTheme.typography.bodySmall)
                } else Text("Use a short folder name without slashes, special characters or leading dots.",
                    Modifier.padding(6.dp), color = MaterialTheme.colorScheme.error)
            }
            if (name.isEmpty()) item {
                FolderRow("Unsorted", root.path, highlight = true) { vm.prepare(root.path, checksum) }
            }
            itemsIndexed(matches) { index, folder ->
                FolderRow(folder, if (root.path + folder + "/" in s.org.pins) "Pinned" else root.path + folder + "/", index = index, count = matches.size) { vm.prepare(root.path + folder + "/", checksum) }
            }
        }
    }
}

@Composable
fun ConfirmMove(plan: Plan, back: () -> Unit, proceed: () -> Unit) {
    AlertDialog(onDismissRequest = back, icon = {
        Emblem(Modifier.size(62.dp)) {
            if (plan.conflicts.isEmpty()) Icon(painterResource(R.drawable.folder), null)
            else Icon(Icons.Rounded.Warning, null)
        }
    }, title = { Text(if (plan.ready.isEmpty()) "Nothing to move" else "Move ${plan.ready.size}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (plan.destinations.isEmpty()) Text(plan.target, fontWeight = FontWeight.Bold)
                else plan.ready.groupingBy { plan.destinations.getValue(it.key) }.eachCount().forEach { (path, count) ->
                    Text("$count  ·  $path", fontWeight = FontWeight.Bold)
                }
                if (plan.ready.size == 1) Text(plan.ready.first().name)
                if (plan.alreadyHere > 0) Text("${plan.alreadyHere} already here.")
                if (plan.conflicts.isNotEmpty()) {
                    Text("${plan.conflicts.size} filename conflicts", color = MaterialTheme.colorScheme.error)
                    Text(plan.conflicts.take(4).joinToString("\n") { it.name })
                    Text("Choose a different folder or skip these files. Nothing will be overwritten.")
                }
                if (plan.ready.isNotEmpty()) Text("This moves the originals on your phone. Android will ask for permission.")
            }
        },
        dismissButton = { TextButton(back) { Text("Go back") } },
        confirmButton = {
            if (plan.ready.isNotEmpty()) ActionButton(proceed) {
                Text(if (plan.conflicts.isEmpty()) "Move" else "Skip conflicts and move")
            }
        })
}
