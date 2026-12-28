package dev.rez.screenshift

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.roundToInt

@Composable
internal fun LibrarySettings(s: GalleryState, vm: GalleryViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    Panel("Settings", close) {
        SettingsList(s, vm, version, close, Modifier.weight(1f, fill = false))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsList(s: GalleryState, vm: GalleryViewModel, version: String,
                          close: () -> Unit, modifier: Modifier = Modifier) {
    val preview = LocalAccentPreview.current
    DisposableEffect(preview) { onDispose { preview?.value = null } }
    val saved = s.org.hue
    var hue by remember(saved) { mutableFloatStateOf((saved ?: 265).toFloat()) }
    val c = MaterialTheme.colorScheme
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { SettingsHeading("Appearance", first = true) }
        item {
            SettingToggle("AMOLED black", Icons.Rounded.DarkMode, s.org.black, 0) { black ->
                vm.change { it.copy(black = black) }
            }
        }
        item {
            SettingToggle("Custom accent", Icons.Rounded.Palette, saved != null, 1,
                extra = {
                    AnimatedVisibility(saved != null) {
                        Slider(hue, { value ->
                            hue = value
                            preview?.value = value.roundToInt()
                        }, Modifier.fillMaxWidth().padding(start = 62.dp, end = 18.dp, bottom = 8.dp)
                            .semantics { contentDescription = "Accent hue" },
                            valueRange = 0f..359f, onValueChangeFinished = {
                                val chosen = hue.roundToInt()
                                if (saved != null && chosen != saved) vm.change { it.copy(hue = chosen) }
                                preview?.value = null
                            })
                    }
                }) { enabled ->
                vm.change { it.copy(hue = if (enabled) hue.roundToInt() else null) }
                preview?.value = null
            }
        }
        item { SettingsHeading("Gallery") }
        item {
            Surface(shape = groupCorners(0, 2), color = c.surfaceContainerHigh) {
                Column {
                    SettingsLine(Icons.Rounded.GridView, "Grid columns")
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                        .selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (count in 3..6) {
                            val selected = s.org.columns == count
                            val motion = MaterialTheme.motionScheme
                            val emphasis by animateFloatAsState(if (selected) 1f else 0f,
                                motion.fastSpatialSpec(), label = "Grid choice shape")
                            val tint by animateColorAsState(if (selected) c.primary else c.surfaceContainerLow,
                                motion.fastEffectsSpec(), label = "Grid choice fill")
                            val ink by animateColorAsState(if (selected) c.onPrimary else c.onSurface,
                                motion.fastEffectsSpec(), label = "Grid choice text")
                            val corner = lerp(7.dp, 24.dp, emphasis.coerceIn(0f, 1f))
                            val start = if (count == 3) 24.dp else corner
                            val end = if (count == 6) 24.dp else corner
                            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(start, end, end, start)).background(tint)
                                .selectable(selected, role = Role.RadioButton, onClick = {
                                    if (!selected) vm.columns(count)
                                })
                                .semantics { contentDescription = "$count columns" }
                                .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center) {
                                Text(count.toString(), Modifier.clearAndSetSemantics {},
                                    style = MaterialTheme.typography.titleMedium, color = ink)
                            }
                        }
                    }
                }
            }
        }
        item {
            SettingLink("Screenshot folder", s.root?.path.orEmpty().trimEnd('/'),
                Icons.Rounded.FolderOpen, 1) { close(); vm.refresh(true) }
        }
        item { SettingsHeading("Backup & restore") }
        item {
            SettingLink("Back up library", "Save tags, notes, pins, collections and settings",
                Icons.Rounded.FileUpload, 0) { close(); vm.backup() }
        }
        item {
            SettingLink("Restore library", "Import a Screenshift backup",
                Icons.Rounded.Restore, 1) { close(); vm.restore() }
        }
        item {
            Text("Screenshift  ·  Version $version", Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
                color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun SettingsHeading(label: String, first: Boolean = false) {
    Text(label, Modifier.padding(start = 14.dp, top = if (first) 4.dp else 14.dp, bottom = 5.dp)
        .semantics { heading() }, color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun SettingToggle(title: String, icon: ImageVector, enabled: Boolean, index: Int,
                          extra: @Composable () -> Unit = {}, toggle: (Boolean) -> Unit) {
    Surface(shape = groupCorners(index, 2), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            SettingsLine(icon, title, modifier = Modifier.toggleable(enabled, role = Role.Switch, onValueChange = toggle)) {
                Switch(enabled, onCheckedChange = null, thumbContent = if (enabled) {{
                    Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                }} else null)
            }
            extra()
        }
    }
}

@Composable
private fun SettingLink(title: String, detail: String, icon: ImageVector, index: Int, click: () -> Unit) {
    Surface(click, shape = groupCorners(index, 2), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        SettingsLine(icon, title, detail) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsLine(icon: ImageVector, title: String, detail: String? = null,
                         modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).background(if (icon == Icons.Rounded.Palette) c.primary else c.surfaceContainerLow,
            CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (icon == Icons.Rounded.Palette) c.onPrimary else c.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}
