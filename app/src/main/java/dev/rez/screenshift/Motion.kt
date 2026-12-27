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

// The previous screen stays laid out so cancelling back preserves its scroll position.
@Composable
fun MotionLayer(close: () -> Unit, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val inspecting = LocalInspectionMode.current
    val amount = remember { Animatable(if (inspecting) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val latestClose by rememberUpdatedState(close)
    var closing by remember { mutableStateOf(false) }
    var edge by remember { mutableFloatStateOf(0f) }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                amount.animateTo(0f, tween(150, easing = FastOutLinearInEasing))
                latestClose()
            }
        }
    }
    LaunchedEffect(Unit) { amount.animateTo(1f, settle) }
    PredictiveBackHandler { events ->
        try {
            events.collect { event ->
                if (!closing) {
                    edge = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    amount.snapTo(1f - event.progress * .62f)
                }
            }
            dismiss()
        } catch (cancelled: CancellationException) {
            if (!closing) scope.launch {
                amount.animateTo(1f, settle)
                edge = 0f
            }
            throw cancelled
        }
    }
    Surface(Modifier.fillMaxSize().graphicsLayer {
        val fraction = amount.value.coerceIn(0f, 1f)
        val retreat = 1f - fraction
        scaleX = 1f - .105f * retreat
        scaleY = scaleX
        translationX = edge * retreat * size.width * .04f
        translationY = (1f - kotlin.math.abs(edge)) * retreat * 22.dp.toPx()
        alpha = (fraction * 1.65f).coerceAtMost(1f)
        clip = retreat > 0f
        shape = RoundedCornerShape((32f * retreat).dp)
    }.semantics { isTraversalGroup = true }) {
        content(dismiss)
    }
}

fun Modifier.coveredByOverlay(covered: Boolean): Modifier =
    if (covered) clearAndSetSemantics { hideFromAccessibility() } else this
