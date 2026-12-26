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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.model.CongressDay

/**
 * The days of the congress. The selected one is a filled tile, as rows and chips are. With [hits] each day also says how
 * many results a search has on it.
 */
@Composable
public fun DayTabs(
    selected: CongressDay,
    onSelect: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
    hits: Map<CongressDay, Int>? = null,
) {
    SecondaryTabRow(
        selectedTabIndex = selected.ordinal,
        modifier = modifier.padding(horizontal = 10.dp),
        containerColor = Color.Transparent,
        indicator = {},
        divider = {},
    ) {
        CongressDay.entries.forEach { day ->
            DayTab(day, hits = hits?.let { it[day] ?: 0 }, isSelected = day == selected, onClick = { onSelect(day) })
        }
    }
}

@Composable
private fun DayTab(day: CongressDay, hits: Int?, isSelected: Boolean, onClick: () -> Unit) {
    val date = dayText(day.start)
    val hitsText = hits?.let { pluralStringResource(R.plurals.day_hits, it, it) }
    val description = if (hitsText == null) date else stringResource(R.string.day_with_hits, date, hitsText)
    val scheme = MaterialTheme.colorScheme
    Tab(
        selected = isSelected,
        onClick = onClick,
        modifier = Modifier
            .padding(2.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (isSelected) scheme.primary else scheme.surfaceContainer)
            .semantics { contentDescription = description },
        selectedContentColor = scheme.onPrimary,
        unselectedContentColor = scheme.onSurface,
    ) {
        Column(
            modifier = Modifier.heightIn(min = 48.dp).padding(4.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val weekday = weekdayText(day.start)
            if (hitsText == null) {
                Text(weekday, style = MaterialTheme.typography.labelSmall)
                Text(dayOfMonth(day.start), style = MaterialTheme.typography.titleMedium)
            } else {
                ShrinkingText("$weekday ${dayOfMonth(day.start)}")
                ShrinkingText(hitsText)
            }
        }
    }
}

/** A quarter of a narrow pane is little room for large text. */
@Composable
private fun ShrinkingText(text: String) {
    val style = MaterialTheme.typography.labelSmall
    Text(text, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize))
}
