package dev.rez.screenshift

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.Job
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInspectionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun Shot.thumbnailKey() = "thumb:$key:$generation"

class GridAnchor(private val grid: LazyGridState) {
    var hiddenKey by mutableStateOf<String?>(null)
    var origin by mutableStateOf(Offset.Zero)

    fun bounds(key: String): Rect? {
        val tile = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        return Rect(origin + Offset(tile.offset.x.toFloat(), tile.offset.y.toFloat()),
            Size(tile.size.width.toFloat(), tile.size.height.toFloat()))
    }

    suspend fun follow(key: String, index: Int) {
        if (bounds(key) == null && index in 0 until grid.layoutInfo.totalItemsCount) grid.scrollToItem(index)
    }
}

@Composable
fun PhotoLayer(close: () -> Unit, content: @Composable BoxScope.(State<Float>, () -> Unit) -> Unit) {
    val inspect = LocalInspectionMode.current
    val progress = remember { mutableFloatStateOf(if (inspect) 1f else 0f) }
    val latestClose by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    var motion by remember { mutableStateOf<Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    fun settle(target: Float) {
        motion?.cancel()
        motion = scope.launch {
            val spec = when {
                target == 0f -> tween<Float>(100 + (135 * progress.floatValue).toInt(), easing = LinearOutSlowInEasing)
                progress.floatValue > 0f -> spring(dampingRatio = .91f, stiffness = 540f)
                else -> tween(255, easing = FastOutSlowInEasing)
            }
            animate(progress.floatValue, target, animationSpec = spec) { value, _ ->
                progress.floatValue = value
            }
            if (target == 0f) latestClose()
        }
    }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            settle(0f)
        }
    }
    LaunchedEffect(Unit) { settle(1f) }
    PredictiveBackHandler { events ->
        try {
            // Android already eases the touch progress. Keep that phase directly finger-driven.
            var start: Float? = null
            events.collect { event ->
                if (!closing) {
                    if (start == null) {
                        motion?.cancel()
                        start = progress.floatValue
                    }
                    progress.floatValue = requireNotNull(start) * (1f - .88f * event.progress)
                }
            }
            dismiss()
        } catch (cancelled: CancellationException) {
            if (!closing) settle(1f)
            throw cancelled
        }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope {
        while (true) awaitPointerEvent()
    } }) {
        Box(Modifier.matchParentSize().graphicsLayer {
            val t = progress.floatValue.coerceIn(0f, 1f)
            alpha = t * t
        }
            .background(Color.Black))
        content(progress, dismiss)
    }
}

// Interpolate the crop window separately from the image. The thumbnail fills a square,
// while the open image fits the viewport without stretching even very long screenshots.
@Composable
fun Modifier.photoBounds(anchor: GridAnchor?, shot: Shot, progress: State<Float>): Modifier {
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val destination = remember(anchor, shot.key) {
        derivedStateOf { anchor?.bounds(shot.key) }
    }
    fun target() = destination.value?.translate(-viewport.topLeft)
    return onGloballyPositioned {
        viewport = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }.drawWithContent {
        val t = progress.value.coerceIn(0f, 1f)
        val tile = if (t < 1f) target() else null
        if (tile == null) drawContent() else {
            val frame = lerp(tile, Rect(Offset.Zero, size), t)
            clipRect(frame.left, frame.top, frame.right, frame.bottom) { this@drawWithContent.drawContent() }
        }
    }.graphicsLayer {
        val remaining = (1f - progress.value).coerceIn(0f, 1f)
        val tile = if (remaining > 0f) target() else null
        if (tile != null && size.minDimension > 0f) {
            val w = shot.width?.takeIf { it > 0 }?.toFloat() ?: size.width
            val h = shot.height?.takeIf { it > 0 }?.toFloat() ?: size.height
            val fit = minOf(size.width / w, size.height / h)
            val crop = maxOf(tile.width / w, tile.height / h)
            scaleX = 1f + (crop / fit - 1f) * remaining
            scaleY = scaleX
            translationX = (tile.center.x - size.width / 2) * remaining
            translationY = (tile.center.y - size.height / 2) * remaining
        } else {
            scaleX = 1f - .24f * remaining
            scaleY = scaleX
            translationX = 0f
            translationY = 0f
        }
        alpha = if (tile == null) 1f - remaining else 1f
    }
}
