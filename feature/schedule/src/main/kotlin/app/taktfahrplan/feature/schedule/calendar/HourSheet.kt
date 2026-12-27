package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.ContentSheet
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.SheetTitle
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.openFromSheet
import app.taktfahrplan.core.ui.rememberClosableSheet
import app.taktfahrplan.core.ui.share.rememberSessionSharing
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.feature.schedule.rowState
import app.taktfahrplan.feature.schedule.toShare

/**
 * What a folded hall offers within one hour. Any choice for a session closes the sheet, which would cover the way to undo
 * it, but back from an event on top of it returns here.
 */
@Composable
internal fun HourSheet(
    hour: HourItem,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onGestureKnown: () -> Unit,
    onUnfold: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberClosableSheet(stopsHalfway = true)
    val leaveWith = { action: () -> Unit ->
        sheet.close {
            onDismiss()
            action()
        }
    }
    val openSession = openFromSheet(onDismiss, onOpenSession)
    ContentSheet(sheet, onDismiss) {
        HourSheetContent(
            hour = hour,
            colorMode = colorMode,
            onOpenSession = openSession,
            onSetPick = { id, pick -> leaveWith { onSetPick(id, pick) } },
            onSetTurnedDown = { id, turnedDown -> leaveWith { onSetTurnedDown(id, turnedDown) } },
            onGestureKnown = onGestureKnown,
            onUnfold = { leaveWith(onUnfold) },
        )
    }
}

@Composable
internal fun HourSheetContent(
    hour: HourItem,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (SessionId, PickState?) -> Unit,
    onSetTurnedDown: (SessionId, Boolean) -> Unit,
    onGestureKnown: () -> Unit,
    onUnfold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val share = rememberSessionSharing(colorMode)
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        fun LazyListScope.sessions(rows: List<ScheduleRow>) = items(rows, key = { it.id.value }, contentType = { "session" }) { row ->
            SessionRow(
                state = rowState(row, colorMode, isRunning = true),
                onClick = { onOpenSession(row.id) },
                onPick = { onSetPick(row.id, PickState.Going) },
                onSetPick = { onSetPick(row.id, it) },
                onSetTurnedDown = { onSetTurnedDown(row.id, it) },
                onShare = { share(row.toShare()) },
                way = row.way,
                onGestureKnown = onGestureKnown,
            )
        }
        item(key = "title") {
            SheetTitle(
                text = stringResource(R.string.calendar_hour_title, groupName(hour.group), formatTime(hour.start)),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            )
        }
        sessions(hour.starting)
        if (hour.running.isNotEmpty()) {
            item(key = "running") {
                Text(
                    text = stringResource(R.string.calendar_already_running),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            sessions(hour.running)
        }
        item(key = "unfold") {
            FilledTonalButton(
                onClick = onUnfold,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.calendar_all_rooms)) }
        }
    }
}
