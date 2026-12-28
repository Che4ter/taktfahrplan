package app.taktfahrplan.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.WatchedButton
import app.taktfahrplan.core.ui.hasButton
import app.taktfahrplan.core.ui.mediaText
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.R as UiR

/** A session to watch later, with its recording as soon as that is there. It steps back once it is watched. */
@Composable
internal fun WatchLaterRow(
    item: WatchLaterEvent,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onSetPick: (Session, PickState?) -> Unit,
    onSetWatched: (SessionId, Boolean) -> Unit,
    onTurnDown: (Session) -> Unit,
    onGestureKnown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = item.event.session
    val outlook = mediaText(item.media)
    val color = MaterialTheme.colorScheme.run { if (item.isWatched) surface else surfaceContainer }
    Surface(modifier, MaterialTheme.shapes.small, color) {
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
                isDone = item.isWatched,
                lead = outlook?.let {
                    { Text(it, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall) }
                },
            )
            if (item.media.hasButton || item.canBeWatched) {
                FlowRow(
                    // Not in line with the texts, so that both fit beside each other on a small phone too.
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MediaButton(
                        state = item.media,
                        title = session.title,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        isShort = true,
                    )
                    if (item.canBeWatched) {
                        WatchedButton(item.isWatched, { onSetWatched(session.id, it) }, title = session.title)
                    }
                }
            }
        }
    }
}

/** Above what is watched. A tap folds it, because over the days that becomes the longer part. */
@Composable
internal fun WatchedTitle(count: Int, isOpen: Boolean, onSetOpen: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val toggle = { onSetOpen(!isOpen) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 3.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = toggle)
            .semantics {
                heading()
                if (isOpen) collapse { toggle(); true } else expand { toggle(); true }
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.plan_watched_title, count), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(
            painter = painterResource(TaktfahrplanIcons.ExpandMore),
            contentDescription = null,
            modifier = Modifier.padding(end = 8.dp).rotate(if (isOpen) 180f else 0f),
        )
    }
}
