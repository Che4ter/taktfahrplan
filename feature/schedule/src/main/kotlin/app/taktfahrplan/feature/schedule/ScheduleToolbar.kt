package app.taktfahrplan.feature.schedule

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.feature.schedule.calendar.CalendarZoomState
import app.taktfahrplan.feature.schedule.calendar.ZoomLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val SpaceAbove = 8.dp

/** What the toolbar takes at the lower edge. The content ends above it. */
internal val ToolbarClearance = SpaceAbove + FloatingToolbarDefaults.ContainerSize + FloatingToolbarDefaults.ScreenOffset

/** How long the content must rest until the toolbar comes back. */
private const val REST_MILLIS = 700L

private val ButtonPadding = PaddingValues(horizontal = 14.dp)
private val IconSize = 20.dp
private val IconGap = 8.dp

/** Leaves while the content scrolls down, and comes back while it scrolls up or as soon as it rests. */
@Composable
internal fun rememberToolbarScrollBehavior(isScrolling: () -> Boolean): FloatingToolbarScrollBehavior {
    val behavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)
    val currentIsScrolling by rememberUpdatedState(isScrolling)
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(behavior.state) {
        snapshotFlow { currentIsScrolling() }.collectLatest { scrolling ->
            if (scrolling) return@collectLatest
            delay(REST_MILLIS)
            animate(behavior.state.offset, targetValue = 0f, animationSpec = spec) { offset, _ -> behavior.state.offset = offset }
        }
    }
    return behavior
}

/**
 * Floats above the lower edge of the schedule. The names of its buttons give way when the pane is too narrow for them.
 *
 * @param zoom the calendar to zoom, or `null` for the list
 */
@Composable
internal fun ScheduleToolbar(
    zoom: CalendarZoomState?,
    showsNow: Boolean,
    activeFilters: Int,
    scrollBehavior: FloatingToolbarScrollBehavior,
    onShowNow: () -> Unit,
    onOpenFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = stringResource(R.string.now)
    val filter = stringResource(R.string.filter)
    val zoomWidth = if (zoom == null) 0.dp else 96.dp
    val nowWidth = if (showsNow) buttonWidth(now) else 0.dp
    // Room for the badge, whether it is there or not, so that the names do not come and go with it.
    val fullWidth = zoomWidth + nowWidth + buttonWidth(filter) + 56.dp

    // Up to the edge of the pane, because the toolbar leaves as far as that is away.
    BoxWithConstraints(modifier.fillMaxWidth().height(ToolbarClearance).clipToBounds(), Alignment.TopCenter) {
        val hasNames = fullWidth <= maxWidth - 16.dp
        HorizontalFloatingToolbar(
            expanded = true,
            // Before the content, which can be long.
            modifier = Modifier.padding(top = SpaceAbove).semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            },
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                toolbarContentColor = MaterialTheme.colorScheme.onSurface,
            ),
            scrollBehavior = scrollBehavior,
            shape = MaterialTheme.shapes.large,
            expandedShadowElevation = 6.dp,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (zoom != null) ZoomButtons(zoom)
                if (showsNow) {
                    ToolbarButton(
                        name = now,
                        description = stringResource(R.string.now_description),
                        icon = TaktfahrplanIcons.Schedule,
                        hasName = hasNames,
                        colors = ButtonDefaults.buttonColors(Color.Transparent, MaterialTheme.colorScheme.onSurface),
                        onClick = onShowNow,
                    )
                }
                ToolbarButton(
                    name = filter,
                    description = when (activeFilters) {
                        0 -> filter
                        else -> pluralStringResource(R.plurals.filter_active, activeFilters, activeFilters)
                    },
                    icon = TaktfahrplanIcons.Filter,
                    hasName = hasNames,
                    colors = ButtonDefaults.buttonColors(),
                    onClick = onOpenFilter,
                    number = activeFilters,
                )
            }
        }
    }
}

@Composable
private fun buttonWidth(name: String): Dp = textWidth(name) + IconSize + IconGap + 28.dp

/** How wide [text] is on a button. */
@Composable
internal fun textWidth(text: String): Dp {
    val width = rememberTextMeasurer().measure(text, MaterialTheme.typography.labelLarge).size.width
    return with(LocalDensity.current) { width.toDp() }
}

@Composable
private fun ZoomButtons(state: CalendarZoomState) {
    val scope = rememberCoroutineScope()
    fun zoomTo(level: ZoomLevel) {
        scope.launch { state.animateTo(level, state.focusOfButtons()) }
    }
    val colors = IconButtonDefaults.iconButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = Color.Transparent,
    )
    IconButton({ zoomTo(state.previousLevel()) }, enabled = state.canZoomOut, colors = colors, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.ZoomOut), stringResource(R.string.calendar_zoom_out))
    }
    IconButton({ zoomTo(state.nextLevel()) }, enabled = state.canZoomIn, colors = colors, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.ZoomIn), stringResource(R.string.calendar_zoom_in))
    }
}

/** A button with an optional [number] on a badge. */
@Composable
private fun ToolbarButton(
    name: String,
    description: String,
    @DrawableRes icon: Int,
    hasName: Boolean,
    colors: ButtonColors,
    onClick: () -> Unit,
    number: Int = 0,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.medium,
        colors = colors,
        elevation = null,
        contentPadding = ButtonPadding,
    ) {
        val badge = @Composable {
            if (number > 0) {
                Badge(
                    modifier = Modifier.clearAndSetSemantics {},
                    containerColor = MaterialTheme.colorScheme.onPrimary,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) { Text(number.toString()) }
            }
        }
        if (hasName) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(IconSize))
            Text(name, Modifier.padding(horizontal = IconGap), maxLines = 1)
            badge()
        } else {
            BadgedBox({ badge() }) { Icon(painterResource(icon), contentDescription = null, Modifier.size(IconSize)) }
        }
    }
}
