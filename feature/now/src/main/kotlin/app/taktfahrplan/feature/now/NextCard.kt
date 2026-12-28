package app.taktfahrplan.feature.now

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.WayButton
import app.taktfahrplan.core.ui.WithDepartureBadge
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.hasButton
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.titleText
import app.taktfahrplan.core.ui.weekdayText
import kotlin.time.Duration
import app.taktfahrplan.core.ui.R as UiR

/** The top of the screen: what to leave for, or what else there is to know about the plan and the congress. */
@Composable
internal fun NextUpSection(
    state: NowUiState.Content,
    onOpenSession: (SessionId) -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenShortlist: (CongressDay) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val later = state.later?.let {
            stringResource(R.string.planned_later, it.title, weekdayText(it.start), formatTime(it.start))
        }
        if (state.next != null) {
            NextCard(state.next, onClick = { state.next.id?.let(onOpenSession) ?: onOpenPlan() })
        }
        when (state.phase) {
            Phase.Before -> Message(
                text = stringResource(R.string.congress_before, dayText(CongressDay.Day1.start)),
                detail = later,
                button = stringResource(R.string.to_schedule),
                onClick = onOpenSchedule,
            )
            Phase.During -> if (state.next == null) {
                val maybes = state.maybes
                val nextMaybe = maybes?.let { stringResource(R.string.next_maybe, it.title, formatTime(it.start)) }
                Message(
                    text = if (maybes == null) stringResource(R.string.nothing_left) else stringResource(R.string.only_maybes, maybes.count),
                    detail = listOfNotNull(nextMaybe, later).joinToString("\n").ifEmpty { null },
                    button = stringResource(if (state.dayToSort == null) R.string.to_plan else R.string.to_shortlist),
                    onClick = { state.dayToSort?.let(onOpenShortlist) ?: onOpenPlan() },
                )
            }
            Phase.After -> Message(stringResource(R.string.congress_after))
        }
    }
}

@Composable
private fun NextCard(next: NextEvent, onClick: () -> Unit) {
    val colors = TaktfahrplanTheme.colors
    Surface(
        onClick = dropUnlessResumed(block = onClick),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.medium,
        color = colors.plan,
        contentColor = colors.onPlan,
    ) {
        WithDepartureBadge(next.departure, next.isWalkEstimate, small = false, Modifier.padding(16.dp)) { NextTexts(next, it) }
    }
}

@Composable
private fun NextTexts(next: NextEvent, modifier: Modifier = Modifier) {
    val variant = TaktfahrplanTheme.colors.onPlanVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(titleText(next.title, next.languages), style = MaterialTheme.typography.titleMedium)
        if (next.speakers != null) {
            Text(next.speakers, color = variant, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
        }
        val place = if (next.id == null && next.room == null) {
            stringResource(UiR.string.own_entry)
        } else {
            placeText(next.room, next.locationText)
        }
        val timeAndPlace = stringResource(R.string.next_time_place, formatTime(next.start), place)
        Text(
            text = timeAndPlace,
            modifier = Modifier.speaksPlace(timeAndPlace),
            style = MaterialTheme.typography.labelMedium,
        )
        next.change?.let { changeText(it) }?.let { Text(it, Modifier.speaksPlace(it), style = MaterialTheme.typography.labelMedium) }
        if (next.walk != null) {
            val spoken = wayText(next.walk, next.isWalkEstimate, isSpoken = true)
            Text(
                text = wayText(next.walk, next.isWalkEstimate, isSpoken = false),
                modifier = Modifier.semantics { contentDescription = spoken },
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (next.overlapping.isNotEmpty()) {
            Text(overlapText(next.overlapping), color = variant, style = MaterialTheme.typography.bodySmall)
        }
        if (next.media.hasButton || next.way != null) {
            val plan = TaktfahrplanTheme.colors
            val colors = ButtonDefaults.buttonColors(containerColor = plan.onPlan, contentColor = plan.plan)
            FlowRow(
                modifier = Modifier.padding(top = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                WayButton(next.way, title = next.title, colors = colors)
                MediaButton(next.media, title = next.title, colors = colors)
            }
        }
    }
}

@Composable
private fun wayText(walk: Duration, isEstimate: Boolean, isSpoken: Boolean): String = if (walk == Duration.ZERO) {
    stringResource(if (isEstimate) R.string.next_here_assumed else R.string.next_here)
} else {
    stringResource(R.string.next_walk, walkText(walk, isEstimate, isSpoken))
}

@Composable
private fun overlapText(titles: List<String>): String {
    val others = titles.size - 1
    return if (others == 0) {
        stringResource(R.string.next_overlap, titles.first())
    } else {
        pluralStringResource(R.plurals.next_overlaps, others, others, titles.first())
    }
}

/** A sentence, with a way to go on if there is a [button]. */
@Composable
private fun Message(text: String, detail: String? = null, button: String? = null, onClick: () -> Unit = {}) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.titleSmall)
            if (detail != null) {
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (button != null) {
                FilledTonalButton(
                    onClick = dropUnlessResumed(block = onClick),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                ) { Text(button) }
            }
        }
    }
}
