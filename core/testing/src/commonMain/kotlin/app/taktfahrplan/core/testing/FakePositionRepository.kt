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

/** Keeps the position in memory until [expire]. Congress Navi is not there, unless a test says so with [navi]. */
public class FakePositionRepository(private val clock: Clock = FakeClock()) : PositionRepository {
    private val _position = MutableStateFlow<Position?>(null)
    private val _lastSetAt = MutableStateFlow<Instant?>(null)
    private val _lastMeasuredAt = MutableStateFlow<Instant?>(null)
    private val _walkingSpeed = MutableStateFlow<Double?>(null)
    private val _recentRooms = MutableStateFlow(emptyList<RoomId>())

    /** Lets every change fail with a [StorageException]. */
    public var failing: Boolean = false

    override val position: Flow<Position?> = _position.asStateFlow()

    override val lastSetAt: Flow<Instant?> = _lastSetAt.asStateFlow()

    override val lastMeasuredAt: Flow<Instant?> = _lastMeasuredAt.asStateFlow()

    override val walkingSpeed: Flow<Double?> = _walkingSpeed.asStateFlow()

    /** What Congress Navi says about the position when it is asked the next time. */
    public var navi: Position? = null

    /** What Congress Navi says about the pace, together with [navi]. */
    public var naviSpeed: Double? = null

    /** Runs each time that Congress Navi is asked, before it answers. */
    public var onRefresh: suspend () -> Unit = {}

    override val recentRooms: Flow<List<RoomId>> = _recentRooms.asStateFlow()

    /** Makes the position too old to count. */
    public fun expire() {
        _position.value = null
    }

    override suspend fun refresh() {
        onRefresh()
        val answer = navi ?: return
        _lastMeasuredAt.value = clock.now()
        _walkingSpeed.value = naviSpeed
        _position.value = answer
    }

    override suspend fun setRoom(id: RoomId) {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
        _lastSetAt.value = clock.now()
        _position.value = Position(id, PositionSource.Manual, precisionMeters = null)
        _recentRooms.update { rooms -> (listOf(id) + (rooms - id)).take(RECENT_ROOMS) }
    }
}
