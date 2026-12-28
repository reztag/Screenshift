package dev.rez.screenshift

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Keep the underlying screen laid out. Only transform the entire foreground surface
// while the finger is down. The normal close animation starts after commitment.
@Composable
internal fun Modifier.backSurface(closing: Boolean, visibility: () -> Float, dismiss: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val amount = remember { Animatable(0f) }
    var edge by remember { mutableFloatStateOf(1f) }
    val restore = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    PredictiveBackHandler { events ->
        try {
            events.collect { event ->
                if (!closing) {
                    edge = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    amount.snapTo(event.progress.coerceIn(0f, 1f))
                }
            }
            dismiss()
        } catch (cancelled: CancellationException) {
            if (!closing) scope.launch { amount.animateTo(0f, restore) }
            throw cancelled
        }
    }
    return graphicsLayer {
        // Release the transform as the close animation reaches its final bounds.
        val p = amount.value.coerceIn(0f, 1f) * visibility().coerceIn(0f, 1f)
        scaleX = 1f - .14f * p
        scaleY = scaleX
        translationX = edge * size.width * .043f * p
        alpha = 1f - .24f * p
        clip = p > 0f
        if (clip) shape = RoundedCornerShape((32f * p).dp)
    }
}

@Composable
fun MotionLayer(close: () -> Unit, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val inspecting = LocalInspectionMode.current
    val amount = remember { Animatable(if (inspecting) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val latestClose by rememberUpdatedState(close)
    var closing by remember { mutableStateOf(false) }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                amount.animateTo(0f, tween(165, easing = FastOutLinearInEasing))
                latestClose()
            }
        }
    }
    LaunchedEffect(Unit) { amount.animateTo(1f, settle) }
    Surface(Modifier.fillMaxSize().backSurface(closing, { 1f }, dismiss).graphicsLayer {
        val fraction = amount.value.coerceIn(0f, 1f)
        scaleX = .94f + .06f * fraction
        scaleY = scaleX
        translationY = (1f - fraction) * 18.dp.toPx()
        alpha = fraction
    }.semantics { isTraversalGroup = true }) {
        content(dismiss)
    }
}

fun Modifier.coveredByOverlay(covered: Boolean): Modifier =
    if (covered) clearAndSetSemantics { hideFromAccessibility() } else this
