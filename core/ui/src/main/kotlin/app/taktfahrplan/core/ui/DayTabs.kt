package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanColors
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay

/**
 * The days of the congress. The selected one is a filled tile, as rows and chips are. With [hits] each day also says how
 * many results a search has on it. The [marked] days have a dot, because something is planned on them.
 */
@Composable
public fun DayTabs(
    selected: CongressDay,
    onSelect: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
    hits: Map<CongressDay, Int>? = null,
    marked: Set<CongressDay> = emptySet(),
) {
    SecondaryTabRow(
        selectedTabIndex = selected.ordinal,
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

@Composable
private fun DayTab(day: CongressDay, hits: Int?, isSelected: Boolean, isMarked: Boolean, onClick: () -> Unit) {
    val date = dayText(day.start)
    val hitsText = hits?.let { pluralStringResource(R.plurals.day_hits, it, it) }
    val described = if (hitsText == null) date else stringResource(R.string.day_with_hits, date, hitsText)
    val description = if (isMarked) stringResource(R.string.day_with_plan, described) else described
    val scheme = MaterialTheme.colorScheme
    Tab(
        selected = isSelected,
        onClick = onClick,
        modifier = Modifier
            .padding(1.5f.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (isSelected) scheme.primary else scheme.surfaceContainer)
            .then(if (isMarked) Modifier.dot(TaktfahrplanTheme.colors) else Modifier)
            .semantics { contentDescription = description },
        selectedContentColor = scheme.onPrimary,
        unselectedContentColor = scheme.onSurface,
    ) {
        Column(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 4.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val weekday = weekdayText(day.start)
            if (hitsText == null) {
                ShrinkingText(weekday)
                Text(dayOfMonth(day.start), style = MaterialTheme.typography.titleMedium)
            } else {
                ShrinkingText("$weekday ${dayOfMonth(day.start)}")
                ShrinkingText(hitsText)
            }
        }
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
private fun ShrinkingText(text: String) {
    val style = MaterialTheme.typography.labelSmall
    Text(
        text = text,
        style = style,
        // If even the smallest size is too large, the number of hits is left of them.
        textAlign = TextAlign.Center,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize),
    )
}
