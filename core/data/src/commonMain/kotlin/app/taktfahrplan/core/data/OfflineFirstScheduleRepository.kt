package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.data.db.PlanRows
import app.taktfahrplan.core.data.db.RoomEntity
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.ScheduleStateEntity
import app.taktfahrplan.core.data.db.SessionEntity
import app.taktfahrplan.core.data.network.FeedError
import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.movedTo
import app.taktfahrplan.core.model.successorsOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * How long the server has to send a much smaller schedule until the app believes it. A server that is partly down does the
 * same, and then the planned sessions must not look cancelled.
 */
private val believedAfter = 6.hours

/**
 * Reads the schedule from the database and replaces it there with what [fetch] returns.
 *
 * It must exist only once, because only its own [sync] tells the readers to look at the database again.
 * [copying] is held while session data goes from the schedule to the plan, see [LocalPlanRepository].
 */
internal class OfflineFirstScheduleRepository(
    private val fetch: suspend (etag: String?) -> FeedResult,
    private val scheduleDao: ScheduleDao,
    private val planDao: PlanDao,
    private val copying: Mutex,
    private val seen: SeenSessions,
    scope: CoroutineScope,
    private val clock: Clock,
    /** Goes up with every update of the app. */
    private val appVersion: Long,
    private val mapping: CoroutineDispatcher = Dispatchers.Default,
    /** Sees what every new schedule changes. */
    private val news: PlanNewsStore? = null,
    /** Hears that the plan has new times or places. */
    private val onPlanUpdated: suspend () -> Unit = {},
    /** The sessions whose recording is out. Not all of them were announced in the schedule. */
    recorded: Flow<Set<SessionId>> = flowOf(emptySet()),
    /** What to show on a new device until the first answer. */
    private val bundled: () -> BundledSchedule? = { null },
) : ScheduleRepository {
    /** Goes up with every stored schedule, and to read again. */
    private val revision = MutableStateFlow(0)

    /** The stored schedule, translated once for all readers. */
    private val stored: StateFlow<Reading?> = readings()
        .flowOn(mapping)
        .stateIn(scope, SharingStarted.Lazily, initialValue = null)

    private val progress = MutableStateFlow(Progress())
    private val oneAtATime = Mutex()

    @Volatile
    private var finished: Finished? = null

    /** Also translated once for all readers. Without any it is dropped, so that the next one does not see an old plan. */
    private val shown: SharedFlow<Shown> =
        combine(
            stored.filterNotNull(),
            planDao.observePicks().retryStorage(emptyList()),
            recorded.distinctUntilChanged(),
        ) { stored, picks, recorded ->
            val sessions = stored.schedule.sessionsWith(picks).withRecordings(recorded)
            Shown(stored.revision, sessions, hasSchedule = !stored.schedule.isEmpty)
        }.distinctUntilChanged()
            .flowOn(mapping)
            .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    override val sessions: Flow<List<Session>> = shown.map { it.sessions }.distinctUntilChanged()

    override val rooms: Flow<Map<RoomId, Room>> =
        stored.filterNotNull().map { it.schedule.rooms }.distinctUntilChanged()

    override val newSessions: Flow<Set<SessionId>> = seen.new

    override val syncState: Flow<SyncState> =
        combine(
            scheduleDao.observeState().retryStorage(null),
            // Behind the sessions, so that whoever collects both does not see a success without a schedule.
            shown.map { it.hasSchedule }.distinctUntilChanged(),
            progress,
        ) { state, hasSchedule, progress ->
            // The database reports a success a moment later than the progress does.
            val lastSuccess = listOfNotNull(progress.lastSuccess, state?.lastSuccess).maxOrNull()
            SyncState(lastSuccess.takeIf { hasSchedule }, progress.running, progress.error)
        }.distinctUntilChanged()

    override fun session(id: SessionId): Flow<Session?> =
        sessions.map { sessions -> sessions.find { it.id == id } }.distinctUntilChanged()

    override suspend fun markOpened(id: SessionId): Unit = seen.markOpened(id)

    override fun knownSession(id: SessionId): SessionWithRoom? {
        val session = shown.replayCache.lastOrNull()?.sessions?.find { it.id == id } ?: return null
        return SessionWithRoom(session, stored.value?.schedule?.rooms?.get(session.roomId))
    }

    override suspend fun sync(): SyncResult {
        val before = finished
        return oneAtATime.withLock {
            val whileWaiting = finished.takeIf { it !== before }
            whileWaiting?.result ?: update().also { finished = Finished(it) }
        }
    }

    private suspend fun update(): SyncResult {
        progress.update { it.copy(running = true) }
        try {
            val result = try {
                load()
            } catch (_: StorageException) {
                SyncResult.Failed(SyncError.Storage)
            }
            if (result is SyncResult.Failed) progress.update { it.copy(running = false, error = result.error) }
            return result
        } finally {
            progress.update { it.copy(running = false) }
        }
    }

    /** Loads the schedule and shows it, or throws a [StorageException]. */
    private suspend fun load(): SyncResult {
        val result = fetchAndStore()
        if (result !is SyncResult.Failed) {
            awaitReaders()
            progress.value = Progress(lastSuccess = storage { scheduleDao.state() }?.lastSuccess)
        }
        return result
    }

    private suspend fun fetchAndStore(): SyncResult {
        val state = storage { scheduleDao.state() }
        if (state == null) storeBundled()
        // Another version of the app can translate the feed in another way, so it needs the whole feed once.
        val etag = state?.etag?.takeIf { state.appVersion == appVersion }
        return when (val answer = fetch(etag)) {
            is FeedResult.Failed -> SyncResult.Failed(answer.cause.toSyncError())
            // Without a schedule there was no ETag to compare with, so this answer makes no sense.
            FeedResult.NotModified if state == null -> SyncResult.Failed(SyncError.Server)
            FeedResult.NotModified -> {
                storage { scheduleDao.setLastSuccess(clock.now()) }
                updatePlan()
                // The last update can have stored its schedule and then been cut off.
                seen.record(storage { scheduleDao.listedIds() }.map(::SessionId))
                SyncResult.Unchanged
            }
            is FeedResult.Fresh -> store(answer)
        }
    }

    /**
     * Stores the schedule that came with the app, with its own time, so that it counts as an old one. A plan from a backup
     * can know more than that already, so then the first schedule is the one of the server.
     */
    private suspend fun storeBundled() {
        val plan = plan()?.takeIf { it.picks.isEmpty() } ?: return
        val bundle = withContext(mapping) { bundled() } ?: return
        val rows = withContext(mapping) { bundle.schedule.toRows(ScheduleRows(emptyList(), emptyList()), plan) }
        storage { scheduleDao.replace(rows, ScheduleStateEntity(etag = null, lastSuccess = bundle.from, appVersion)) }
        revision.update { it + 1 }
    }

    /** Stores [fresh], or fails if it lacks too much to be true and the server has not insisted on it yet. */
    private suspend fun store(fresh: FeedResult.Fresh): SyncResult {
        val old = storage { scheduleDao.read() }
        if (fresh.sessions.size * 2 < old.sessions.count { !it.cancelled } && !hasBeenSmallForHours()) {
            return SyncResult.Failed(SyncError.Format)
        }

        val plan = plan()
        val state = ScheduleStateEntity(fresh.etag, clock.now(), appVersion)
        val rows = withContext(mapping) { fresh.toRows(old, plan).takeUnless { it.saysTheSameAs(old) } }
        // Cancelled in between, the readers and the plan would keep the old schedule, and the server does not send this
        // one again.
        withContext(NonCancellable) {
            val successors = plan?.let { fresh.successorsOf(it.picks, old) }.orEmpty()
            val movedPicks = if (successors.isEmpty()) null else movePicks(successors)
            val picks = movedPicks ?: plan?.picks
            val moves = PickMoves(plan?.picks.orEmpty(), picks.orEmpty(), if (movedPicks == null) emptyMap() else successors, old)
            // A pick can move although the schedule is the same, for example after a restored backup.
            val new = rows ?: old.takeIf { moves.all.isNotEmpty() }
            if (new == null) {
                storage { scheduleDao.upsertState(state) }
            } else {
                remember { beforeReplace(old, new, picks, moves) }
                storage { scheduleDao.replace(new, state) }
                remember { afterReplace(old, new) }
                revision.update { it + 1 }
            }
            updatePlan()
            seen.record(fresh.sessions.map { it.id }, moves.all)
        }
        return if (rows == null) SyncResult.Unchanged else SyncResult.Updated
    }

    /**
     * Moves the picks whose session is gone to its successor, and returns all of them as they are then. This comes before
     * the schedule is stored: until then the pick shows the old session, see [StoredSchedule.sessionsWith], and nobody sees
     * it without any. Without space it is `null`, and they stay in the plan as cancelled.
     */
    private suspend fun movePicks(successors: Map<SessionId, SessionId>): List<PickEntity>? = try {
        copying.withLock {
            storage {
                planDao.changePicks { picks ->
                    val planned = picks.map { it.toPlannedSession() }.associateBy { it.id }
                    planned.movedTo(successors).values.map { it.toEntity() }
                }
                planDao.picks()
            }.also { onPlanUpdated() }
        }
    } catch (_: StorageException) {
        null
    }

    /**
     * Whether every answer of the last hours was as small as this one. Then the server means it, for example because it had
     * listed every session twice before. Their numbers can differ, because the schedule changes all the time. For the first
     * of them this remembers when it came.
     */
    private suspend fun hasBeenSmallForHours(): Boolean {
        val now = clock.now()
        // A later time means that the clock was set back.
        val since = storage { scheduleDao.state() }?.smallerSince?.takeIf { it <= now }
        if (since == null) storage { scheduleDao.setSmallerSince(now) }
        return since != null && now - since >= believedAfter
    }

    /** The schedule is worth more than the news about it, so a failure of [step] is none of the sync. */
    private suspend fun remember(step: suspend PlanNewsStore.() -> Unit) {
        try {
            news?.step()
        } catch (_: StorageException) {
            // At worst the changes of this schedule go unnoticed.
        }
    }

    /** Afterwards nobody reads the time before the current [revision] from [sessions] any more. */
    private suspend fun awaitReaders() {
        if (stored.value?.failure != null) revision.update { it + 1 }
        val current = revision.value
        stored.filterNotNull().first { it.revision >= current }.failure?.let { throw it }
        shown.first { it.revision >= current }
    }

    /** Reads the database for every [revision]. While that fails, the last schedule stays. */
    @OptIn(ExperimentalCoroutinesApi::class) // reason: transformLatest, a new revision ends the attempts for the old
    private fun readings(): Flow<Reading> = flow {
        var last = StoredSchedule(ScheduleRows(emptyList(), emptyList()))
        val readings = revision.transformLatest { revision ->
            val pauses = RetryPauses()
            while (true) {
                val failure = try {
                    last = StoredSchedule(storage { scheduleDao.read() })
                    null
                } catch (e: StorageException) {
                    e
                }
                emit(Reading(revision, last, failure))
                if (failure == null) break
                delay(pauses.next())
            }
        }
        emitAll(readings)
    }

    /** The plan, or `null` if it cannot be read. The schedule has to work without it. */
    private suspend fun plan(): PlanRows? = try {
        storage { planDao.read() }
    } catch (_: StorageException) {
        null
    }

    /**
     * Copies what the schedule says about the picks to the plan. It runs after every update, not only after a change,
     * because the two databases share no transaction and the plan can have missed one.
     */
    private suspend fun updatePlan(): Unit = copying.withLock {
        // The next update tries again.
        val remembered = plan()?.picks?.map { it.copy } ?: return
        val outdated = storage { scheduleDao.copiesOf(remembered.map { it.id }) } - remembered.toSet()
        if (outdated.isEmpty()) return
        try {
            storage { planDao.updateCopies(outdated) }
        } catch (_: StorageException) {
            // The next update tries again.
            return
        }
        onPlanUpdated()
    }

    private data class Progress(
        val running: Boolean = false,
        /** The last success since the app started. */
        val lastSuccess: Instant? = null,
        val error: SyncError? = null,
    )

    /** A look at the database. After a [failure], [schedule] is the last one that could be read, or empty. */
    private class Reading(val revision: Int, val schedule: StoredSchedule, val failure: StorageException?)

    /** Without a schedule, [sessions] are what the plan remembers. */
    private data class Shown(val revision: Int, val sessions: List<Session>, val hasSchedule: Boolean)

    /** Tells one update from another, even if both have the same result. */
    private class Finished(val result: SyncResult)
}

/**
 * The rows for this schedule. Sessions that are not in it any more stay, see [SessionEntity.cancelled], and so do the rooms
 * that they or the own entries of the [plan] need. If that cannot be read, thus is `null`, they can need any room. A room
 * that left the list of rooms before its events keeps its place.
 */
private fun FeedResult.Fresh.toRows(old: ScheduleRows, plan: PlanRows?): ScheduleRows {
    val listed = sessions.mapTo(HashSet()) { it.id.value }
    val unreadable = skipped.mapTo(HashSet()) { it.value }

    val missing = old.sessions.filter { it.id !in listed }.map { it.copy(cancelled = it.id !in unreadable) }
    // The plan is the last source for a session that cannot be read and was not stored either.
    val known = old.sessions.mapTo(HashSet()) { it.id }
    val fromPlan = plan?.picks.orEmpty().filter { it.id in unreadable && it.id !in known }.map { it.toSession(cancelled = false) }

    val stillNeeded = (missing.map { it.roomId } + plan?.own.orEmpty().map { it.roomId }).toSet()
    val placesOfUnlisted = old.rooms.filter { RoomId(it.id) in unlistedRooms }.associateBy { it.id }
    val currentRooms = rooms.values.map { room ->
        val place = placesOfUnlisted[room.id.value]
        if (place == null) RoomEntity(room.id.value, room.name, room.hall, room.floor) else place.copy(name = room.name)
    }
    val oldRooms = old.rooms.filter { (plan == null || it.id in stillNeeded) && RoomId(it.id) !in rooms }

    val before = old.sessions.associateBy { it.id }
    val current = (sessions + fromPlan).mapIndexed { index, session ->
        session.toEntity(position = index).keepingRepeatKeyOf(before[session.id.value])
    }
    return ScheduleRows(
        sessions = current + missing.mapIndexed { index, row -> row.copy(position = current.size + index) },
        rooms = currentRooms + oldRooms,
    )
}

/** The title can be nothing but a note for a while, which does not say what the session repeats. */
private fun SessionEntity.keepingRepeatKeyOf(old: SessionEntity?): SessionEntity =
    if (old != null && repeatKey == id && kind != SessionKind.MainStage) copy(repeatKey = old.repeatKey) else this

/**
 * The successors of those [picks] whose session is gone since [old], or was before and is now back under its previous ID.
 * [old] does not have all of them after a restored backup. Then the copy in the plan is compared.
 */
private fun FeedResult.Fresh.successorsOf(picks: List<PickEntity>, old: ScheduleRows): Map<SessionId, SessionId> {
    val listed = sessions.mapTo(HashSet()) { it.id.value }
    val unreadable = skipped.mapTo(HashSet()) { it.value }
    val picksById = picks.associateBy { it.id }
    val known = old.sessions.mapTo(HashSet()) { it.id }
    val onlyInPlan = picks.filter { it.id !in known && it.id !in listed && it.id !in unreadable }
    val gone = old.sessions.filter { row ->
        val pick = picksById[row.id]
        pick != null && row.id !in listed && row.id !in unreadable && (!row.cancelled || pick.previousId in listed)
    }
    return successorsOf(gone.map { it.toSession() } + onlyInPlan.map { it.toSession(cancelled = false) }, sessions)
}

/** Whether nothing differs but the order, which is another one each time that the server writes the schedule. */
private fun ScheduleRows.saysTheSameAs(other: ScheduleRows): Boolean =
    sessions.size == other.sessions.size && rooms.size == other.rooms.size &&
        sessions.mapTo(HashSet()) { it.copy(position = 0) } == other.sessions.mapTo(HashSet()) { it.copy(position = 0) } &&
        rooms.toSet() == other.rooms.toSet()

private fun FeedError.toSyncError(): SyncError = when (this) {
    FeedError.Offline -> SyncError.Offline
    FeedError.Slow -> SyncError.Slow
    FeedError.Server -> SyncError.Server
    FeedError.Format -> SyncError.Format
}

/** The same list if there is nothing to add to it. */
private fun List<Session>.withRecordings(recorded: Set<SessionId>): List<Session> {
    fun Session.lacksRecording() = !recordingPlanned && id in recorded
    return if (none { it.lacksRecording() }) this else map { if (it.lacksRecording()) it.copy(recordingPlanned = true) else it }
}

/** The content of the schedule database in the types of the app. */
private class StoredSchedule(rows: ScheduleRows) {
    private val cancelled: Map<String, Session>
    private val listed: List<Session>
    private val listedById: Map<String, Session>

    /** Nothing was loaded yet, because a feed without sessions is never stored. */
    val isEmpty: Boolean = rows.sessions.isEmpty()

    val rooms: Map<RoomId, Room> = roomsOf(rows)

    init {
        val (cancelledRows, listedRows) = rows.sessions.partition { it.cancelled }
        cancelled = cancelledRows.associate { it.id to it.toSession() }
        listed = listedRows.map { it.toSession() }
        listedById = listed.associateBy { it.id.value }
    }

    /**
     * The sessions of the schedule and those [picks] that are not in it. A pick moves to a session that was entered again
     * before the schedule with that one is stored. Until then it has the old session under the new ID.
     */
    fun sessionsWith(picks: List<PickEntity>): List<Session> {
        val missing = picks.filter { it.id !in listedById }
        if (missing.isEmpty()) return listed
        val moved = HashSet<SessionId>()
        val others = missing.map { pick ->
            sessionBeforeMoveOf(pick)?.also { moved += it.id }?.copy(id = SessionId(pick.id))
                ?: cancelled[pick.id]
                // Only a schedule can show that a session is gone.
                ?: pick.toSession(cancelled = listed.isNotEmpty())
        }
        return (if (moved.isEmpty()) listed else listed.filter { it.id !in moved }) + others
    }

    /**
     * What [pick] has just moved away from, or `null` if it is where it was. The previous session can also be listed
     * because the host brought it back, and then deleted the one of the pick.
     */
    private fun sessionBeforeMoveOf(pick: PickEntity): Session? {
        val previous = listedById[pick.previousId]?.takeIf { pick.isCopyOf(it) } ?: return null
        // With several that fit, the pick has stayed with the cancelled one.
        return previous.takeIf { pick.id !in cancelled || listed.count { pick.isCopyOf(it) } == 1 }
    }

    private fun PickEntity.isCopyOf(session: Session) =
        startTime == session.start && title.trim().equals(session.title.trim(), ignoreCase = true)
}
