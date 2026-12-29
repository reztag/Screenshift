package dev.rez.screenshift

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private fun utcDay(millis: Long) = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()
private fun LocalDate.utcMillis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

@Composable
internal fun GalleryDatePicker(
    start: Long?, end: Long?, oldest: Long?, close: () -> Unit, apply: (Long?, Long?) -> Unit
) {
    val today = remember { LocalDate.now() }
    val initial = remember(start) { start?.let(::utcDay) }
    val firstYear = minOf(today.year - 5, oldest?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).year
    } ?: today.year, initial?.year ?: today.year)
    var from by rememberSaveable { mutableStateOf(start) }
    var through by rememberSaveable { mutableStateOf(end) }
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(initial ?: today).toString()) }
    val month = remember(monthKey) { YearMonth.parse(monthKey) }
    var years by rememberSaveable { mutableStateOf(false) }
    val startDay = from?.let(::utcDay)
    val endDay = through?.let(::utcDay)
    val c = MaterialTheme.colorScheme
    val format = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }
    val monthFormat = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }
    fun preset(day: LocalDate) {
        from = day.utcMillis()
        through = today.utcMillis()
        monthKey = YearMonth.from(today).toString()
        years = false
    }
    Panel("Date range", close) {
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { ChoicePill("Last 7 days", { preset(today.minusDays(6)) },
                        selected = endDay == today && startDay == today.minusDays(6)) }
                    item { ChoicePill("Last 30 days", { preset(today.minusDays(29)) },
                        selected = endDay == today && startDay == today.minusDays(29)) }
                    item { ChoicePill("This month", { preset(today.withDayOfMonth(1)) },
                        selected = endDay == today && startDay == today.withDayOfMonth(1)) }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = c.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("From", style = MaterialTheme.typography.labelMedium)
                            Text(startDay?.format(format) ?: "Pick a date", style = MaterialTheme.typography.titleSmall)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Through", style = MaterialTheme.typography.labelMedium)
                            Text(endDay?.format(format) ?: "Optional", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Hint("Previous month") {
                        IconButton({ monthKey = month.minusMonths(1).toString() },
                            enabled = month > YearMonth.of(firstYear, 1)) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month")
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        TextButton({ years = !years }) {
                            Text(month.format(monthFormat), style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Rounded.ArrowDropDown, if (years) "Close years" else "Choose year")
                        }
                        DropdownMenu(years, { years = false }, Modifier.heightIn(max = 270.dp)) {
                            for (year in today.year downTo firstYear) {
                                DropdownMenuItem({ Text(year.toString()) }, {
                                    monthKey = minOf(month.withYear(year), YearMonth.from(today)).toString()
                                    years = false
                                })
                            }
                        }
                    }
                    Hint("Next month") {
                        IconButton({ monthKey = month.plusMonths(1).toString() },
                            enabled = month < YearMonth.from(today)) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
                        }
                    }
                }
            }
            item {
                MonthDays(month, today, startDay, endDay) { day ->
                    when {
                        startDay == null || endDay != null -> { from = day.utcMillis(); through = null }
                        day < startDay -> { from = day.utcMillis(); through = startDay.utcMillis() }
                        else -> through = day.utcMillis()
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ apply(null, null) }, enabled = start != null || from != null) { Text("Clear") }
            Spacer(Modifier.weight(1f))
            Button({ apply(from, through ?: from) }, enabled = from != null) {
                Text(if (from != null && through == null) "Show this day" else "Apply range")
            }
        }
    }
}

@Composable
private fun MonthDays(month: YearMonth, today: LocalDate, from: LocalDate?, through: LocalDate?,
    select: (LocalDate) -> Unit) {
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val firstWeekday = WeekFields.of(locale).firstDayOfWeek
    val offset = (month.atDay(1).dayOfWeek.value - firstWeekday.value + 7) % 7
    val c = MaterialTheme.colorScheme
    Column {
        Row {
            repeat(7) { index ->
                val weekday = DayOfWeek.of((firstWeekday.value - 1 + index) % 7 + 1)
                Box(Modifier.weight(1f).height(24.dp), contentAlignment = Alignment.Center) {
                    Text(weekday.getDisplayName(TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
            }
        }
        repeat(6) { row ->
            Row {
                repeat(7) { column ->
                    val number = row * 7 + column - offset + 1
                    val cell = Modifier.weight(1f).height(44.dp)
                    if (number !in 1..month.lengthOfMonth()) Spacer(cell) else {
                        val day = month.atDay(number)
                        val endpoint = day == from || day == through
                        val between = from != null && through != null && day > from && day < through
                        Box(cell.clip(CircleShape)
                            .background(when {
                                endpoint -> c.primary
                                between -> c.primaryContainer
                                else -> androidx.compose.ui.graphics.Color.Transparent
                            })
                            .selectable(endpoint, enabled = day <= today, role = Role.RadioButton,
                                onClick = { select(day) })
                            .semantics { contentDescription = day.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG)) },
                            contentAlignment = Alignment.Center) {
                            Text(number.toString(), style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    endpoint -> c.onPrimary
                                    between -> c.onPrimaryContainer
                                    day > today -> c.onSurface.copy(alpha = .38f)
                                    else -> c.onSurface
                                })
                        }
                    }
                }
            }
        }
    }
}
