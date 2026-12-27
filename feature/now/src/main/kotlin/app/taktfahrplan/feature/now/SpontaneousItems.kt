package app.taktfahrplan.feature.now

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.data.Place
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.SessionRowState
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import kotlin.time.Instant

internal val ScreenMargin = 12.dp

/** Where the visitor is, or the question. Opens the list of rooms. */
@Composable
internal fun WhereAmI(place: Place?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val variant = MaterialTheme.colorScheme.onSurfaceVariant
            Icon(painterResource(TaktfahrplanIcons.Place), contentDescription = null)
            Column(Modifier.weight(1f)) {
                if (place == null) {
                    Text(stringResource(R.string.room_unknown), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.room_unknown_hint), color = variant, style = MaterialTheme.typography.bodySmall)
                } else {
                    val lead = if (place.isEstimate) R.string.room_assumed else R.string.room_current
                    Text(stringResource(lead), color = variant, style = MaterialTheme.typography.bodySmall)
                    val name = placeText(place.room, locationText = null)
                    Text(name, Modifier.speaksPlace(name), style = MaterialTheme.typography.titleSmall)
                    if (place.room.hall == Hall.Unknown) {
                        Text(stringResource(R.string.room_no_walks), color = variant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Icon(painterResource(TaktfahrplanIcons.ExpandMore), contentDescription = stringResource(R.string.room_change))
        }
    }
}

/** How long the visitor has time, and for what. */
@Composable
internal fun Choices(
    freeTime: FreeTime,
    kinds: Set<SessionKind>,
    onSetFreeTime: (FreeTime) -> Unit,
    onToggleKind: (SessionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SectionTitle(R.string.free_for)
        val spacing = Arrangement.spacedBy(6.dp)
        FlowRow(Modifier.padding(horizontal = ScreenMargin).selectableGroup(), horizontalArrangement = spacing) {
            FreeTime.entries.forEach { choice ->
                Chip(
                    label = stringResource(choice.label),
                    selected = choice == freeTime,
                    onClick = { onSetFreeTime(choice) },
                    modifier = Modifier.semantics { role = Role.RadioButton },
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = ScreenMargin), horizontalArrangement = spacing) {
            SessionKind.entries.forEach { kind ->
                val selected = kind in kinds
                val accent = sessionColors(kind, track = null, ColorMode.Kind).accent
                Chip(stringResource(kindName(kind)), selected, onClick = { onToggleKind(kind) }) {
                    Icon(
                        painter = painterResource(sessionIcon(kind, track = null, ColorMode.Kind)),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
        leadingIcon = icon,
        colors = with(MaterialTheme.colorScheme) {
            FilterChipDefaults.filterChipColors(
                containerColor = surfaceContainer,
                labelColor = onSurface,
                selectedContainerColor = primary,
                selectedLabelColor = onPrimary,
            )
        },
        border = null,
    )
}

@Composable
internal fun SectionTitle(@StringRes title: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(title),
        modifier = modifier.padding(start = ScreenMargin + 4.dp, end = ScreenMargin + 4.dp, top = 16.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
internal fun NowSessionRow(
    row: NowRow,
    now: () -> Instant,
    isRunning: Boolean,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onTurnDown: (SessionId) -> Unit,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SessionRow(
        state = SessionRowState(
            title = row.title,
            speakers = row.speakers,
            timeText = timeRangeText(row.start, row.end),
            placeText = placeText(row.room, row.locationText),
            languages = row.languages,
            kind = row.kind,
            track = row.track,
            colorMode = colorMode,
            pick = row.pick,
            recordingPlanned = row.recordingPlanned,
            repeatHint = null,
            cancelled = false,
            change = row.change,
        ),
        onClick = dropUnlessResumed { onOpenSession(row.id) },
        onPick = { onSetPick(row.id, PickState.Going) },
        modifier = modifier.padding(bottom = 3.dp),
        onSetPick = { onSetPick(row.id, it) },
        onSetTurnedDown = { onTurnDown(row.id) },
        onGestureKnown = onGestureKnown,
        lead = { if (isRunning) LeftLine(row, now) else LeaveLine(row, now) },
    )
}

/** When to leave for a session that starts soon. */
@Composable
private fun LeaveLine(row: NowRow, now: () -> Instant) = Lead(leaveText(row, now()))

/** What is left of a running session, also as a bar. */
@Composable
private fun LeftLine(row: NowRow, now: () -> Instant) {
    Lead(leftText(row, now()))
    LinearProgressIndicator(
        progress = { ((now() - row.start) / (row.end - row.start)).toFloat() },
        // The line above says it in words.
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clearAndSetSemantics {},
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        drawStopIndicator = {},
    )
}

@Composable
private fun Lead(text: String) {
    Text(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun MoreButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
        Icon(painterResource(TaktfahrplanIcons.ExpandMore), contentDescription = null)
        Text(pluralStringResource(R.plurals.show_more, count, count), Modifier.padding(start = 8.dp))
    }
}

/** Says why a list is empty and what to do about it. */
@Composable
internal fun Empty(
    reason: EmptyReason,
    isRunning: Boolean,
    now: () -> Instant,
    onResetKinds: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = when (reason) {
                EmptyReason.Kinds -> stringResource(R.string.empty_kinds)
                EmptyReason.FreeTime -> stringResource(R.string.empty_free_time)
                EmptyReason.Plan -> stringResource(R.string.empty_plan)
                EmptyReason.TooFar -> stringResource(R.string.empty_too_far)
                is EmptyReason.NothingOn -> if (isRunning) stringResource(R.string.empty_running) else nextStartText(reason.next, now())
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (reason == EmptyReason.Kinds) {
            FilledTonalButton(onResetKinds, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.empty_kinds_reset))
            }
        }
    }
}

@Composable
private fun nextStartText(next: Instant?, now: Instant): String = when {
    next == null -> stringResource(R.string.empty_over)
    congressDayOf(next) == congressDayOf(now) -> stringResource(R.string.empty_next_at, formatTime(next))
    else -> stringResource(R.string.empty_next_on, weekdayText(next), formatTime(next))
}
