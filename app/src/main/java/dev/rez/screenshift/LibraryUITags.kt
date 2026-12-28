package dev.rez.screenshift

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun allTagNames(org: Org): Set<String> = buildSet {
    addAll(org.tagColors.keys)
    org.tags.values.forEach { addAll(it) }
}

private fun tagInput(value: String) = value.trim().trimStart('#').trimStart()

private fun validTag(value: String) = value.isNotBlank() && value.length <= 60 && value.none { it.isISOControl() }

@Composable
internal fun LibraryTags(s: GalleryState, vm: GalleryViewModel, query: String, updateQuery: (String) -> Unit) {
    var create by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    val canManage = s.access == Access.Full
    val known = remember(s.org.tags, s.org.tagColors) { allTagNames(s.org) }
    val counts = remember(s.items, s.org.tags) {
        s.items.asSequence().flatMap { s.org.tags[it.key].orEmpty().asSequence() }.groupingBy { it }.eachCount()
    }
    val sorted = remember(known) { known.sortedWith(String.CASE_INSENSITIVE_ORDER) }
    val matches = remember(sorted, query) {
        val term = tagInput(query)
        if (term.isEmpty()) sorted else sorted.filter { it.contains(term, ignoreCase = true) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LibrarySearch(query, updateQuery, "Find tags", Modifier.weight(1f))
        Hint("Create tag") {
            FilledIconButton({ create = true }, enabled = canManage) { Icon(Icons.Rounded.Add, "Create tag") }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = libraryScrollPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (matches.isEmpty()) item {
            Text(if (query.isBlank()) "Create tags to find related screenshots across collections." else "No matching tags.",
                Modifier.padding(horizontal = 4.dp, vertical = 10.dp), color = colors.onSurfaceVariant)
        }
        itemsIndexed(matches, key = { _, name -> name }) { index, name ->
            var menu by remember { mutableStateOf(false) }
            Surface(Modifier.fillMaxWidth(), shape = groupCorners(index, matches.size), color = colors.surfaceContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(onClick = { vm.browse("#$name") }, modifier = Modifier.weight(1f), color = Color.Transparent) {
                        Row(Modifier.heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TagMark(s.org.tagColors[name] ?: 0)
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(screenshotCount(counts[name] ?: 0), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    if (canManage) Box(Modifier.padding(end = 4.dp)) {
                        Hint("Options for $name") {
                            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for $name") }
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Edit name and color") }, { menu = false; edit = name })
                            DropdownMenuItem({ Text("Delete tag") }, { menu = false; remove = name })
                        }
                    }
                }
            }
        }
    }
    if (create || edit != null) {
        val previous = edit
        val close = { create = false; edit = null }
        TagDetailsDialog(previous, s.org.tagColors[previous] ?: 0, known, close) { name, color ->
            vm.change { org ->
                if (allTagNames(org).any { it != previous && it.equals(name, ignoreCase = true) }) return@change org
                if (previous == null || previous == name) {
                    org.copy(tagColors = org.tagColors + (name to color))
                } else {
                    org.copy(tagColors = (org.tagColors - previous) + (name to color),
                        tags = org.tags.mapValues { (_, tags) -> if (previous in tags) tags - previous + name else tags },
                        recent = org.recent.map { if (it == previous) name else it }.distinct())
                }
            }
            close()
        }
    }
    remove?.let { name ->
        val close = { remove = null }
        AlertDialog(close, title = { Text("Delete #$name?") },
            text = { Text("This removes the tag from your library and keeps all screenshots.") },
            dismissButton = { TextButton(close) { Text("Cancel") } },
            confirmButton = {
                TextButton({
                    vm.change { org -> org.copy(tagColors = org.tagColors - name, recent = org.recent - name,
                        tags = org.tags.mapValues { (_, tags) -> tags - name }.filterValues { it.isNotEmpty() }) }
                    close()
                }) { Text("Delete tag") }
            })
    }
}

@Composable
fun TagEditor(s: GalleryState, vm: GalleryViewModel, items: List<Shot>) {
    val close = { vm.editTags(emptyList()) }
    if (items.isEmpty() || s.access != Access.Full) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val keys = remember(items) { items.map { it.key }.distinct().toSet() }
    var query by rememberSaveable(keys) { mutableStateOf("") }
    var additions by rememberSaveable(keys) { mutableStateOf(emptyList<String>()) }
    var removals by rememberSaveable(keys) { mutableStateOf(emptyList<String>()) }
    val assigned = remember(keys, s.org.tags) {
        keys.asSequence().flatMap { s.org.tags[it].orEmpty().asSequence() }.groupingBy { it }.eachCount()
    }
    val known = remember(s.org.tags, s.org.tagColors, additions) { allTagNames(s.org) + additions }
    val recent = remember(s.org.recent, known) { s.org.recent.filter { it in known }.distinct().take(8) }
    val name = tagInput(query)
    val ordered = remember(known, assigned) {
        known.sortedWith(
            compareByDescending<String> { (assigned[it] ?: 0) > 0 }.then(String.CASE_INSENSITIVE_ORDER))
    }
    val matches = remember(ordered, name) {
        if (name.isEmpty()) ordered else ordered.filter { it.contains(name, ignoreCase = true) }
    }
    fun state(tag: String): ToggleableState = when {
        tag in additions -> ToggleableState.On
        tag in removals || (assigned[tag] ?: 0) == 0 -> ToggleableState.Off
        assigned[tag] == keys.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    fun toggle(tag: String) {
        when {
            tag in additions -> additions = additions - tag
            tag in removals -> removals = removals - tag
            assigned[tag] == keys.size -> removals = removals + tag
            else -> additions = additions + tag
        }
    }
    Panel(if (keys.size == 1) "Edit tags" else "Tag ${screenshotCount(keys.size)}", close) {
        LibrarySearch(query, { query = it }, "Find or create a tag", Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        LazyColumn(Modifier.weight(1f, fill = false).padding(top = 6.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (name.isNotEmpty() && matches.none { it.equals(name, ignoreCase = true) } && validTag(name)) item {
                TextButton({ additions = additions + name; query = "" }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Create #$name", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (name.isNotEmpty() && !validTag(name)) item {
                Text("Use up to 60 characters without line breaks.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (name.isEmpty() && recent.isNotEmpty()) item {
                Column {
                    LibrarySection("Recent")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(recent, key = { it }) { tag ->
                            val check = state(tag)
                            ChoicePill(tag, { toggle(tag) }, selected = check == ToggleableState.On, leading = {
                                when (check) {
                                    ToggleableState.On -> Icon(Icons.Rounded.Check, "On all selected screenshots", Modifier.size(16.dp))
                                    ToggleableState.Indeterminate -> TagDot(s.org.tagColors[tag] ?: 0, "On some selected screenshots")
                                    ToggleableState.Off -> TagDot(s.org.tagColors[tag] ?: 0)
                                }
                            })
                        }
                    }
                }
            }
            if (matches.isEmpty()) item {
                Text(if (query.isBlank()) "Enter a name to create your first tag." else "No matching tags.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
            }
            itemsIndexed(matches, key = { _, tag -> tag }) { index, tag ->
                val check = state(tag)
                Surface(Modifier.fillMaxWidth(), shape = groupCorners(index, matches.size),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).triStateToggleable(check, role = Role.Checkbox, onClick = { toggle(tag) })
                            .heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TriStateCheckbox(check, null)
                            Text(tag, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            TagDot(s.org.tagColors[tag] ?: 0)
                        }
                        if (check == ToggleableState.Indeterminate) {
                            Hint("Remove tag from selection") {
                                IconButton({ removals = removals + tag }) {
                                    Icon(Icons.Rounded.Close, "Remove $tag from all selected screenshots")
                                }
                            }
                        }
                    }
                }
            }
        }
        Button(onClick = {
            vm.change { org ->
                val updated = org.tags.toMutableMap()
                keys.forEach { key ->
                    val tags = updated[key].orEmpty() - removals.toSet() + additions
                    if (tags.isEmpty()) updated.remove(key) else updated[key] = tags
                }
                val newTags = additions.filterNot { it in org.tagColors }.associateWith { 0 }
                org.copy(tags = updated, tagColors = org.tagColors + newTags,
                    recent = (additions.asReversed() + org.recent).distinct().take(20))
            }
            close()
        }, enabled = additions.isNotEmpty() || removals.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).heightIn(min = 48.dp)) {
            Text("Apply tags")
        }
    }
}

@Composable
private fun TagDot(argb: Int, description: String? = null) {
    if (argb == 0 && description == null) return
    Box(Modifier.size(12.dp).background(if (argb == 0) MaterialTheme.colorScheme.outline else Color(argb), CircleShape)
        .semantics { if (description != null) contentDescription = description })
}

@Composable
private fun TagMark(argb: Int) {
    val colors = MaterialTheme.colorScheme
    val ink = if (argb == 0) colors.onTertiaryContainer else Color(argb)
    val background = if (argb == 0) colors.tertiaryContainer else ink.copy(alpha = .16f)
    Box(Modifier.size(38.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Text("#", style = MaterialTheme.typography.titleLarge, color = ink)
    }
}

private val tagPalette = listOf(
    0 to "Theme color", 0xffff9d9d.toInt() to "Rose", 0xffffbf85.toInt() to "Apricot",
    0xffe4df80.toInt() to "Yellow", 0xffa7df9b.toInt() to "Green",
    0xff8ed7ee.toInt() to "Blue", 0xffc9b7ff.toInt() to "Lilac"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDetailsDialog(previous: String?, previousColor: Int, known: Set<String>, close: () -> Unit,
                             save: (String, Int) -> Unit) {
    var input by rememberSaveable(previous) { mutableStateOf(previous.orEmpty()) }
    var color by rememberSaveable(previous) { mutableIntStateOf(previousColor) }
    val name = tagInput(input)
    val error = when {
        name.isEmpty() -> null
        !validTag(name) -> "Use up to 60 characters without line breaks."
        known.any { it != previous && it.equals(name, ignoreCase = true) } -> "A tag with this name already exists."
        else -> null
    }
    val options = if (tagPalette.any { it.first == previousColor }) tagPalette else tagPalette + (previousColor to "Current color")
    AlertDialog(close, title = { Text(if (previous == null) "New tag" else "Edit tag") }, text = {
        Column {
            OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("Tag name") }, singleLine = true,
                isError = error != null, supportingText = error?.let { message -> { Text(message) } })
            LibrarySection("Color")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { (argb, label) ->
                    Box(Modifier.size(44.dp).clip(CircleShape).selectable(color == argb, role = Role.RadioButton) { color = argb }
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                        val fill = if (argb == 0) MaterialTheme.colorScheme.tertiaryContainer else Color(argb)
                        Box(Modifier.size(34.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                            if (color == argb) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp),
                                tint = if (argb == 0) MaterialTheme.colorScheme.onTertiaryContainer else Color.Black)
                        }
                    }
                }
            }
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } }, confirmButton = {
        TextButton({ save(name, color) }, enabled = name.isNotEmpty() && error == null) { Text("Save") }
    })
}
