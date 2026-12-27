package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.RoomId
import kotlinx.coroutines.flow.Flow

/** Where the visitor is. It stays on this device, and only the last place is kept. */
public interface PositionRepository {
    /**
     * The last known position, or `null` if there is none that still counts: after three hours, or on another day of the
     * congress, the visitor is probably elsewhere. It never fails.
     */
    public val position: Flow<Position?>

    /** The few rooms the visitor chose last, the latest one first, whether or not [position] still counts. */
    public val recentRooms: Flow<List<RoomId>>

    /**
     * Stores a position that was measured just now.
     *
     * @throws StorageException if it cannot be stored
     */
    public suspend fun update(measured: Position)

    /**
     * Stores that the visitor says to be in this room now.
     *
     * @throws StorageException if it cannot be stored
     */
    public suspend fun setRoom(id: RoomId)
}
