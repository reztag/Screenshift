package dev.rez.screenshift

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.Job
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import kotlinx.coroutines.launch

internal fun Shot.thumbnailKey() = "thumb:$key:$generation"

@Composable
internal fun Shot.thumbnailRequest(): coil3.request.ImageRequest {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(key, generation) {
        coil3.request.ImageRequest.Builder(context).data(uri).memoryCacheKey(thumbnailKey()).build()
    }
}

class GridAnchor(private val grid: LazyGridState) {
    suspend fun follow(key: String, index: Int) {
        val layout = grid.layoutInfo
        if (index in 0 until layout.totalItemsCount && layout.visibleItemsInfo.none { it.key == key }) {
            grid.scrollToItem(index)
        }
    }
}

@Composable
fun PhotoLayer(close: () -> Unit, dim: () -> Float = { 1f },
               content: @Composable BoxScope.(State<Float>, () -> Unit) -> Unit) {
    val inspect = LocalInspectionMode.current
    val progress = remember { mutableFloatStateOf(if (inspect) 1f else 0f) }
    val latestClose by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    var motion by remember { mutableStateOf<Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    fun settle(target: Float) {
        motion?.cancel()
        motion = scope.launch {
            val spec = tween<Float>(if (target == 0f) 130 else 165, easing = FastOutSlowInEasing)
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
    androidx.activity.compose.BackHandler(onBack = dismiss)
    Box(Modifier.fillMaxSize()
        .drawBehind { drawRect(Color.Black, alpha = progress.floatValue.coerceIn(0f, 1f) * dim().coerceIn(0f, 1f)) }
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
        content(progress, dismiss)
    }
}
