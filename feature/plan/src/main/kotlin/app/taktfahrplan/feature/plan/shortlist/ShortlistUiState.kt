package app.taktfahrplan.feature.plan.shortlist

import androidx.compose.ui.text.AnnotatedString
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PlanOverlaps
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import kotlin.time.Instant

/** What [ShortlistScreen] shows. */
internal sealed interface ShortlistUiState {
    data object Loading : ShortlistUiState

    /** There has never been a schedule on this device, and loading it failed. */
    data class Offline(val error: SyncError, val retrying: Boolean) : ShortlistUiState

    data class Content(
        val day: CongressDay,
        val topic: Topic,
        /** How many sessions of [topic] are still open. */
        val openCount: Int,
        /** How many sessions of [topic] there are, decided or not. */
        val totalCount: Int,
        /** `null` if no session of [topic] is open, or all of those were [skipped]. */
        val card: ShortlistCard?,
        /** The next topic with open sessions, if [topic] has none. */
        val nextTopic: Topic?,
        val canUndo: Boolean,
        /** The last decision, if it could not be stored. */
        val failure: PickChange.Failed?,
        val colorMode: ColorMode,
        /** Goes up with everything the visitor does here and with every decision that could not be stored. */
        val turn: Int = 0,
        /** The [repeat keys][Session.repeatKey] of the open sessions of [topic] that the visitor skipped in this pass. */
        val skipped: Set<String> = emptySet(),
    ) : ShortlistUiState
}

/** The session to decide about. */
internal data class ShortlistCard(
    val session: Session,
    val room: Room?,
    /** What it is about if the app is in German. */
    val germanText: AnnotatedString?,
    /** What it is about if the app is in any other language. */
    val englishText: AnnotatedString?,
    /** What the visitor has planned for that time. */
    val overlaps: PlanOverlaps,
    /** When it runs again, in order. */
    val repeats: List<Instant>,
)

/** What the visitor does with a card. [Skip] decides nothing, the session stays open and comes again later. */
internal enum class Vote { No, Maybe, Going, Skip }

/** The sessions of one kind or of one track. */
internal sealed interface Topic {
    /** Stays the same across updates of the app, for the saved state. */
    val id: String

    data class OfKind(val kind: SessionKind) : Topic {
        override val id = "kind ${kind.name}"
    }

    data class OfTrack(val track: Track) : Topic {
        override val id = "track ${track.name}"
    }

    companion object {
        val Start: Topic = OfKind(SessionKind.MainStage)
        val all: List<Topic> = SessionKind.entries.map(::OfKind) + Track.entries.map(::OfTrack)
    }
}

internal operator fun Topic.contains(session: Session): Boolean = when (this) {
    is Topic.OfKind -> session.kind == kind
    is Topic.OfTrack -> session.track == track
}
