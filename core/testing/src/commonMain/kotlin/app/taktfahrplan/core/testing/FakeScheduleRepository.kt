package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.SessionWithRoom
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.movedTo
import app.taktfahrplan.core.model.repeatKeyOf
import app.taktfahrplan.core.model.successorsOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Keeps the schedule in memory. Pass [congressSessions] and [congressRooms] for the real programme.
 * Without [sessions] it is a new installation that has never loaded a schedule.
 */
public class FakeScheduleRepository(
    sessions: List<Session> = emptyList(),
    rooms: Map<RoomId, Room> = emptyMap(),
    private val clock: Clock = FakeClock(),
) : ScheduleRepository {
    /** The plan is here, because planned sessions belong to [sessions] even after they left the schedule. */
    internal val plan = MutableStateFlow(Plan(emptyMap(), emptyList(), emptySet()))

    private val known = MutableStateFlow(sessions)
    private val _rooms = MutableStateFlow(rooms)
    private val _syncState =
        MutableStateFlow(SyncState(lastSuccess = clock.now().takeIf { sessions.isNotEmpty() }, running = false, error = null))

    /** The sessions after the first schedule that were not opened. */
    private val addedAt = MutableStateFlow(emptyMap<SessionId, Instant>())

    private val oneAtATime = Mutex()
    private var finished: Finished? = null
    private var served: Pair<List<Session>, Map<RoomId, Room>>? = null

    /** Lets every [sync] fail until it is `null` again. */
    public var syncError: SyncError? = null

    /** How long a [sync] takes, in the virtual time of the test. */
    public var syncDuration: Duration = Duration.ZERO

    /** How many updates have started. */
    public var syncCount: Int = 0
        private set

    private val readers = MutableStateFlow(0)

    override val sessions: Flow<List<Session>> = combine(known, plan, ::shown).distinctUntilChanged()
        .onStart { readers.update { it + 1 } }
        .onCompletion { readers.update { it - 1 } }

    private fun shown(known: List<Session>, plan: Plan): List<Session> {
        val ids = known.mapTo(HashSet()) { it.id }
        val others = plan.picks.values.filter { it.id !in ids }.map { it.toSession(cancelled = known.isNotEmpty()) }
        val hidden = known.any { it.cancelled && it.id !in plan.picks }
        val shown = if (hidden) known.filter { !it.cancelled || it.id in plan.picks } else known
        return if (others.isEmpty()) shown else shown + others
    }

    override val rooms: Flow<Map<RoomId, Room>> = _rooms.asStateFlow()

    override val syncState: Flow<SyncState> = _syncState.asStateFlow()

    /** Reads the clock only when it is collected or changes. */
    override val newSessions: Flow<Set<SessionId>> =
        addedAt.map { added -> added.filterValues { clock.now() - it < 24.hours }.keys }.distinctUntilChanged()

    override suspend fun markOpened(id: SessionId): Unit = addedAt.update { it - id }

    override fun session(id: SessionId): Flow<Session?> =
        sessions.map { sessions -> sessions.find { it.id == id } }.distinctUntilChanged()

    override fun knownSession(id: SessionId): SessionWithRoom? {
        if (readers.value == 0) return null
        return shown(known.value, plan.value).find { it.id == id }?.let { SessionWithRoom(it, _rooms.value[it.roomId]) }
    }

    /** Makes this the schedule that the next [sync] loads. Without any schedule at all, [sync] fails. */
    public fun serve(sessions: List<Session>, rooms: Map<RoomId, Room> = _rooms.value) {
        served = sessions to rooms
    }

    override suspend fun sync(): SyncResult {
        val before = finished
        return oneAtATime.withLock {
            finished?.takeIf { it !== before }?.result ?: update().also { finished = Finished(it) }
        }
    }

    private suspend fun update(): SyncResult {
        syncCount++
        _syncState.update { it.copy(running = true) }
        try {
            delay(syncDuration)
            val result = load()
            _syncState.update {
                when (result) {
                    is SyncResult.Failed -> it.copy(running = false, error = result.error)
                    else -> SyncState(lastSuccess = clock.now(), running = false, error = null)
                }
            }
            return result
        } finally {
            _syncState.update { it.copy(running = false) }
        }
    }

    private fun load(): SyncResult {
        syncError?.let { return SyncResult.Failed(it) }
        val (sessions, rooms) = served ?: return withoutNews()
        if (sessions.size * 2 < known.value.count { !it.cancelled }) return SyncResult.Failed(SyncError.Format)

        served = null
        val ids = sessions.mapTo(HashSet()) { it.id }
        val moves = successorsAmong(sessions)
        if (known.value.isNotEmpty()) {
            val now = clock.now()
            val before = known.value.mapTo(HashSet()) { it.id }
            addedAt.update { added ->
                val taken = moves.filterValues { it !in before || it in added }
                    .mapNotNull { (old, new) -> added[old]?.let { new to it } }
                added - moves.values.toSet() + (ids - before - moves.values).associateWith { now } + taken
            }
        }
        plan.update { it.copy(picks = it.picks.movedTo(moves)) }
        known.update { old ->
            val before = old.associateBy { it.id }
            sessions.map { it.keepingRepeatKeyOf(before[it.id]) } + old.filter { it.id !in ids }.map { it.copy(cancelled = true) }
        }
        val stillUsed = (known.value.filter { it.cancelled }.map { it.roomId } + plan.value.own.map { it.roomId }).toSet()
        _rooms.update { old -> rooms + old.filterKeys { it in stillUsed && it !in rooms } }
        plan.update {
            it.copy(
                picks = it.picks.mapValues { (id, pick) ->
                    plannedSession(id, pick.state)?.copy(previousId = pick.previousId, isWatched = pick.isWatched) ?: pick
                },
            )
        }
        return SyncResult.Updated
    }

    /** A title that is only a note, such as `(moved event)`, does not say what the session repeats. */
    private fun Session.keepingRepeatKeyOf(old: Session?): Session =
        if (old != null && repeatKey == id.value && kind != SessionKind.MainStage) copy(repeatKey = old.repeatKey) else this

    /** The successors among these [sessions] of the picked ones that are gone. */
    private fun successorsAmong(sessions: List<Session>): Map<SessionId, SessionId> {
        val listed = sessions.mapTo(HashSet()) { it.id }
        val gone = known.value.filter { old ->
            val pick = plan.value.picks[old.id]
            pick != null && old.id !in listed && (!old.cancelled || pick.previousId in listed)
        }
        val known = known.value.mapTo(HashSet()) { it.id }
        val onlyInPlan = plan.value.picks.values.filter { it.id !in known && it.id !in listed }.map { it.toSession(cancelled = false) }
        return successorsOf(gone + onlyInPlan, sessions)
    }

    private fun withoutNews(): SyncResult =
        if (_syncState.value.lastSuccess == null) SyncResult.Failed(SyncError.Server) else SyncResult.Unchanged

    /** What the plan remembers of a session, or `null` if the schedule never had it. */
    internal fun plannedSession(id: SessionId, state: PickState): PlannedSession? =
        known.value.find { it.id == id }?.let {
            val place = it.roomId?.let(_rooms.value::get)?.name ?: it.locationText
            PlannedSession(id, state, it.title, it.start, it.end, place)
        }

    private class Finished(val result: SyncResult)
}

private fun PlannedSession.toSession(cancelled: Boolean) = Session(
    id = id,
    title = title,
    speakers = emptyList(),
    start = start,
    end = end,
    roomId = null,
    locationText = place,
    kind = SessionKind.Community,
    track = null,
    languages = emptyList(),
    interpretation = emptyList(),
    abstract = LocalizedText(de = null, en = null),
    description = LocalizedText(de = null, en = null),
    recordingPlanned = false,
    hubUrl = "",
    repeatKey = repeatKeyOf(id, SessionKind.Community, title),
    cancelled = cancelled,
)
