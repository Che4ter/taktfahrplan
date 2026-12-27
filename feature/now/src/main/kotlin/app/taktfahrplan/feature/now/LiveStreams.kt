package app.taktfahrplan.feature.now

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.stateOf
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.untilText
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

/** A session that the visitor wanted to attend, for all who are not in the room. */
internal data class LiveStream(
    val id: SessionId,
    val title: String,
    val room: Room?,
    val end: Instant,
    val media: MediaState.Live,
)

/** The planned sessions that are streamed at [now], ordered by start. */
internal fun liveStreamsOf(schedule: Schedule, plan: Plan, media: Media, now: Instant): List<LiveStream> =
    schedule.sessions
        .filter { it.start <= now && now < it.end }
        .filter { plan.picks[it.id]?.state.let { state -> state == PickState.Going || state == PickState.Maybe } }
        .sortedBy { it.start }
        .mapNotNull { session ->
            val live = media.stateOf(session, now) as? MediaState.Live
            live?.let { LiveStream(session.id, session.title, schedule.rooms[session.roomId], session.end, it) }
        }

/** Offers the [streams], the one of the next event in its card. */
internal fun NowUiState.Content.withStreams(streams: List<LiveStream>): NowUiState.Content = copy(
    next = next?.copy(stream = streams.find { it.id == next.id }?.media),
    streams = streams.filter { it.id != next?.id },
)

/** A planned session that is on, with the way to its stream. */
@Composable
internal fun LiveStreamCard(stream: LiveStream, onOpenSession: (SessionId) -> Unit, modifier: Modifier = Modifier) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(UiR.string.session_open),
                        role = Role.Button,
                        onClick = dropUnlessResumed { onOpenSession(stream.id) },
                    )
                    .heightIn(min = 48.dp)
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(stringResource(R.string.live_in_plan), color = variant, style = MaterialTheme.typography.labelMedium)
                Text(stream.title, style = MaterialTheme.typography.titleSmall)
                val placeAndEnd = placeText(stream.room, locationText = null) + " · " + untilText(stream.end)
                Text(placeAndEnd, Modifier.speaksPlace(placeAndEnd), color = variant, style = MaterialTheme.typography.bodySmall)
            }
            MediaButton(
                state = stream.media,
                modifier = Modifier.padding(horizontal = 16.dp),
                title = stream.title,
                colors = ButtonDefaults.filledTonalButtonColors(),
            )
        }
    }
}
