package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.congressDayOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.IOException
import kotlin.time.Instant

private const val RECENT_ROOMS = 4
private const val SEPARATOR = "\n"

private val room = stringPreferencesKey("room")
private val source = stringPreferencesKey("source")
private val precision = doublePreferencesKey("precision_meters")
private val since = longPreferencesKey("since")
private val recent = stringPreferencesKey("recent_rooms")

/** Keeps the position in a preferences file of its own, which a transfer to a new phone leaves out. */
internal class LocalPositionRepository(
    private val store: DataStore<Preferences>,
    private val clock: ScreenClock,
) : PositionRepository {
    private val stored: Flow<Preferences> = store.data.retryStorage(emptyPreferences())

    override val position: Flow<Position?> =
        combine(stored, clock.everyMinute()) { preferences, _ -> preferences.toPosition(clock.now()) }.distinctUntilChanged()

    override val lastSetAt: Flow<Instant?> =
        stored.map { it[since]?.let(Instant::fromEpochMilliseconds) }.distinctUntilChanged()

    override val recentRooms: Flow<List<RoomId>> = stored.map { it.recentRooms() }.distinctUntilChanged()

    override suspend fun update(measured: Position): Unit = edit { it.set(measured, clock.now()) }

    override suspend fun setRoom(id: RoomId): Unit = edit {
        it.set(Position(id, PositionSource.Manual, precisionMeters = null), clock.now())
        val rooms = listOf(id) + (it.recentRooms() - id)
        it[recent] = rooms.take(RECENT_ROOMS).joinToString(SEPARATOR) { room -> room.value }
    }

    private suspend fun edit(transform: (MutablePreferences) -> Unit) {
        try {
            store.edit(transform)
        } catch (e: IOException) {
            throw StorageException(e)
        }
    }
}

private fun Preferences.toPosition(now: Instant): Position? {
    val since = Instant.fromEpochMilliseconds(this[since] ?: return null)
    val counts = (now - since).absoluteValue < positionCountsFor && congressDayOf(since) == congressDayOf(now)
    if (!counts) return null
    return Position(
        roomId = this[room]?.let(::RoomId),
        source = PositionSource.entries.find { it.name == this[source] } ?: return null,
        precisionMeters = this[precision],
    )
}

private fun Preferences.recentRooms(): List<RoomId> = this[recent]?.split(SEPARATOR).orEmpty().map(::RoomId)

private fun MutablePreferences.set(position: Position, now: Instant) {
    setOrRemove(room, position.roomId?.value)
    setOrRemove(precision, position.precisionMeters)
    this[source] = position.source.name
    this[since] = now.toEpochMilliseconds()
}

private fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
    if (value == null) remove(key) else this[key] = value
}
