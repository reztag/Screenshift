package dev.rez.screenshift

import androidx.compose.foundation.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

fun monthIndex(items: List<Shot>): Map<YearMonth?, Int> {
    val zone = ZoneId.systemDefault()
    val months = linkedMapOf<YearMonth?, Int>()
    items.forEachIndexed { index, shot ->
        val month = if (shot.time <= 0L) null else YearMonth.from(Instant.ofEpochMilli(shot.time).atZone(zone))
        months.putIfAbsent(month, index)
    }
    return months
}

@Composable
fun ColumnScope.Timeline(items: List<Shot>, grid: LazyGridState, showHint: Boolean, content: @Composable (Boolean) -> Unit) {
    val months = remember(items) { monthIndex(items) }
    val years = remember(months) {
        months.entries.filter { it.key != null }.distinctBy { it.key!!.year }
    }
    var jump by remember { mutableStateOf(false) }
    var drag by remember(items) { mutableStateOf<Float?>(null) }
    var slow by remember { mutableStateOf(false) }
    val top by remember { derivedStateOf { grid.firstVisibleItemIndex } }
    val label = remember(items, top) { date(items[top.coerceIn(items.indices)].time, "MMMM yyyy") }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(onClick = { jump = true }, shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(label, label = "Visible month") {
                    Text(it, style = MaterialTheme.typography.titleMedium)
                }
                Icon(Icons.Rounded.ArrowDropDown, "Jump to month")
            }
        }
        Spacer(Modifier.weight(1f))
        if (showHint) Text("Hold to select", Modifier.padding(end = 10.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        content(drag != null && !slow)
        val track = (maxHeight - 56.dp).coerceAtLeast(0.dp)
        if (track > 0.dp && (grid.canScrollForward || grid.canScrollBackward || drag != null)) {
            val offset = drag ?: if (!grid.canScrollForward) 1f else top.toFloat() / items.size
            val position = track * offset
            if (drag != null) {
                var last = -40.dp
                for ((month, index) in years) {
                    val y = track * (index.toFloat() / items.size)
                    if (y - last >= 32.dp && kotlin.math.abs((y - position).value) > 38) {
                        last = y
                        Surface(Modifier.align(Alignment.TopEnd).offset((-64).dp, y + 14.dp), shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface) {
                            Text(month!!.year.toString(), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                val target = (items.lastIndex * offset).roundToInt()
                val stamp = date(items[target].time, if (slow) "d MMM yyyy" else "MMM yyyy")
                Surface(Modifier.align(Alignment.TopEnd).offset((-60).dp, position),
                    shape = RoundedCornerShape(30.dp, 12.dp, 12.dp, 30.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer, shadowElevation = 4.dp) {
                    Text(stamp, Modifier.padding(horizontal = 22.dp, vertical = 15.dp), fontSize = 21.sp,
                        fontWeight = FontWeight.Bold)
                }
            }
            // Coalesce to the next layout frame, including during a drag.
            val latestOffset by rememberUpdatedState(offset)
            Box(Modifier.align(Alignment.TopEnd).offset((-8).dp, position).size(48.dp, 56.dp)
                .pointerInput(items, track) {
                    val length = track.toPx()
                    var start = 0f
                    var lastTime = 0L
                    detectVerticalDragGestures(
                        onDragStart = {
                            start = latestOffset
                            drag = start
                            slow = true
                            lastTime = 0L
                        },
                        onDragCancel = { drag = null },
                        onDragEnd = {
                            drag?.let { grid.requestScrollToItem((items.lastIndex * it).roundToInt()) }
                            drag = null
                        }
                    ) { change, delta ->
                        change.consume()
                        val elapsed = (change.uptimeMillis - lastTime).coerceAtLeast(1)
                        slow = kotlin.math.abs(delta) < elapsed * density * 0.55f
                        lastTime = change.uptimeMillis
                        start = (start + delta / length).coerceIn(0f, 1f)
                        drag = start
                        grid.requestScrollToItem((items.lastIndex * start).roundToInt())
                    }
                }) {
                Surface(Modifier.align(Alignment.TopEnd).size(34.dp, 56.dp),
                    shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 3.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Scroll by date", Modifier.size(19.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(19.dp))
                    }
                }
            }
        }
    }
    if (jump) Panel("Jump to month", { jump = false }) {
        val starts = remember(months) { months.values.toList() }
        val active = starts.indexOfLast { it <= top }.coerceAtLeast(0)
        LazyColumn(Modifier.weight(1f, fill = false),
            state = androidx.compose.foundation.lazy.rememberLazyListState((active - 2).coerceAtLeast(0)),
            contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(starts) { i, index ->
                val current = i == active
                Surface(onClick = { jump = false; grid.requestScrollToItem(index) },
                    shape = groupCorners(i, starts.size),
                    color = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (current) Icons.Rounded.Check else Icons.Rounded.DateRange, null)
                        Spacer(Modifier.width(12.dp))
                        Text(date(items[index].time, "MMMM yyyy"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(((starts.getOrNull(i + 1) ?: items.size) - index).toString(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
