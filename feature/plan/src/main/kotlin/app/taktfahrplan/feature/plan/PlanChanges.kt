package app.taktfahrplan.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.titleText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.R as UiR

/** What the schedule changed about the plan, until the visitor says that they have read it. */
@Composable
internal fun PlanChanges(
    events: List<PlannedEvent>,
    onOpenSession: (SessionId) -> Unit,
    onSeen: (List<UnseenChange>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(
                text = pluralStringResource(R.plurals.plan_changes, events.size, events.size),
                modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            events.forEach { ChangedEvent(it, onClick = dropUnlessResumed { onOpenSession(it.session.id) }) }
            FilledTonalButton(
                onClick = { onSeen(events.mapNotNull { it.change }) },
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp).heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.plan_changes_seen)) }
        }
    }
}

@Composable
private fun ChangedEvent(event: PlannedEvent, onClick: () -> Unit) {
    val session = event.session
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(UiR.string.session_open), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // The one that the visitor knows. A line below has the new one.
        Text(titleText(event.change?.oldTitle ?: session.title, session.languages), style = MaterialTheme.typography.titleSmall)
        val time = timeRangeText(session.start, session.end)
        val now = listOf(
            stringResource(UiR.string.weekday_time, weekdayText(session.start), time),
            placeText(event.room, session.locationText),
        ).joinToString(" · ")
        Text(now, Modifier.speaksPlace(now), style = MaterialTheme.typography.bodySmall)
        val change = event.change ?: return@Column
        if (change.change is PlanChange.Cancelled) News(stringResource(UiR.string.session_cancelled), MaterialTheme.colorScheme.error)
        if (change.change !is PlanChange.Renamed) changeText(change)?.let { News(it) }
        if (change.oldTitle != null) News(stringResource(R.string.plan_change_renamed, session.title))
        if (change.isEnteredAgain) News(stringResource(R.string.plan_change_entered_again))
    }
}

@Composable
private fun News(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text = text,
        modifier = Modifier.speaksPlace(text),
        color = color,
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.bodySmall,
    )
}
