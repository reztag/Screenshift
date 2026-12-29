package dev.rez.screenshift

import androidx.compose.foundation.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import java.time.format.TextStyle
import java.util.Locale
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
fun ColumnScope.Timeline(items: List<Shot>, grid: LazyGridState, tools: @Composable RowScope.() -> Unit, content: @Composable (Boolean) -> Unit) {
    var months by remember(items) { mutableStateOf<Map<YearMonth?, Int>>(emptyMap()) }
    LaunchedEffect(items) {
        months = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { monthIndex(items) }
    }
    val years = remember(months) {
        months.entries.filter { it.key != null }.distinctBy { it.key!!.year }
    }
    var jump by remember { mutableStateOf(false) }
    var drag by remember(items) { mutableStateOf<Float?>(null) }
    var slow by remember { mutableStateOf(false) }
    val top by remember { derivedStateOf { grid.firstVisibleItemIndex } }
    val label = remember(items, top) { date(items[top.coerceIn(items.indices)].time, "MMMM yyyy") }
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(onClick = { jump = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.padding(start = 2.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(label, label = "Visible month") {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                Icon(Icons.Rounded.ArrowDropDown, "Jump to month")
            }
        }
        tools()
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
    if (jump && months.isNotEmpty()) Panel("Jump to month", { jump = false }) {
        MonthChooser(months, items.size, top) { index ->
            jump = false
            grid.requestScrollToItem(index)
        }
    }
}

@Composable
private fun ColumnScope.MonthChooser(months: Map<YearMonth?, Int>, total: Int, top: Int, jump: (Int) -> Unit) {
    val counts = remember(months, total) {
        val entries = months.entries.toList()
        entries.mapIndexed { i, entry ->
            entry.key to ((entries.getOrNull(i + 1)?.value ?: total) - entry.value)
        }.toMap()
    }
    val current = months.entries.lastOrNull { it.value <= top }?.key
    val years = remember(months) { months.keys.mapNotNull { it?.year }.distinct().sortedDescending() }
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val c = MaterialTheme.colorScheme
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (years.isNotEmpty()) key(years) {
            val initial = years.indexOf(current?.year).coerceAtLeast(0)
            val pager = rememberPagerState(initial) { years.size }
            val strip = rememberLazyListState((initial - 1).coerceAtLeast(0))
            val scope = rememberCoroutineScope()
            LaunchedEffect(pager.currentPage) {
                strip.animateScrollToItem((pager.currentPage - 1).coerceAtLeast(0))
            }
            LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(years.size) { index ->
                    val selected = index == pager.currentPage
                    Surface(selected, onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        color = if (selected) c.primary else c.surfaceContainerHigh, shape = CircleShape) {
                        Text(years[index].toString(), Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            HorizontalPager(pager, modifier = Modifier.fillMaxWidth()) { page ->
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(3) { col ->
                                val month = YearMonth.of(years[page], row * 3 + col + 1)
                                val index = months[month]
                                val active = month == current
                                Surface(onClick = { index?.let(jump) }, enabled = index != null,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(if (active) 28.dp else 16.dp),
                                    color = when {
                                        active -> c.primaryContainer
                                        index == null -> c.surfaceContainer
                                        else -> c.surfaceContainerHigh
                                    }) {
                                    Column(Modifier.heightIn(min = 68.dp).padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Text(month.month.getDisplayName(TextStyle.SHORT, locale),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (index == null) c.onSurface.copy(.34f) else LocalContentColor.current)
                                        if (index != null) Text(counts.getValue(month).toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (active) c.onPrimaryContainer else c.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        months[null]?.let { index ->
            TextButton({ jump(index) }, Modifier.padding(horizontal = 16.dp)) {
                Text("Unknown date  ·  ${counts[null]}")
            }
        }
    }
}
