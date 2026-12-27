package dev.rez.screenshift

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun panLimit(image: Float, viewport: Float, zoom: Float) =
    ((image * zoom - viewport) / 2f).coerceAtLeast(0f)

@Composable
fun ReviewPhoto(item: Shot, modifier: Modifier, toggle: () -> Unit) {
    val context = LocalContext.current
    val request = remember(item.key, item.generation) {
        ImageRequest.Builder(context).data(item.uri).size(2048, 6144)
            .placeholderMemoryCacheKey(item.thumbnailKey()).build()
    }
    val preview = LocalInspectionMode.current
    val reveal = remember(item.key) { Animatable(if (preview) 1f else 0f) }
    LaunchedEffect(item.key) { reveal.animateTo(1f, tween(165)) }
    BoxWithConstraints(modifier.clipToBounds()) {
        val w = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val h = constraints.maxHeight.coerceAtLeast(1).toFloat()
        val iw = item.width?.takeIf { it > 0 }?.toFloat() ?: w
        val ih = item.height?.takeIf { it > 0 }?.toFloat() ?: h
        val fit = minOf(w / iw, h / ih)
        val readable = (w / (iw * fit)).coerceIn(2.6f, 30f)
        var zoom by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val scope = rememberCoroutineScope()
        var job by remember { mutableStateOf<Job?>(null) }
        val tap by rememberUpdatedState(toggle)
        fun adjust(scale: Float, shift: Offset) {
            zoom = scale.coerceIn(1f, maxOf(6f, readable))
            val dx = panLimit(iw * fit, w, zoom)
            val dy = panLimit(ih * fit, h, zoom)
            pan = Offset(shift.x.coerceIn(-dx, dx), shift.y.coerceIn(-dy, dy))
        }
        val transform = rememberTransformableState { center: Offset, factor: Float, shift: Offset, _: Float ->
            job?.cancel()
            val anchor = center - Offset(w/2, h/2)
            adjust(zoom * factor, (pan - anchor) * factor + anchor + shift)
        }
        AsyncImage(request, item.name, Modifier.fillMaxSize()
            .pointerInput(w, h) {
                detectTapGestures(onTap = { tap() }, onDoubleTap = { point ->
                    job?.cancel()
                    val from = zoom
                    val origin = pan
                    val target = if (from > 1f) 1f else readable
                    val end = (Offset(w/2, h/2) - point) * (target - 1f)
                    job = scope.launch {
                        animate(0f, 1f, animationSpec = tween(220)) { t, _ ->
                            adjust(from + (target - from) * t, origin + (end - origin) * t)
                        }
                        adjust(target, end)
                    }
                })
            }.transformable(transform, canPan = { zoom > 1f })
            .graphicsLayer {
                alpha = reveal.value
                scaleX = zoom * (.985f + .015f * reveal.value)
                scaleY = scaleX
                translationX = pan.x
                translationY = pan.y
            }, contentScale = ContentScale.Fit)
    }
}
