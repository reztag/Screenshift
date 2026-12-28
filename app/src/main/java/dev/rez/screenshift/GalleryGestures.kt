package dev.rez.screenshift

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun Modifier.galleryGestures(
    grid: LazyGridState,
    items: List<Shot>,
    vm: GalleryViewModel,
    haptic: HapticFeedback,
    currentColumns: () -> Int,
    changeColumns: (Int) -> Unit,
): Modifier = pointerInput(grid, items, vm, haptic) {
    val edgeSize = 56.dp.toPx()
    val edgeStep = 24.dp.toPx()
    val glideSlop = 3.dp.toPx()
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = grid.shotIndexAt(down.position, items)
            var finger = down.position
            var pending: PointerEvent? = if (start == null || currentEvent.changes.count { it.pressed } > 1) {
                currentEvent
            } else withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var next = awaitPointerEvent(PointerEventPass.Initial)
                while (true) {
                    val pointer = next.changes.singleOrNull { it.pressed }
                    if (pointer == null || pointer.id != down.id ||
                        (pointer.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    finger = pointer.position
                    if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                    next = awaitPointerEvent(PointerEventPass.Initial)
                }
                next
            }

            var selecting = pending == null && start != null
            val original = if (selecting) vm.state.value.selected else emptySet()
            val adding = start != null && items[start].key !in original
            val heldAt = finger
            var lastIndex: Int? = null
            var limited = false

            // Every endpoint is applied to the same baseline so backtracking restores the original selection.
            fun selectTo(end: Int) {
                if (start == null || lastIndex == end) return
                val range = if (start <= end) start..end else start downTo end
                limited = vm.selectRange(original, items, range, adding)
                haptic.performHapticFeedback(if (lastIndex == null) HapticFeedbackType.LongPress else HapticFeedbackType.SegmentTick)
                lastIndex = end
            }

            fun updateEnd() {
                val viewport = grid.layoutInfo.viewportSize
                val point = Offset(
                    finger.x.coerceIn(0f, (viewport.width - 1).coerceAtLeast(0).toFloat()),
                    finger.y.coerceIn(0f, (viewport.height - 1).coerceAtLeast(0).toFloat()),
                )
                grid.shotIndexAt(point, items)?.let(::selectTo)
            }

            if (selecting && start != null) selectTo(start)
            var edgeScroll: Job? = null
            val columnsAtStart = currentColumns()
            var columns = columnsAtStart
            var factor = 1f
            var pinched = false
            try {
                do {
                    val event = pending ?: awaitPointerEvent(PointerEventPass.Initial)
                    pending = null
                    if (event.changes.count { it.pressed } >= 2) {
                        selecting = false
                        edgeScroll?.cancel()
                        pinched = true
                        factor *= event.calculateZoom()
                        val next = when {
                            factor > 1.20f -> (columns - 1).coerceAtLeast(FIRST_DENSITY)
                            factor < .83f -> (columns + 1).coerceAtMost(LAST_DENSITY)
                            else -> columns
                        }
                        if (next != columns) {
                            columns = next
                            changeColumns(next)
                            factor = 1f
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                    if (selecting) {
                        val pointer = event.changes.find { it.id == down.id }
                        if (pointer != null) {
                            finger = pointer.position
                            if (edgeScroll != null || (finger - heldAt).getDistance() > glideSlop) {
                                updateEnd()
                                if (edgeScroll == null && pointer.pressed) edgeScroll = launch {
                                    grid.scroll(MutatePriority.UserInput) {
                                        while (true) {
                                            val height = grid.layoutInfo.viewportSize.height.toFloat()
                                            val edge = minOf(edgeSize, height / 3).coerceAtLeast(1f)
                                            val up = (edge - finger.y).coerceIn(0f, edge)
                                            val lower = (finger.y - height + edge).coerceIn(0f, edge)
                                            val speed = (lower - up) / edge
                                            if (speed != 0f) {
                                                scrollBy(speed * abs(speed) * edgeStep)
                                                updateEnd()
                                            }
                                            delay(16)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (pinched || selecting) event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            } finally {
                edgeScroll?.cancel()
            }
            if (columns != columnsAtStart) vm.columns(columns)
            if (limited) vm.notifyUser(SELECTION_LIMIT_MESSAGE)
        }
    }
}

private fun LazyGridState.shotIndexAt(point: Offset, items: List<Shot>): Int? =
    layoutInfo.visibleItemsInfo.firstOrNull { cell ->
        point.x >= cell.offset.x && point.x < cell.offset.x + cell.size.width &&
            point.y >= cell.offset.y && point.y < cell.offset.y + cell.size.height &&
            cell.key == items.getOrNull(cell.index)?.key
    }?.index
