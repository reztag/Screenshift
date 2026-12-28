package dev.rez.screenshift

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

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
    androidx.activity.compose.BackHandler(onBack = dismiss)
    Surface(Modifier.fillMaxSize().graphicsLayer {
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
