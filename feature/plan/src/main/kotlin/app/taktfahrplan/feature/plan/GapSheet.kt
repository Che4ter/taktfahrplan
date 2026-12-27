package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.rememberClosableSheet
import app.taktfahrplan.core.ui.timeRangeText

/** What fits a gap. Any choice for a session closes the sheet. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
@Composable
internal fun GapSheet(
    gap: PlanRow.Gap,
    colorMode: ColorMode,
    onSetPick: (Session, PickState?) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onClosed: () -> Unit,
) {
    val sheet = rememberClosableSheet()
    ModalBottomSheet(onClosed, sheetState = sheet.state, containerColor = MaterialTheme.colorScheme.surface) {
        GapSheetContent(
            gap = gap,
            colorMode = colorMode,
            onSetPick = { session, pick ->
                sheet.close {
                    onClosed()
                    onSetPick(session, pick)
                }
            },
            onTurnDown = { session ->
                sheet.close {
                    onClosed()
                    onTurnDown(session)
                }
            },
            onGestureKnown = onGestureKnown,
            onOpenSession = { id ->
                onClosed()
                onOpenSession(id)
            },
        )
    }
}

@Composable
internal fun GapSheetContent(
    gap: PlanRow.Gap,
    colorMode: ColorMode,
    onSetPick: (Session, PickState?) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    onOpenSession: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = "heading", contentType = "heading") {
            Text(
                text = stringResource(R.string.plan_free, timeRangeText(gap.from, gap.until)),
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(gap.events, key = { it.session.id.value }, contentType = { "event" }) { event ->
            EventRow(
                event = event,
                colorMode = colorMode,
                timeText = timeRangeText(event.session.start, event.session.end),
                onClick = dropUnlessResumed { onOpenSession(event.session.id) },
                onPick = { onSetPick(event.session, PickState.Going) },
                onSetPick = { onSetPick(event.session, it) },
                onSetTurnedDown = { onTurnDown(event.session) },
                onGestureKnown = onGestureKnown,
            )
        }
    }
}
