package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.CongressDay
import kotlin.time.toJavaInstant

/** The days of the congress. The selected one is a filled tile. */
@Composable
public fun DayTabs(selected: CongressDay, onSelect: (CongressDay) -> Unit, modifier: Modifier = Modifier) {
    SecondaryTabRow(
        selectedTabIndex = selected.ordinal,
        modifier = modifier.padding(horizontal = 10.dp),
        containerColor = Color.Transparent,
        indicator = {},
        divider = {},
    ) {
        CongressDay.entries.forEach { day -> DayTab(day, isSelected = day == selected, onClick = { onSelect(day) }) }
    }
}

@Composable
private fun DayTab(day: CongressDay, isSelected: Boolean, onClick: () -> Unit) {
    val description = dayText(day.start)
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
            Text(weekdayText(day.start), style = MaterialTheme.typography.labelSmall)
            Text(
                text = day.start.toJavaInstant().atZone(berlin).dayOfMonth.toString(),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
