package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.model.NaviPosition
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.toPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException
import kotlin.time.Duration
import kotlin.time.Instant

private const val RECENT_ROOMS = 4
private const val SEPARATOR = "\n"

/** One from the future is wrong, and nobody knows how old it is. */
private val countingAges = Duration.ZERO..<naviPositionCountsFor

private val room = stringPreferencesKey("room")
private val since = longPreferencesKey("since")
private val measuredAt = longPreferencesKey("measured_at")
private val recent = stringPreferencesKey("recent_rooms")

/**
 * Keeps the room that the visitor chose in a preferences file of its own, which a transfer to a new phone leaves out. The
 * position of Congress Navi is only in memory.
 *
 * @param rooms those that a position can be next to
 * @param scope has to live as long as the process
 * @param readNavi asks Congress Navi, and returns `null` for every reason not to have an answer
 */
internal class LocalPositionRepository(
    private val store: DataStore<Preferences>,
    private val clock: ScreenClock,
    private val rooms: Flow<Map<RoomId, Room>>,
    private val scope: CoroutineScope,
    private val readNavi: suspend () -> NaviPosition?,
) : PositionRepository {
    private val stored: Flow<Preferences> = store.data.retryStorage(emptyPreferences())

    private val said = MutableStateFlow<NaviPosition?>(null)

    /** What Congress Navi said, as long as it counts. */
    private val measured: Flow<NaviPosition?> =
        combine(said, clock.everyMinute()) { said, _ -> said?.takeIf { clock.now() - it.measuredAt in countingAges } }

    override val position: Flow<Position?> = combine(stored, measured, rooms, clock.everyMinute()) { preferences, measured, rooms, _ ->
        val chosen = preferences.chosenRoom(clock.now())
        val isChosenLater = chosen != null && measured != null && checkNotNull(preferences.instant(since)) > measured.measuredAt
        measured?.takeUnless { isChosenLater }?.toPosition(rooms.values) ?: chosen
    }.distinctUntilChanged()

    override val lastSetAt: Flow<Instant?> = stored.map { it.instant(since) }.distinctUntilChanged()

    override val lastMeasuredAt: Flow<Instant?> = stored.map { it.instant(measuredAt) }.distinctUntilChanged()

    override val walkingSpeed: Flow<Double?> = measured.map { it?.walkingSpeed }.distinctUntilChanged()

    override val recentRooms: Flow<List<RoomId>> = stored.map { it.recentRooms() }.distinctUntilChanged()

    private val askingLock = Mutex()
    private var asking: Job? = null

    override suspend fun refresh() {
        // Nothing can stop a call to another app, so one that hangs must not get more of its kind behind it.
        val job = askingLock.withLock { asking?.takeIf { it.isActive } ?: scope.launch { askNavi() }.also { asking = it } }
        job.join()
    }

    private suspend fun askNavi() {
        // Also without an answer, because the visitor can have taken the place back over there.
        val answer = readNavi()
        said.value = answer
        if (answer == null || position.first()?.source != PositionSource.Navi) return
        try {
            store.edit { it[measuredAt] = answer.measuredAt.toEpochMilliseconds() }
        } catch (_: IOException) {
            // Then reminders forget a little earlier what followed from it.
        }
    }

    override suspend fun setRoom(id: RoomId) {
        try {
            store.edit {
                it[room] = id.value
                it[since] = clock.now().toEpochMilliseconds()
                it[recent] = (listOf(id) + (it.recentRooms() - id)).take(RECENT_ROOMS).joinToString(SEPARATOR) { room -> room.value }
            }
        } catch (e: IOException) {
            throw StorageException(e)
        }
    }
}

private fun Preferences.instant(key: Preferences.Key<Long>): Instant? = this[key]?.let(Instant::fromEpochMilliseconds)

private fun Preferences.chosenRoom(now: Instant): Position? {
    val since = instant(since) ?: return null
    val counts = (now - since).absoluteValue < positionCountsFor && congressDayOf(since) == congressDayOf(now)
    if (!counts) return null
    return Position(RoomId(this[room] ?: return null), PositionSource.Manual, precisionMeters = null)
}

private fun Preferences.recentRooms(): List<RoomId> = this[recent]?.split(SEPARATOR).orEmpty().map(::RoomId)
