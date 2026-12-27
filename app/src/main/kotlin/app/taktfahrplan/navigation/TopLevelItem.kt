package app.taktfahrplan.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.MorphingShapes

/** Material's item with the shapes of this app. Material offers only a pill, so the item has its own background and ripple. */
@Composable
internal fun TopLevelItem(
    destination: TopLevelDestination,
    selected: Boolean,
    suiteType: NavigationSuiteType,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val labelBesideIcon = suiteType == NavigationSuiteType.ShortNavigationBarMedium
    val room = Modifier.padding(vertical = 6.dp)
    // The bar is taller than its items need, a rail gives them no room of their own.
    val isRail = suiteType == NavigationSuiteType.WideNavigationRailCollapsed
    Box(if (isRail) Modifier else room, propagateMinConstraints = true) {
        ItemBackground(selected, interactions, Modifier.matchParentSize())
        // Else a second ripple would show the pill.
        CompositionLocalProvider(LocalRippleConfiguration provides null) {
            NavigationSuiteItem(
                selected = selected,
                onClick = onClick,
                icon = { TopLevelIcon(destination, selected) },
                label = {
                    Text(
                        text = stringResource(destination.label),
                        modifier = if (labelBesideIcon) Modifier else Modifier.padding(horizontal = 8.dp),
                        // Shrinks to stay on the background when large text meets a narrow phone.
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 9.sp,
                            maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
                        ),
                        maxLines = 1,
                    )
                },
                modifier = if (isRail) room else Modifier,
                navigationSuiteType = suiteType,
                colors = ShortNavigationBarItemDefaults.colors(
                    selectedIndicatorColor = Color.Transparent,
                    selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                interactionSource = interactions,
            )
        }
    }
}

/**
 * Grows from the middle to the sides like the pill of Material, with corners that change like those of the days.
 * It has a margin at the sides, because the items share their edges and expect their full width.
 */
@Composable
private fun ItemBackground(isSelected: Boolean, interactions: InteractionSource, modifier: Modifier = Modifier) {
    val isPressed by interactions.collectIsPressedAsState()
    val selection = animateFloatAsState(if (isSelected) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "selection")
    val press = animateFloatAsState(if (isPressed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "press")
    val corners = MorphingShapes.corners()
    val color = MaterialTheme.colorScheme.secondaryContainer
    Box(
        modifier
            .padding(horizontal = 6.dp)
            .drawBehind {
                val width = size.width * selection.value.coerceAtLeast(0f)
                drawRoundRect(
                    color = color,
                    topLeft = Offset((size.width - width) / 2, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(corners.radius(size, this, selection.value, press.value)),
                )
            }
            .graphicsLayer {
                shape = RoundedCornerShape(corners.radius(size, this, selection.value, press.value))
                clip = true
            }
            .indication(interactions, ripple(focusRingShape = MorphingShapes.selected)),
    )
}
