package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.SessionRow
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.feature.schedule.R
import app.taktfahrplan.feature.schedule.ScheduleRow
import app.taktfahrplan.feature.schedule.rowState
import kotlinx.coroutines.launch

/** What a folded hall offers within one hour. Any choice for a session closes the sheet, which would cover the way to undo it. */
@OptIn(ExperimentalMaterial3Api::class) // reason: bottom sheets have no stable API yet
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
    val sheet = rememberBottomSheetState(SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    val leaveWith = { action: () -> Unit ->
        scope.launch {
            sheet.hide()
            onDismiss()
            action()
        }
        Unit
    }
    ModalBottomSheet(onDismiss, sheetState = sheet, shape = MaterialTheme.shapes.large) {
        HourSheetContent(
            hour = hour,
            colorMode = colorMode,
            onOpenSession = { leaveWith { onOpenSession(it) } },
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
                onGestureKnown = onGestureKnown,
            )
        }
        item(key = "title") {
            Title(stringResource(R.string.calendar_hour_title, groupName(hour.group), formatTime(hour.start)), MaterialTheme.typography.titleLarge)
        }
        sessions(hour.starting)
        if (hour.running.isNotEmpty()) {
            item(key = "running") { Title(stringResource(R.string.calendar_already_running), MaterialTheme.typography.titleMedium) }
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

@Composable
private fun Title(text: String, style: TextStyle) {
    Text(text, Modifier.padding(horizontal = 4.dp, vertical = 8.dp).semantics { heading() }, style = style)
}
