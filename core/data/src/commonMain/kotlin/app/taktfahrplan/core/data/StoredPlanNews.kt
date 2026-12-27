package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.SessionEntity
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.oldPlace
import app.taktfahrplan.core.model.planChanges
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.IOException
import kotlin.time.Clock
import kotlin.time.Instant

private val knownKey = stringPreferencesKey("known")

/**
 * Remembers for every session of the plan that has changed what the visitor knows about it. What there is to tell them
 * follows from that and the current schedule, so that several changes become one and a change that is taken back
 * disappears.
 *
 * The file is apart from the databases: the schedule can be loaded again, and the plan is what the visitor entered.
 */
internal class PlanNewsStore(private val store: DataStore<Preferences>, private val clock: Clock) {
    val known: Flow<List<KnownSession>> = store.data.retryStorage(emptyPreferences()).map { it.known() }.distinctUntilChanged()

    /**
     * Has to be called before [new] replaces [old], because afterwards nobody knows any more what was true before. Until
     * then the additional entries say nothing new.
     */
    suspend fun beforeReplace(old: ScheduleRows, new: ScheduleRows, picks: List<PickEntity>) {
        val before = old.sessions.associateBy { it.id }
        val after = new.sessions.associateBy { it.id }
        val roomNames = old.rooms.associate { it.id to it.name }
        val newRoomNames = new.rooms.associate { it.id to it.name }
        edit { known ->
            val byId = known.associateBy { it.id }
            // The plan can also have been unreadable just now, so the others wait for their end.
            val others = known.filter { entry -> !isOver(entry, entry) && picks.none { it.id == entry.id } }
            others + picks.mapNotNull { pick ->
                val current = after[pick.id]?.toKnown(newRoomNames) ?: return@mapNotNull byId[pick.id]
                val previous = before[pick.id]?.toKnown(roomNames) ?: pick.toKnown(current, newRoomNames[current.roomId])
                val remembered = byId[pick.id]
                val wasTakenBack = remembered?.announced != null && remembered.saysTheSameAs(current)
                // A change that the visitor was told about does not just disappear.
                val baseline = if (remembered == null || wasTakenBack) previous else remembered
                baseline.takeUnless { it.saysTheSameAs(current) || isOver(it, current) }
            }
        }
    }

    suspend fun edit(change: (List<KnownSession>) -> List<KnownSession>) {
        try {
            store.edit { preferences ->
                val before = preferences.known()
                val after = change(before)
                if (after != before) preferences[knownKey] = Json.encodeToString(after)
            }
        } catch (e: IOException) {
            throw StorageException(e)
        }
    }

    fun isOver(before: KnownSession, current: KnownSession): Boolean = isOver(before.end, current.end)

    fun isOver(oldEnd: Instant, newEnd: Instant): Boolean = maxOf(oldEnd, newEnd) <= clock.now()
}

private fun Preferences.known(): List<KnownSession> = try {
    this[knownKey]?.let { Json.decodeFromString<List<KnownSession>>(it) }.orEmpty()
} catch (_: SerializationException) {
    emptyList()
}

/** What the visitor knows about a session of the plan. */
@Serializable
internal data class KnownSession(
    val id: String,
    val start: Instant,
    val end: Instant,
    val roomId: String?,
    /** The schedule can forget a room that nothing takes place in any more. */
    val roomName: String?,
    val locationText: String?,
    val cancelled: Boolean,
    /** What [announcement] returned for the state that the visitor was told about, or `null` if they were not. */
    val announced: String? = null,
) {
    /** Tells one new state of a session from another. */
    fun announcement(): String = if (cancelled) "cancelled" else "$start $end ${roomId ?: locationText?.trim()}"

    fun saysTheSameAs(other: KnownSession): Boolean =
        copy(roomName = null, announced = null) == other.copy(roomName = null, announced = null) ||
            cancelled && other.cancelled
}

private fun SessionEntity.toKnown(roomNames: Map<String, String>) =
    KnownSession(id, startTime, endTime, roomId, roomNames[roomId], locationText, cancelled)

private fun Session.toKnown() =
    KnownSession(id.value, start, end, roomId?.value, roomName = null, locationText, cancelled)

/**
 * What the plan remembers, for a schedule that had to be loaded from scratch. It has only the name of the place, and
 * cannot know whether the session was cancelled, so both count as unchanged where they cannot be compared.
 */
private fun PickEntity.toKnown(current: KnownSession, currentRoomName: String?): KnownSession {
    val samePlace = place == (currentRoomName ?: current.locationText)
    return KnownSession(
        id = id,
        start = startTime,
        end = endTime,
        roomId = current.roomId.takeIf { samePlace },
        roomName = null,
        locationText = if (samePlace) current.locationText else place,
        cancelled = current.cancelled,
    )
}

/** Compares what [store] remembers with the schedule and the plan. */
internal class StoredPlanNewsRepository(
    private val store: PlanNewsStore,
    private val scheduleDao: ScheduleDao,
    private val planDao: PlanDao,
    schedule: ScheduleRepository,
    plan: PlanRepository,
    clock: ScreenClock,
) : PlanNewsRepository {
    override val changes: Flow<List<UnseenChange>> = combine(
        store.known,
        schedule.sessions,
        schedule.rooms,
        plan.plan,
        clock.everyMinute(),
    ) { known, sessions, rooms, plan, _ -> changesOf(known, sessions, rooms, plan) }.distinctUntilChanged()

    override suspend fun markSeen(changes: List<UnseenChange>) {
        val seen = changes.associate { it.id.value to it.change }
        // Not removed, because the schedule can have changed again since the visitor looked.
        store.edit { known -> known.map { it.after(seen[it.id] ?: return@map it) } }
    }

    override suspend fun takeUnannounced(): List<UnseenChange> {
        // Straight from the databases, because the flows can still show the time before an update.
        val rows = storage { scheduleDao.read() }
        val picks = storage { planDao.picks() }.associate { SessionId(it.id) to it.toPlannedSession() }
        val sessions = rows.sessions.map { it.toSession() }
        val current = sessions.associate { it.id.value to it.toKnown().announcement() }

        var unannounced = emptyList<UnseenChange>()
        store.edit { known ->
            val changes = changesOf(known, sessions, roomsOf(rows), Plan(picks, own = emptyList(), dismissed = emptySet()))
            val changed = changes.mapTo(HashSet()) { it.id.value }
            val isNews = known.any { it.id in changed && it.announced != current[it.id] }
            unannounced = if (isNews) changes else emptyList()
            known.map { if (it.id in changed) it.copy(announced = current[it.id]) else it }
        }
        return unannounced
    }

    private fun changesOf(
        known: List<KnownSession>,
        sessions: List<Session>,
        rooms: Map<RoomId, Room>,
        plan: Plan,
    ): List<UnseenChange> {
        if (known.isEmpty()) return emptyList()
        val knownById = known.associateBy { SessionId(it.id) }
        val affected = sessions.filter { it.id in knownById }
        val current = affected.associateBy { it.id }
        return planChanges(before = affected.map { it.asIn(knownById.getValue(it.id)) }, after = affected, plan)
            .filterNot { store.isOver(knownById.getValue(it.id).end, current.getValue(it.id).end) }
            .map { change ->
                UnseenChange(change, change.oldPlace?.roomId?.let { rooms[it] ?: knownById.getValue(change.id).room(it) })
            }
    }
}

/** The room under its old name, in case that the schedule does not have it any more. */
private fun KnownSession.room(id: RoomId): Room? = roomName?.let { RoomPlaces.bundled.room(id, it, stated = null) }

private fun Session.asIn(known: KnownSession) = copy(
    start = known.start,
    end = known.end,
    roomId = known.roomId?.let(::RoomId),
    locationText = known.locationText,
    cancelled = known.cancelled,
)

/** What the visitor knows once they have seen [change]. */
private fun KnownSession.after(change: PlanChange): KnownSession = when (change) {
    is PlanChange.Cancelled -> copy(cancelled = true)
    is PlanChange.Moved -> copy(start = change.newStart, end = change.newEnd).at(change.place?.new)
    is PlanChange.RoomChanged -> at(change.place.new)
    is PlanChange.Reinstated -> copy(cancelled = false, start = change.start, end = change.end).at(change.place)
}.copy(announced = null)

private fun KnownSession.at(place: SessionPlace?): KnownSession =
    if (place == null) this else copy(roomId = place.roomId?.value, roomName = null, locationText = place.locationText)
