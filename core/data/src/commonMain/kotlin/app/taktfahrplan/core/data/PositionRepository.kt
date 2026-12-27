package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.RoomId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** How long a position counts at most. */
internal val positionCountsFor: Duration = 3.hours

/** How long a position from Congress Navi counts at most. It knows no better place than the last one it had open. */
internal val naviPositionCountsFor: Duration = 15.minutes

/** Where the visitor is. It stays on this device, and only the last place is kept. */
public interface PositionRepository {
    /**
     * The last known position, or `null` if there is none that still counts: three hours after the visitor chose a room, or
     * on another day of the congress, they are probably elsewhere. What Congress Navi says goes before a room that was
     * chosen earlier, as long as it counts itself. It never fails.
     */
    public val position: Flow<Position?>

    /** When the visitor last chose a room, whether or not it still counts, or `null` if they never did. */
    public val lastSetAt: Flow<Instant?>

    /** From when the last [position] of Congress Navi was, whether or not it still counts. The place itself is not kept. */
    public val lastMeasuredAt: Flow<Instant?>

    /** How fast the visitor walks in metres per second, as long as what Congress Navi said last counts, else `null`. */
    public val walkingSpeed: Flow<Double?>

    /** The few rooms the visitor chose last, the latest one first, whether or not [position] still counts. */
    public val recentRooms: Flow<List<RoomId>>

    /**
     * Asks Congress Navi again, for when the app comes to the foreground or a reminder is due. It never fails: without
     * the other app or an answer from it, only the room that the visitor chose counts.
     */
    public suspend fun refresh()

    /**
     * Stores that the visitor says to be in this room now.
     *
     * @throws StorageException if it cannot be stored
     */
    public suspend fun setRoom(id: RoomId)
}
