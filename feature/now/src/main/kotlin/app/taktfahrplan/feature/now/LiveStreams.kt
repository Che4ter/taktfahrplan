package app.taktfahrplan.feature.now

import androidx.compose.foundation.BorderStroke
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
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.stateOf
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.titleText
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
    /** Whether the visitor is not sure yet. */
    val isMaybe: Boolean = false,
    val languages: List<String> = emptyList(),
)

/** The planned sessions that are streamed at [now], ordered by start. */
internal fun liveStreamsOf(outlook: Outlook, media: Media, now: Instant): List<LiveStream> =
    outlook.sessions
        .filter { it.start <= now && now < it.end }
        .filter { outlook.plan.picks[it.id]?.state.let { state -> state == PickState.Going || state == PickState.Maybe } }
        .sortedBy { it.start }
        .mapNotNull { session ->
            val live = media.stateOf(session, now) as? MediaState.Live
            live?.let {
                val isMaybe = outlook.plan.picks[session.id]?.state == PickState.Maybe
                LiveStream(session.id, session.title, outlook.rooms[session.roomId], session.end, it, isMaybe, session.languages)
            }
        }

/** Offers the [streams], the one of the next event in its card. */
internal fun NowUiState.Content.withStreams(streams: List<LiveStream>): NowUiState.Content = copy(
    next = next?.copy(stream = streams.find { it.id == next.id }?.media),
    streams = streams.filter { it.id != next?.id },
)

/** A planned session that is on, with the way to its stream. In the colour of the plan, or only an outline for a maybe. */
@Composable
internal fun LiveStreamCard(stream: LiveStream, onOpenSession: (SessionId) -> Unit, modifier: Modifier = Modifier) {
    val colors = TaktfahrplanTheme.colors
    val scheme = MaterialTheme.colorScheme
    val variant = if (stream.isMaybe) scheme.onSurfaceVariant else colors.onPlanVariant
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (stream.isMaybe) scheme.surface else colors.plan,
        contentColor = if (stream.isMaybe) scheme.onSurface else colors.onPlan,
        border = if (stream.isMaybe) BorderStroke(2.dp, colors.planOutline) else null,
    ) {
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
                Text(titleText(stream.title, stream.languages), style = MaterialTheme.typography.titleSmall)
                val placeAndEnd = placeText(stream.room, locationText = null) + " · " + untilText(stream.end)
                Text(placeAndEnd, Modifier.speaksPlace(placeAndEnd), color = variant, style = MaterialTheme.typography.bodySmall)
            }
            MediaButton(
                state = stream.media,
                modifier = Modifier.padding(horizontal = 16.dp),
                title = stream.title,
                colors = if (stream.isMaybe) {
                    ButtonDefaults.filledTonalButtonColors()
                } else {
                    ButtonDefaults.buttonColors(containerColor = colors.onPlan, contentColor = colors.plan)
                },
            )
        }
    }
}
