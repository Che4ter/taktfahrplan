package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.designsystem.TaktfahrplanColors
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay

/**
 * The days of the congress. The selected one is a filled tile, as rows and chips are. With [hits] each day also says how
 * many results a search has on it. The [marked] days have a dot, because something is planned on them. No day is
 * selected while a [CountTab] beside them is.
 */
@Composable
public fun DayTabs(
    selected: CongressDay?,
    onSelect: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
    hits: Map<CongressDay, Int>? = null,
    marked: Set<CongressDay> = emptySet(),
) {
    SecondaryTabRow(
        // Only the indicator needs it, and there is none.
        selectedTabIndex = selected?.ordinal ?: 0,
        modifier = modifier,
        containerColor = Color.Transparent,
        indicator = {},
        divider = {},
    ) {
        CongressDay.entries.forEach { day ->
            DayTab(
                day = day,
                hits = hits?.let { it[day] ?: 0 },
                isSelected = day == selected,
                isMarked = day in marked,
                onClick = { onSelect(day) },
            )
        }
    }
}

/**
 * A tab beside the [DayTabs] for what belongs to no single day, with how much there is behind it. Screen readers say the
 * [description] instead of the [label] and the [count].
 */
@Composable
public fun CountTab(
    label: String,
    @DrawableRes icon: Int,
    count: Int,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TileTab(description, isSelected, isMarked = false, onClick, modifier) { color ->
        ShrinkingText(label, color)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), color, contentDescription = null, Modifier.size(18.dp))
            BasicText(count.toString(), style = MaterialTheme.typography.titleMedium, color = color)
        }
    }
}

/** Where the [DayTabs] are in a pane, so that they do not jump from one screen to the next. */
public object DayTabsDefaults {
    /** In a narrower pane the days and the buttons beside them would be too small for a finger. */
    public val NarrowestSharedRow: Dp = 360.dp

    /** The room for the buttons beside the days. Without buttons it stays free. */
    public val ButtonsWidth: Dp = 150.dp

    /** Around the days and the buttons beside them. */
    public val SharedRowPadding: PaddingValues = PaddingValues(start = 6.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)

    /** Around the days in a row of their own. */
    public val OwnRowPadding: PaddingValues = PaddingValues(start = 6.dp, top = 4.dp, end = 6.dp)
}

@Composable
private fun DayTab(day: CongressDay, hits: Int?, isSelected: Boolean, isMarked: Boolean, onClick: () -> Unit) {
    val date = dayText(day.start)
    val hitsText = hits?.let { pluralStringResource(R.plurals.day_hits, it, it) }
    val described = if (hitsText == null) date else stringResource(R.string.day_with_hits, date, hitsText)
    val description = if (isMarked) stringResource(R.string.day_with_plan, described) else described
    TileTab(description, isSelected, isMarked, onClick) { color ->
        val weekday = weekdayText(day.start)
        if (hitsText == null) {
            ShrinkingText(weekday, color)
            BasicText(dayOfMonth(day.start), style = MaterialTheme.typography.titleMedium, color = color)
        } else {
            ShrinkingText("$weekday ${dayOfMonth(day.start)}", color)
            ShrinkingText(hitsText, color)
        }
    }
}

@Composable
private fun TileTab(
    description: String,
    isSelected: Boolean,
    isMarked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (ColorProducer) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val selection = animateFloatAsState(if (isSelected) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "selection")
    val press = animateFloatAsState(if (isPressed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "press")
    val corners = Corners(MorphingShapes.rest.topStart, MorphingShapes.selected.topStart, MorphingShapes.pressed.topStart)
    val textColor = ColorProducer { lerp(scheme.onSurface, scheme.onPrimary, selection.value.coerceIn(0f, 1f)) }
    Tab(
        selected = isSelected,
        onClick = onClick,
        modifier = modifier
            .padding(1.5f.dp)
            .graphicsLayer {
                shape = RoundedCornerShape(corners.radius(size, this, selection.value, press.value))
                clip = true
            }
            .drawBehind { drawRect(lerp(scheme.surfaceContainer, scheme.primary, selection.value.coerceIn(0f, 1f))) }
            .then(if (isMarked) Modifier.dot(TaktfahrplanTheme.colors) else Modifier)
            .semantics { contentDescription = description },
        // For the ripple alone. If they were different, the tab would compose in every frame of their change.
        selectedContentColor = scheme.onSurface,
        unselectedContentColor = scheme.onSurface,
        interactionSource = interactions,
    ) {
        Column(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 4.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content(textColor) }
    }
}

private class Corners(private val rest: CornerSize, private val selected: CornerSize, private val pressed: CornerSize) {
    fun radius(size: Size, density: Density, selection: Float, press: Float): Float {
        fun CornerSize.px() = toPx(size, density)
        return lerp(lerp(rest.px(), selected.px(), selection), pressed.px(), press).coerceAtLeast(0f)
    }
}

/** In the upper corner, in the colour of the plan. */
private fun Modifier.dot(colors: TaktfahrplanColors): Modifier = drawWithContent {
    drawContent()
    val radius = 3.dp.toPx()
    val center = Offset(size.width - 6.dp.toPx(), 6.dp.toPx())
    drawCircle(colors.plan, radius, center)
    drawCircle(colors.planOutline, radius, center, style = Stroke(1.dp.toPx()))
}

/** A quarter of a narrow pane is little room for large text. */
@Composable
private fun ShrinkingText(text: String, color: ColorProducer) {
    val style = MaterialTheme.typography.labelSmall
    BasicText(
        text = text,
        // If even the smallest size is too large, the number of hits is left of them.
        style = style.copy(textAlign = TextAlign.Center),
        color = color,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize),
    )
}
