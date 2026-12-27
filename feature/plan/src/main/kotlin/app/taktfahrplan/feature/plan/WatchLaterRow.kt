package app.taktfahrplan.feature.plan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.mediaText
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.R as UiR

/** A session to watch later, with its recording as soon as that is there. */
@Composable
internal fun WatchLaterRow(
    item: WatchLaterEvent,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (Session, PickState?) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = item.event.session
    val outlook = mediaText(item.media)
    Surface(modifier, MaterialTheme.shapes.small, MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            EventRow(
                event = item.event,
                colorMode = colorMode,
                timeText = stringResource(
                    UiR.string.weekday_time, weekdayText(session.start), timeRangeText(session.start, session.end),
                ),
                onClick = dropUnlessResumed { onOpenSession(session.id) },
                onSetPick = { onSetPick(session, it) },
                onTurnDown = { onTurnDown(session) },
                onGestureKnown = onGestureKnown,
                outlinesPick = false,
                lead = outlook?.let {
                    { Text(it, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall) }
                },
            )
            MediaButton(
                state = item.media,
                // In line with the texts of the row.
                modifier = Modifier.padding(start = 68.dp, end = 12.dp, bottom = 12.dp),
                title = session.title,
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
    }
}
