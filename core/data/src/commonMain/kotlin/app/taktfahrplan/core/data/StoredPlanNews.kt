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
import app.taktfahrplan.core.model.isAnotherTitle
import app.taktfahrplan.core.model.oldPlace
import app.taktfahrplan.core.model.planChanges
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
     *
     * [picks] is `null` if the plan cannot be read. Then every session can be in it. They are as they are after the
     * [moves].
     */
    suspend fun beforeReplace(
        old: ScheduleRows,
        new: ScheduleRows,
        picks: List<PickEntity>?,
        moves: PickMoves = PickMoves(),
    ) {
        val before = old.sessions.associateBy { it.id }
        val after = new.sessions.associateBy { it.id }
        val roomNames = old.roomNames()
        val newRoomNames = new.roomNames()
        val picksById = picks?.associateBy { it.id }
        val previousIds = moves.enteredAgain.entries.associate { (old, new) -> new to old }
        edit { stored ->
            val storedById = stored.associateBy { it.id }
            fun knownBefore(id: String) = storedById[id] ?: before[id]?.toKnown(roomNames)
            val joined = moves.joined.mapNotNull { (old, new) ->
                knownBefore(old)?.let { knownBefore(new)?.inPlaceOf(it) }
            }
            // Something can be left of the time when the visitor had picked the new one.
            val replaced = joined.mapTo(HashSet()) { it.id } + previousIds.keys
            val known = joined + stored.filter { it.id !in replaced }
                .map { entry -> moves.enteredAgain[entry.id]?.let(entry::enteredAgainAs) ?: entry }
            val changed = (picksById ?: before).keys - known.mapTo(HashSet()) { it.id }
            known + changed.mapNotNull { id ->
                val current = after[id]?.toKnown(newRoomNames) ?: return@mapNotNull null
                fun inPlan() = picksById?.getValue(id)?.toKnown(current, newRoomNames[current.roomId])
                val previousId = previousIds[id]
                val previous = if (previousId == null) {
                    before[id]?.toKnown(roomNames) ?: inPlan()
                } else {
                    // Also if the old schedule has the new one too, because the visitor knows only the other.
                    (before[previousId]?.toKnown(roomNames) ?: inPlan())?.enteredAgainAs(id)
                }
                previous?.takeIf { it.isOutdatedBy(current) && !isOver(it, current) }
            }
        }
    }

    /** Has to be called once [new] has replaced [old], and drops what the visitor does not have to hear any more. */
    suspend fun afterReplace(old: ScheduleRows, new: ScheduleRows) {
        val before = old.sessions.associateBy { it.id }
        val after = new.sessions.associateBy { it.id }
        val roomNames = old.roomNames()
        val newRoomNames = new.roomNames()
        edit { known ->
            // Those that are not in the plan stay too, because an undo can bring them back.
            known.mapNotNull { entry ->
                val current = after[entry.id]?.toKnown(newRoomNames) ?: return@mapNotNull entry.takeUnless { isOver(it, it) }
                val baseline = if (entry.saysTheSameAs(current)) {
                    // A change that the visitor was told about does not just disappear when it is taken back.
                    entry.told?.takeUnless { it.saysTheSameAs(current) }
                        ?.let { it.copy(roomName = roomNames[it.roomId], takenBack = true, enteredAgain = entry.enteredAgain) }
                        ?: entry
                } else {
                    val isStillBack = entry.takenBack && before[entry.id]?.toKnown(roomNames)?.saysTheSameAs(current) == true
                    entry.copy(takenBack = isStillBack)
                }
                baseline.takeIf { it.isOutdatedBy(current) && !isOver(it, current) }
            }
        }
    }

    /** Whoever plans a session sees its current state, so what changed before is no news. */
    suspend fun forget(sessions: Set<SessionId>): Unit = edit { known -> known.filter { SessionId(it.id) !in sessions } }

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

private fun ScheduleRows.roomNames() = rooms.associate { it.id to it.name }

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
    /** What [announcementOf] returned for the state that a notification was about, or `null` without one. */
    val announced: String? = null,
    /** What the visitor last heard, from a screen or a notification, or `null` if there was nothing after this. */
    val told: KnownSession? = null,
    /** Whether the schedule is back at what the visitor knew before they heard of this. */
    val takenBack: Boolean = false,
    /** Whether the host entered the session again since. The [id] is the new one. */
    val enteredAgain: Boolean = false,
    /** `null` in what the first releases stored. Then no title is news. */
    val title: String? = null,
) {
    /** Tells one new state of a session, which is [current], from another. */
    fun announcementOf(current: KnownSession): String {
        val state = current.state()
        return if (isRenamedTo(current.title) && !current.cancelled) "$state ${current.title}" else state
    }

    /** Whether and when and where it takes place. */
    fun state(): String = if (cancelled) "cancelled" else "$start $end ${roomId ?: locationText?.trim()}"

    fun saysTheSameAs(other: KnownSession): Boolean =
        cancelled && other.cancelled || onlyState() == other.onlyState() && !isRenamedTo(other.title)

    fun isRenamedTo(current: String?): Boolean = title != null && current != null && isAnotherTitle(title, current)

    /** Whether there is anything to tell the visitor about [current]. */
    fun isOutdatedBy(current: KnownSession): Boolean = enteredAgain || !saysTheSameAs(current)

    /** Whatever was announced has to be so once more, because the notification with the old ID goes. */
    fun enteredAgainAs(newId: String): KnownSession =
        copy(id = newId, announced = null, told = told?.copy(id = newId), enteredAgain = true)

    /** This session for a visitor who went by its twin [other]. All that they have to hear is another place. */
    fun inPlaceOf(other: KnownSession): KnownSession {
        val there = at(other)
        return if (there.saysTheSameAs(this)) this else there.copy(announced = null, told = other.told?.let(::at))
    }

    private fun at(other: KnownSession) =
        copy(roomId = other.roomId, roomName = other.roomName, locationText = other.locationText)

    private fun onlyState() =
        copy(roomName = null, announced = null, told = null, takenBack = false, enteredAgain = false, title = null)
}

private fun SessionEntity.toKnown(roomNames: Map<String, String>) =
    KnownSession(id, startTime, endTime, roomId, roomNames[roomId], locationText, cancelled, title = title)

private fun Session.toKnown() =
    KnownSession(id.value, start, end, roomId?.value, roomName = null, locationText, cancelled, title = title)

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
        title = title,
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
    private val telling = Mutex()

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

    override suspend fun markShown(changes: List<UnseenChange>) {
        val shown = changes.associate { it.id.value to it.change }
        store.edit { known -> known.map { it.copy(told = it.after(shown[it.id] ?: return@map it)) } }
    }

    override suspend fun tellNew(show: suspend (List<ChangeToTell>) -> Set<SessionId>): Unit = telling.withLock {
        // Straight from the databases, because the flows can still show the time before an update.
        val rows = storage { scheduleDao.read() }
        val picks = storage { planDao.picks() }.associate { SessionId(it.id) to it.toPlannedSession() }
        val sessions = rows.sessions.map { it.toSession() }
        val current = sessions.associate { it.id.value to it.toKnown() }

        val known = store.known.first()
        val knownById = known.associateBy { it.id }
        val changes = changesOf(known, sessions, roomsOf(rows), Plan(picks, own = emptyList(), dismissed = emptySet()))
            .filter { it.change !is PlanChange.EnteredAgain }
        val changed = changes.associate { it.id.value to it.change }
        if (known.none { it.id in changed && it.announced != it.announcementOf(current.getValue(it.id)) }) return@withLock

        val told = show(
            changes.map { unseen ->
                val entry = knownById.getValue(unseen.id.value)
                ChangeToTell(
                    unseen = unseen,
                    pick = picks.getValue(unseen.id).state,
                    expectedStart = (entry.told ?: entry).start,
                    isNew = entry.told?.state() != current.getValue(entry.id).state(),
                )
            },
        )
        store.edit { entries ->
            entries.map { entry ->
                val change = changed[entry.id]?.takeIf { it.id in told } ?: return@map entry
                entry.copy(announced = entry.announcementOf(current.getValue(entry.id)), told = entry.after(change))
            }
        }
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
        val before = affected.map { it.asIn(knownById.getValue(it.id)) }
        val enteredAgain = known.filter { it.enteredAgain }.mapTo(HashSet()) { SessionId(it.id) }
        return planChanges(before, after = affected, plan, enteredAgain)
            .filterNot { store.isOver(knownById.getValue(it.id).end, current.getValue(it.id).end) }
            .map { change ->
                val entry = knownById.getValue(change.id)
                val session = current.getValue(change.id)
                UnseenChange(
                    change = change,
                    oldRoom = change.oldPlace?.roomId?.let { rooms[it] ?: entry.room(it) },
                    place = session.roomId?.let(rooms::get)?.name ?: session.locationText?.takeIf { it.isNotBlank() },
                    isTakenBack = entry.takenBack,
                    isEnteredAgain = entry.enteredAgain && change !is PlanChange.Cancelled,
                    oldTitle = entry.title?.takeIf { change !is PlanChange.Cancelled && entry.isRenamedTo(session.title) },
                )
            }
    }
}

/** The room under its old name, in case that the schedule does not have it any more. */
private fun KnownSession.room(id: RoomId): Room? = roomName?.let { RoomPlaces.bundled.room(id, it, stated = null) }

private fun Session.asIn(known: KnownSession) = copy(
    title = known.title ?: title,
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
    is PlanChange.Renamed, is PlanChange.EnteredAgain -> this
}.copy(title = change.title, announced = null, told = null, takenBack = false, enteredAgain = false)

private fun KnownSession.at(place: SessionPlace?): KnownSession =
    if (place == null) this else copy(roomId = place.roomId?.value, roomName = null, locationText = place.locationText)
