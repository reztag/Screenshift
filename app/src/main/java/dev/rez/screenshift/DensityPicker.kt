package dev.rez.screenshift

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DensityPicker(columns: Int, close: () -> Unit, choose: (Int) -> Unit) {
    val current = columns.coerceIn(3, 6)

    Panel("Grid columns", close) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (3..6).forEach { count ->
                DensityChoice(
                    count = count,
                    selected = count == current,
                    modifier = Modifier.weight(1f),
                    choose = {
                        choose(count)
                        close()
                    }
                )
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DensityChoice(count: Int, selected: Boolean, modifier: Modifier = Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val background by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Density choice fill"
    )
    val outline by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Density choice outline"
    )
    val stroke by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Density choice stroke"
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.outline,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Density choice indicator"
    )

    Column(
        modifier
            .heightIn(min = 106.dp)
            .clip(shape)
            .background(background)
            .border(stroke, outline, shape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = choose
            )
            .semantics { contentDescription = "$count columns${if (selected) ", selected" else ""}" }
            .padding(horizontal = 7.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(count.toString(), color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                style = MaterialTheme.typography.titleLarge)
            Box(
                Modifier.size(22.dp).clip(CircleShape)
                    .background(if (selected) colors.primary else Color.Transparent)
                    .border(1.dp, if (selected) colors.primary else colors.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = iconColor, modifier = Modifier.size(15.dp))
                }
            }
        }

        Spacer(Modifier.height(9.dp))
        DensityGridPreview(count = count, selected = selected)
    }
}

@Composable
private fun DensityGridPreview(count: Int, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tile = if (selected) colors.primary.copy(alpha = 0.58f) else colors.outlineVariant.copy(alpha = 0.82f)
    val leadTile = if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.72f)

    Column(
        Modifier.fillMaxWidth().height(45.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        repeat(4) { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(count) { column ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (row == 0 && column == 0) leadTile else tile)
                    )
                }
            }
        }
    }
}
