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
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.share.ShareTextSheet
import app.taktfahrplan.core.ui.share.shortened
import app.taktfahrplan.core.ui.share.withCongressZone
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.R as UiR

/** Shares what the visitor goes to on [day], and asks first whether their own entries go along. Without any event it is not there. */
@Composable
internal fun ShareDayButton(day: CongressDay, rows: List<PlanRow>) {
    val going = remember(rows) { rows.going() }
    if (going.none { it.item is PlanItem.Picked }) return
    val hasOwn = going.any { it.item is PlanItem.Own }
    var isAsking by rememberSaveable(day) { mutableStateOf(false) }
    var sharesOwn by remember { mutableStateOf<Boolean?>(null) }

    IconButton(onClick = { if (hasOwn) isAsking = true else sharesOwn = false }, shapes = MorphingShapes.iconButton()) {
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
        val entries = going.filter { withOwn || it.item is PlanItem.Picked }.map { entryText(it, day) }
        ShareTextSheet(title, (listOf(title) + entries).joinToString("\n\n"), onOpened = { sharesOwn = null })
    }
}

/** What takes the visitor's time for sure: no maybe, nothing cancelled. Own entries are among it. */
private fun List<PlanRow>.going(): List<PlanEntry> = flatMap { row ->
    when (row) {
        is PlanRow.Entry -> listOf(row.entry)
        is PlanRow.Conflict -> row.entries
        is PlanRow.Walk, is PlanRow.Gap, is PlanRow.Now -> emptyList()
    }
}.filter { entry ->
    when (val item = entry.item) {
        is PlanItem.Picked -> item.state == PickState.Going && !item.session.cancelled
        is PlanItem.Own -> true
    }
}

/** Time, title and place below each other. After midnight the weekday is another one than that of the [day]. */
@Composable
private fun entryText(entry: PlanEntry, day: CongressDay): String {
    val time = timeRangeText(entry.item.start, entry.item.end)
    val weekday = weekdayText(entry.item.start)
    val place = when (val item = entry.item) {
        is PlanItem.Picked -> placeText(entry.room, item.session.locationText)
        is PlanItem.Own -> entry.room?.let { placeText(it, locationText = null) }
    }
    return listOfNotNull(
        if (weekday == weekdayText(day.start)) time else stringResource(UiR.string.weekday_time, weekday, time),
        entry.item.title.shortened(),
        place?.shortened(),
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
