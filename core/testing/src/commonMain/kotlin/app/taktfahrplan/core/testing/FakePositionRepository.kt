package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.PositionRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.RoomId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Instant

private const val RECENT_ROOMS = 4

/** Keeps the position in memory until [expire]. */
public class FakePositionRepository(private val clock: Clock = FakeClock()) : PositionRepository {
    private val _position = MutableStateFlow<Position?>(null)
    private val _lastSetAt = MutableStateFlow<Instant?>(null)
    private val _recentRooms = MutableStateFlow(emptyList<RoomId>())

    /** Lets every change fail with a [StorageException]. */
    public var failing: Boolean = false

    override val position: Flow<Position?> = _position.asStateFlow()

    override val lastSetAt: Flow<Instant?> = _lastSetAt.asStateFlow()

    override val recentRooms: Flow<List<RoomId>> = _recentRooms.asStateFlow()

    /** Makes the position too old to count. */
    public fun expire() {
        _position.value = null
    }

    override suspend fun update(measured: Position) {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
        _lastSetAt.value = clock.now()
        _position.value = measured
    }

    override suspend fun setRoom(id: RoomId) {
        update(Position(id, PositionSource.Manual, precisionMeters = null))
        _recentRooms.update { rooms -> (listOf(id) + (rooms - id)).take(RECENT_ROOMS) }
    }
}
