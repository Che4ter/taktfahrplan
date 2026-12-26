package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import kotlin.time.Instant

/** What [PlanScreen] shows. */
sealed interface PlanUiState {
    data object Loading : PlanUiState

    data class Content(
        /** The days with something to attend, in order. */
        val days: List<PlanDay>,
        /** What to watch as a recording, ordered by start. */
        val watchLater: List<PlannedEvent>,
        val colorMode: ColorMode,
        val lastChange: PickChange?,
    ) : PlanUiState
}

data class PlanDay(
    /** When the day begins, at 06:00 in Berlin. */
    val start: Instant,
    val isPast: Boolean,
    /** Ordered by start. */
    val events: List<PlannedEvent>,
)

data class PlannedEvent(val session: Session, val room: Room?, val pick: PickState)
