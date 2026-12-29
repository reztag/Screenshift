package dev.rez.screenshift

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

@Composable
internal fun SelectionTray(
    items: List<Shot>,
    preview: (Shot) -> Unit,
    remove: (Shot) -> Unit,
    move: (() -> Unit)?,
    tag: () -> Unit,
    mark: () -> Unit,
    marked: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(top = 6.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Surface(Modifier.widthIn(max = 620.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
            val strip = rememberLazyListState()
            val previous = remember { androidx.compose.runtime.mutableIntStateOf(0) }
            LaunchedEffect(items.size) {
                val grew = items.size > previous.intValue
                previous.intValue = items.size
                if (grew) strip.animateScrollToItem(items.lastIndex)
            }
            LazyRow(state = strip, contentPadding = PaddingValues(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                items(items, key = Shot::key) { shot ->
                    Box(Modifier.size(width = 68.dp, height = 60.dp)) {
                        Surface(onClick = { preview(shot) }, modifier = Modifier.matchParentSize(),
                            shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                            AsyncImage(shot.thumbnailRequest(), "Preview ${shot.name}", Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop)
                        }
                        Surface(onClick = { remove(shot) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(25.dp),
                            shape = CircleShape, color = colors.surfaceContainerLowest,
                            contentColor = colors.onSurface) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, "Remove ${shot.name} from selection", Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        SelectionTools(move, tag, mark, marked)
    }
}

@Composable
internal fun SelectionPreview(items: List<Shot>, initialPage: Int, keep: ((Shot) -> Unit)? = null, close: () -> Unit) {
    val pager = rememberPagerState(initialPage = initialPage) { items.size }
    val item = items.getOrNull(pager.currentPage) ?: return
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val pull = remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 90.dp.toPx() }
    val slide = animateFloatAsState(pull.floatValue, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Preview pull")
    PhotoLayer(close, dim = { 1f - (slide.value / threshold).coerceIn(0f, 1f) * .55f }) { progress, dismiss ->
        Surface(Modifier.align(Alignment.Center).widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight(.93f)
            .padding(horizontal = 12.dp)
            .draggable(rememberDraggableState { dy -> pull.floatValue = (pull.floatValue + dy).coerceAtLeast(0f) },
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (pull.floatValue >= threshold || (pull.floatValue > threshold * .2f && velocity > threshold * 9)) {
                        dismiss()
                    } else pull.floatValue = 0f
                })
            .graphicsLayer {
                val t = progress.value.coerceIn(0f, 1f)
                val down = slide.value.coerceAtLeast(0f)
                scaleX = .7f + .3f * t - .07f * (down / threshold).coerceIn(0f, 1f)
                scaleY = scaleX
                translationY = down + size.height * .24f * (1f - t)
                alpha = t
            },
            shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerHigh) {
            Column(Modifier.fillMaxSize().padding(6.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (items.size > 1) Text("${pager.currentPage + 1} of ${items.size}",
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                    Hint("Close preview") {
                        FilledTonalIconButton(onClick = dismiss) {
                            Icon(Icons.Rounded.Close, "Close preview")
                        }
                    }
                }
                Surface(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                    color = colors.surfaceContainerLowest) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), key = { items[it].key }) { page ->
                        val shot = items[page]
                        val request = remember(shot.key, shot.generation) {
                            ImageRequest.Builder(context).data(shot.uri)
                                .placeholderMemoryCacheKey(shot.thumbnailKey()).build()
                        }
                        AsyncImage(request, shot.name, Modifier.fillMaxSize().padding(4.dp),
                            contentScale = ContentScale.Fit)
                    }
                }
                if (keep != null) FilledTonalButton({ keep(item) }, Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("Keep this screenshot")
                }
            }
        }
    }
}
