package dev.rez.screenshift

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ink = Color(0xff31235e)
private val lilac = Color(0xffc6b5ff)
private val apricot = Color(0xffffb079)
private val citron = Color(0xffdef591)

internal val LocalAccentPreview = staticCompositionLocalOf<MutableState<Int?>?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Hint(label: String, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val position = remember(safe, density) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val gap = with(density) { 8.dp.roundToPx() }
                val left = safe.getLeft(density, layoutDirection) + gap
                val right = windowSize.width - safe.getRight(density, layoutDirection) - popupContentSize.width - gap
                val top = safe.getTop(density) + gap
                val bottom = windowSize.height - safe.getBottom(density) - popupContentSize.height - gap
                val x = anchorBounds.center.x - popupContentSize.width / 2
                val above = anchorBounds.top - gap - popupContentSize.height
                val y = if (above >= top) above else anchorBounds.bottom + gap
                return IntOffset(x.coerceIn(left, maxOf(left, right)), y.coerceIn(top, maxOf(top, bottom)))
            }
        }
    }
    TooltipBox(positionProvider = position,
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(),
        content = content)
}

@Composable
internal fun ChoicePill(text: String, onClick: () -> Unit, selected: Boolean = false,
    enabled: Boolean = true, leading: (@Composable () -> Unit)? = null, removable: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val fill by androidx.compose.animation.animateColorAsState(
        if (selected) c.primary else c.surfaceContainerHighest, MaterialTheme.motionScheme.fastEffectsSpec())
    val ink by androidx.compose.animation.animateColorAsState(
        if (selected) c.onPrimary else c.onSurface, MaterialTheme.motionScheme.fastEffectsSpec())
    Surface(selected = selected, onClick = onClick, enabled = enabled, shape = CircleShape,
        color = fill, contentColor = ink, modifier = Modifier.widthIn(max = 240.dp)) {
        Row(Modifier.heightIn(min = 38.dp).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            leading?.invoke()
            Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (removable) Icon(Icons.Rounded.Close, "Remove filter", Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenshiftTheme(
    wallpaper: Boolean = true,
    hue: Int? = null,
    black: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val accentPreview = remember { mutableStateOf<Int?>(null) }
    val activeHue = accentPreview.value ?: hue
    val baseColors = when {
        wallpaper && activeHue == null && Build.VERSION.SDK_INT >= 31 -> dynamicDarkColorScheme(context)
        else -> remember { darkColorScheme(
            primary = lilac, onPrimary = ink, primaryContainer = Color(0xff493884),
            onPrimaryContainer = Color(0xffe9dfff), tertiary = citron, onTertiary = Color(0xff263403),
            tertiaryContainer = Color(0xff39491d), onTertiaryContainer = citron,
            surface = Color(0xff141319), surfaceContainer = Color(0xff23212d)
        ) }
    }
    val palette = remember(baseColors, activeHue, black) {
        val colors = if (activeHue == null) baseColors else {
            fun tone(light: Float, saturation: Float = .62f, shift: Int = 0) =
                Color.hsl(((activeHue + shift) % 360).toFloat(), saturation, light)
            baseColors.copy(
                primary = tone(.81f), onPrimary = tone(.15f),
                primaryContainer = tone(.30f,.45f), onPrimaryContainer = tone(.93f),
                secondary = tone(.81f,.35f), onSecondary = tone(.15f,.35f),
                secondaryContainer = tone(.26f,.23f), onSecondaryContainer = tone(.93f,.35f),
                tertiary = tone(.81f,.65f,145), onTertiary = tone(.13f,.65f,145),
                tertiaryContainer = tone(.24f,.46f,145), onTertiaryContainer = tone(.90f,.70f,145),
                surface = tone(.075f,.12f), surfaceContainer = tone(.14f,.13f),
                surfaceContainerLow = tone(.11f,.12f), surfaceContainerHigh = tone(.18f,.12f)
            )
        }
        if (black) colors.copy(background = Color.Black, surface = Color.Black,
            surfaceContainerLowest = Color.Black) else colors
    }
    val type = remember {
        val base = Typography()
        base.copy(
            displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.6).sp),
            headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp),
            headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-.85).sp),
            headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
            bodySmall = base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp)
        )
    }
    CompositionLocalProvider(LocalAccentPreview provides accentPreview) {
        MaterialExpressiveTheme(colorScheme = palette, typography = type,
            motionScheme = MotionScheme.expressive(), content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionButton(onClick: () -> Unit, modifier: Modifier = Modifier,
                 content: @Composable RowScope.() -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 52.dp),
        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(16.dp)),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp), content = content)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Emblem(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(MaterialTheme.colorScheme.tertiaryContainer,
        MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onTertiaryContainer) {
            content()
        }
    }
}

// A pair of overlapping photo prints. The same silhouette appears on the launcher.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhotoPrints() {
    val preview = LocalInspectionMode.current
    var ready by remember { mutableStateOf(preview) }
    LaunchedEffect(Unit) { ready = true }
    val spread by animateFloatAsState(if (ready) 1f else 0f,
        MaterialTheme.motionScheme.slowSpatialSpec(), label = "Fan out prints")
    Box(Modifier.size(276.dp, 222.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.offset((-39).dp, (-6).dp).graphicsLayer { rotationZ = -15f * spread }
            .size(132.dp, 168.dp).background(lilac, RoundedCornerShape(26.dp))) {
            Box(Modifier.padding(13.dp).fillMaxSize().background(ink, RoundedCornerShape(17.dp)))
            Box(Modifier.align(Alignment.TopStart).offset(23.dp, 28.dp)
                .size(42.dp).background(citron, MaterialShapes.Flower.toShape()))
        }
        Box(Modifier.offset(25.dp, 6.dp).graphicsLayer { rotationZ = 10f * spread }
            .size(142.dp, 174.dp).background(ink, RoundedCornerShape(26.dp)).padding(10.dp)) {
            Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Color(0xffe9e1ff))) {
                val w = size.width
                val h = size.height
                drawCircle(apricot, w * .17f, Offset(w * .67f, h * .28f))
                drawPath(Path().apply {
                    moveTo(0f, h * .42f)
                    cubicTo(w * .38f, h * .31f, w * .48f, h * .79f, w, h * .58f)
                    lineTo(w, h); lineTo(0f, h); close()
                }, lilac)
                drawPath(Path().apply {
                    moveTo(0f, h * .82f)
                    cubicTo(w * .33f, h * .91f, w * .61f, h * .48f, w, h * .53f)
                    lineTo(w, h); lineTo(0f, h); close()
                }, Color(0xff714ed8))
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).offset((-8).dp, (-6).dp).rotate(-12f)
            .size(78.dp).background(citron, MaterialShapes.Cookie9Sided.toShape()), Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(40.dp), tint = ink)
        }
        Box(Modifier.align(Alignment.TopEnd).size(40.dp).background(apricot, MaterialShapes.SoftBurst.toShape()))
    }
}
