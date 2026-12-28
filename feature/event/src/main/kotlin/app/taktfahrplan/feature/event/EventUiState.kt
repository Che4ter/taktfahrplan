package app.taktfahrplan.feature.event

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanOverlaps
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.UnseenChange

/** What [EventScreen] shows. */
internal sealed interface EventUiState {
    data object Loading : EventUiState

    /** Neither the schedule nor the plan knows the session. */
    data object NotFound : EventUiState

    /** The session is unknown, because no schedule could be loaded yet. */
    data class NotLoaded(val error: SyncError, val retrying: Boolean) : EventUiState

    data class Content(
        val session: Session,
        val room: Room?,
        /** The texts if the app is in German. */
        val germanTexts: EventTexts,
        /** The texts if the app is in any other language. */
        val englishTexts: EventTexts,
        /** `null` if the session is not in the plan. */
        val pick: PickState?,
        /** How to watch the session from elsewhere. */
        val media: MediaState,
        /** What the visitor does not know yet about this part of their plan. */
        val change: UnseenChange?,
        val colorMode: ColorMode,
        /** What else the visitor has planned for that time. */
        val overlaps: PlanOverlaps,
        /** When the session runs again, ordered by start. */
        val repeats: List<Session>,
        val lastChange: PickChange?,
        /** Whether the visitor has seen the session, or `null` as long as there is nothing to mark. */
        val isWatched: Boolean? = null,
    ) : EventUiState
}
