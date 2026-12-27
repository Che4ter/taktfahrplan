package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.end
import app.taktfahrplan.core.model.nearestCongressDay
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.pickName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.share.ShareTextSheet
import app.taktfahrplan.core.ui.share.linkToShare
import app.taktfahrplan.core.ui.share.shortened
import app.taktfahrplan.core.ui.share.withCongressZone
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

/**
 * Shares everything that the visitor has marked on [day], and asks first whether their own entries go along. Without any
 * event it is not there.
 *
 * @param now what is over by then is left out. `null` on any other day than today, which is shared as a whole
 * @param watchLater can have events of other days, which are left out
 */
@Composable
internal fun ShareDayButton(day: CongressDay, now: Instant?, rows: List<PlanRow>, watchLater: List<WatchLaterEvent>) {
    val planned = remember(day, now, rows, watchLater) {
        (rows.planned() + watchLater.asEntries().filter { nearestCongressDay(it.item.start) == day })
            .filter { now == null || it.item.end > now }
            .sortedBy { it.item.start }
    }
    if (planned.none { it.item is PlanItem.Picked }) return
    val hasOwn = planned.any { it.item is PlanItem.Own }
    var isAsking by rememberSaveable(day) { mutableStateOf(false) }
    var sharesOwn by remember { mutableStateOf<Boolean?>(null) }

    IconButton(
        onClick = { if (hasOwn) isAsking = true else sharesOwn = false },
        shapes = MorphingShapes.iconButton(),
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Icon(painterResource(TaktfahrplanIcons.Share), stringResource(R.string.plan_share_day))
    }
    if (isAsking && hasOwn) {
        ShareOwnDialog(
            onShare = {
                isAsking = false
                sharesOwn = it
            },
            onDismiss = { isAsking = false },
        )
    }
    sharesOwn?.let { withOwn ->
        val title = withCongressZone(stringResource(R.string.plan_share_title, dayText(day.start)), day.start)
        val entries = planned.filter { withOwn || it.item is PlanItem.Picked }.map { entryText(it, day) }
        ShareTextSheet(title, (listOf(title) + entries).joinToString("\n\n"), onOpened = { sharesOwn = null })
    }
}

/** Everything on the timeline that is not cancelled. Own entries are among it. */
private fun List<PlanRow>.planned(): List<PlanEntry> = flatMap { row ->
    when (row) {
        is PlanRow.Entry -> listOf(row.entry)
        is PlanRow.Conflict -> row.entries
        is PlanRow.Walk, is PlanRow.Gap, is PlanRow.Now -> emptyList()
    }
}.filter { entry ->
    when (val item = entry.item) {
        is PlanItem.Picked -> !item.session.cancelled
        is PlanItem.Own -> true
    }
}

/** Without those that are only here because they have a recording. They are on the timeline if they are planned. */
private fun List<WatchLaterEvent>.asEntries(): List<PlanEntry> = map { it.event }
    .filter { it.pick == PickState.WatchLater && !it.session.cancelled }
    .map { PlanEntry(PlanItem.Picked(it.session, PickState.WatchLater), it.room, isOver = false, departure = null) }

/**
 * Time, title, place and link below each other, and beside the time how sure it is. After midnight the weekday is
 * another one than that of the [day].
 */
@Composable
private fun entryText(entry: PlanEntry, day: CongressDay): String {
    val range = timeRangeText(entry.item.start, entry.item.end)
    val weekday = weekdayText(entry.item.start)
    val time = if (weekday == weekdayText(day.start)) range else stringResource(UiR.string.weekday_time, weekday, range)
    val state = (entry.item as? PlanItem.Picked)?.let { stringResource(pickName(it.state)) }
    val place = when (val item = entry.item) {
        is PlanItem.Picked -> placeText(entry.room, item.session.locationText)
        is PlanItem.Own -> entry.room?.let { placeText(it, locationText = null) }
    }
    return listOfNotNull(
        listOfNotNull(time, state).joinToString(" · "),
        entry.item.title.shortened(),
        place?.shortened(),
        (entry.item as? PlanItem.Picked)?.let { linkToShare(it.session.hubUrl) },
    ).joinToString("\n")
}

/** The entries of the visitor can be private, so they only go along if they are ticked. */
@Composable
private fun ShareOwnDialog(onShare: (withOwn: Boolean) -> Unit, onDismiss: () -> Unit) {
    var withOwn by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onShare(withOwn) }) { Text(stringResource(UiR.string.share)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.own_cancel)) } },
        title = { Text(stringResource(R.string.plan_share_day)) },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(withOwn, role = Role.Checkbox, onValueChange = { withOwn = it }),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(withOwn, onCheckedChange = null)
                Text(stringResource(R.string.plan_share_own))
            }
        },
    )
}
