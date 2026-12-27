package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.ContentSheet
import app.taktfahrplan.core.ui.openFromSheet
import app.taktfahrplan.core.ui.SheetTitle
import app.taktfahrplan.core.ui.rememberClosableSheet
import app.taktfahrplan.core.ui.timeRangeText

/** What fits a gap. Any choice for a session closes the sheet, but back from an event on top of it returns here. */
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
    val openSession = openFromSheet(onClosed, onOpenSession)
    ContentSheet(sheet, onClosed) {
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
            onOpenSession = openSession,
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
            SheetTitle(
                text = stringResource(R.string.plan_free, timeRangeText(gap.from, gap.until)),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            )
        }
        items(gap.events, key = { it.session.id.value }, contentType = { "event" }) { event ->
            EventRow(
                event = event,
                colorMode = colorMode,
                timeText = timeRangeText(event.session.start, event.session.end),
                onClick = dropUnlessResumed { onOpenSession(event.session.id) },
                onSetPick = { onSetPick(event.session, it) },
                onTurnDown = { onTurnDown(event.session) },
                onGestureKnown = onGestureKnown,
            )
        }
    }
}
