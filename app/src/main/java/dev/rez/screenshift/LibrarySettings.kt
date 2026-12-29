package dev.rez.screenshift

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.lerp
import androidx.core.net.toUri
import kotlin.math.roundToInt

private const val GITHUB_REPO_URL = "https://github.com/reztag/Screenshift"

@Composable
internal fun LibrarySettings(s: GalleryState, vm: GalleryViewModel, close: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Back to Library") {
                FilledTonalIconButton(close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Library") }
            }
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }
        SettingsList(s, vm, BuildConfig.VERSION_NAME, close, Modifier.weight(1f))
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
                    val position = animateFloatAsState((s.org.columns - 3).coerceIn(0, 3).toFloat(),
                        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Grid column indicator")
                    Row(Modifier.fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                        .background(c.surfaceContainerLow, CircleShape).padding(4.dp)
                        .drawBehind {
                            val slot = size.width / 4
                            val progress = position.value.coerceIn(0f, 3f)
                            val index = if (layoutDirection == LayoutDirection.Rtl) 3f - progress else progress
                            drawRoundRect(c.primary, Offset(slot * index, 0f), Size(slot, size.height),
                                CornerRadius(size.height / 2))
                        }.selectableGroup()) {
                        for (count in 3..6) {
                            val selected = s.org.columns == count
                            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                                .selectable(selected, role = Role.RadioButton, onClick = {
                                    if (!selected) vm.columns(count)
                                })
                                .semantics { contentDescription = "$count columns" }
                                .padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                BasicText(count.toString(), Modifier.clearAndSetSemantics {},
                                    style = MaterialTheme.typography.titleMedium, color = {
                                        val distance = kotlin.math.abs(position.value.coerceIn(0f, 3f) - (count - 3))
                                        lerp(c.onSurface, c.onPrimary, ((.62f - distance) / .24f).coerceIn(0f, 1f))
                                    })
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
            val context = LocalContext.current
            Column(
                Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, GITHUB_REPO_URL.toUri()))
                        }
                    },
                    shape = CircleShape,
                    color = c.secondaryContainer,
                    contentColor = c.onSecondaryContainer
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Code, null, Modifier.size(16.dp))
                        Text("Source on GitHub", style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(14.dp))
                    }
                }
                Text("Screenshift  ·  Version $version",
                    color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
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
                          count: Int = 2, detail: String? = null,
                          extra: @Composable () -> Unit = {}, toggle: (Boolean) -> Unit) {
    Surface(shape = groupCorners(index, count), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            SettingsLine(icon, title, detail, modifier = Modifier.toggleable(enabled, role = Role.Switch, onValueChange = toggle)) {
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
