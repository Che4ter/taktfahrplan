package app.taktfahrplan.feature.event

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.dashedOutline
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.ui.pickIcon
import app.taktfahrplan.core.ui.pickName

private val ButtonPadding = 8.dp

/**
 * The ways to plan a session as one group of connected buttons, below each other if the labels need the room.
 * Tapping the active one takes the session out of the plan.
 */
@Composable
internal fun PickBar(
    pick: PickState?,
    options: List<PickState>,
    onPick: (PickState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .wrapContentWidth(Alignment.Start)
                .widthIn(max = MaxTextWidth),
        ) {
            val spacing = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            val isRow = maxWidth / options.size >= widestLabel(options) + ButtonPadding * 2 + ButtonGroupDefaults.ConnectedSpaceBetween
            val buttons = @Composable { modifier: Modifier ->
                options.forEachIndexed { index, option ->
                    PickButton(
                        option = option,
                        isActive = option == pick,
                        shape = connectedShape(isFirst = index == 0, isLast = index == options.lastIndex, isRow = isRow),
                        isIconAbove = isRow,
                        onClick = { onPick(option) },
                        modifier = modifier,
                    )
                }
            }
            if (isRow) {
                Row(horizontalArrangement = spacing) { buttons(Modifier.weight(1f)) }
            } else {
                Column(verticalArrangement = spacing) { buttons(Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun widestLabel(options: List<PickState>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val widest = options.maxOf { measurer.measure(stringResource(pickName(it)), style).size.width }
    return with(LocalDensity.current) { widest.toDp() }
}

/** Large corners at the ends of the group, small ones where buttons meet. */
@Composable
private fun connectedShape(isFirst: Boolean, isLast: Boolean, isRow: Boolean): CornerBasedShape {
    val outer = MaterialTheme.shapes.medium
    val inner = MaterialTheme.shapes.extraSmall
    return outer.copy(
        topStart = if (isFirst) outer.topStart else inner.topStart,
        topEnd = if (if (isRow) isLast else isFirst) outer.topEnd else inner.topEnd,
        bottomEnd = if (isLast) outer.bottomEnd else inner.bottomEnd,
        bottomStart = if (if (isRow) isFirst else isLast) outer.bottomStart else inner.bottomStart,
    )
}

@Composable
private fun PickButton(
    option: PickState,
    isActive: Boolean,
    shape: CornerBasedShape,
    isIconAbove: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val plan = TaktfahrplanTheme.colors
    val (container, content) = when (option) {
        PickState.Going -> plan.plan to plan.onPlan
        PickState.Maybe, PickState.WatchLater -> scheme.surface to scheme.onSurface
    }
    val isLater = isActive && option == PickState.WatchLater
    ToggleButton(
        checked = isActive,
        onCheckedChange = { onClick() },
        // Without a height it would be smaller than what a finger needs, and the outline would keep a distance from it.
        modifier = modifier
            .then(if (isLater) Modifier.dashedOutline(plan.planOutline, MaterialTheme.shapes.medium) else Modifier)
            .heightIn(min = 48.dp),
        shapes = ToggleButtonShapes(
            shape = shape,
            pressedShape = MaterialTheme.shapes.extraSmall,
            checkedShape = MaterialTheme.shapes.medium,
        ),
        colors = ToggleButtonDefaults.colors(
            containerColor = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            checkedContainerColor = container,
            checkedContentColor = content,
        ),
        border = BorderStroke(2.dp, plan.planOutline).takeIf { isActive && option == PickState.Maybe },
        contentPadding = PaddingValues(ButtonPadding),
    ) {
        val icon = @Composable { Icon(painterResource(pickIcon(option)), contentDescription = null) }
        val label = @Composable { Text(stringResource(pickName(option)), style = MaterialTheme.typography.labelLarge) }
        if (isIconAbove) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                icon()
                label()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                label()
            }
        }
    }
}
