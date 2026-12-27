package dev.rez.screenshift

import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ReportDialog(report: Report, close: () -> Unit) {
    Panel("Move report", close) {
        val moved = report.items.count { it.moved }
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                val clean = report.items.all { it.issue == null && it.moved && !it.contentWarning && !it.datesChanged }
                val c = MaterialTheme.colorScheme
                Surface(shape = RoundedCornerShape(26.dp), color = if (clean) c.tertiaryContainer else c.errorContainer) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (clean) Icons.Rounded.Check else Icons.Rounded.Warning,
                            if (clean) "Verified" else "Review changes", Modifier.size(34.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text("$moved of ${report.items.size} verified", style = MaterialTheme.typography.headlineSmall)
                            Text("${report.skipped} skipped  ·  ${date(report.created)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("This report stays on your phone until your next move.",
                    Modifier.padding(horizontal = 6.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            items(report.items, key = { it.before.key }) { item ->
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer,
                        RoundedCornerShape(20.dp)).padding(14.dp)) {
                        val before = item.before
                        val after = item.after
                        val issue = item.issue
                        val summary = when {
                            issue != null -> issue
                            !item.moved -> "Move unverified"
                            item.contentWarning -> "Image details changed"
                            item.datesChanged -> "Timestamp changed"
                            else -> "Move verified · Dates unchanged"
                        }
                        Text(summary, fontWeight = FontWeight.Bold,
                            color = if (issue == null && item.moved && !item.contentWarning && !item.datesChanged)
                                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        if (after == null) Text("Destination  ${item.target}")
                        if (item.beforeHash != null && item.afterHash != null) {
                            Text(if (item.beforeHash == item.afterHash) "SHA-256 matches" else "SHA-256 differs")
                        }
                        Field("DISPLAY_NAME", before.name, after?.name)
                        Field("RELATIVE_PATH", before.path, after?.path)
                        Field("DATE_TAKEN · ms", stamp(before.taken), after?.let { stamp(it.taken) })
                        Field("DATE_ADDED · s", stamp(before.added, 1000), after?.let { stamp(it.added, 1000) })
                        Field("DATE_MODIFIED · s", stamp(before.modified, 1000), after?.let { stamp(it.modified, 1000) })
                        Field("_ID", before.id.toString(), after?.id?.toString())
                        Field("VOLUME_NAME", before.volume, after?.volume)
                        Field("GENERATION_MODIFIED", before.generation.toString(), after?.generation?.toString())
                        Field("SIZE · bytes", before.bytes.toString(), after?.bytes?.toString())
                        Field("Dimensions · px", "${before.width} × ${before.height}", after?.let { "${it.width} × ${it.height}" })
                        if (item.beforeHash != null) Field("SHA-256", item.beforeHash, item.afterHash)
                    }
                }
            }
        }
        ActionButton(close, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text("Back to gallery") }
    }
}

private fun stamp(raw: Long?, scale: Long = 1): String =
    if (raw == null) "Not recorded" else "$raw\n${date(raw * scale)}"

@Composable
private fun Field(label: String, before: String, after: String?) {
    HorizontalDivider(Modifier.padding(vertical = 10.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    for ((heading, value) in listOf("Before" to before, "After" to (after ?: "Unavailable"))) {
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
            Text(heading, Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                fontWeight = if (heading == "After" && value != before) FontWeight.Bold else FontWeight.Normal)
        }
    }
}
