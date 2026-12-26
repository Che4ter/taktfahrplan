package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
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
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Reads the schedule from the database and replaces it there with what [fetch] returns.
 *
 * It must exist only once, because only its own [sync] tells the readers to look at the database again.
 */
internal class OfflineFirstScheduleRepository(
    private val fetch: suspend (etag: String?) -> FeedResult,
    private val scheduleDao: ScheduleDao,
    private val planDao: PlanDao,
    scope: CoroutineScope,
    private val clock: Clock,
    private val mapping: CoroutineDispatcher = Dispatchers.Default,
) : ScheduleRepository {
    /** Goes up with every stored schedule. */
    private val revision = MutableStateFlow(0)

    /** The stored schedule, translated once for all readers. */
    private val stored: StateFlow<StoredSchedule?> = revision
        .map { StoredSchedule(it, scheduleDao.read()) }
        .flowOn(mapping)
        .stateIn(scope, SharingStarted.Lazily, initialValue = null)

    private val progress = MutableStateFlow(Progress())
    private val oneAtATime = Mutex()

    @Volatile
    private var finished: Finished? = null

    override val sessions: Flow<List<Session>> =
        combine(stored.filterNotNull(), planDao.observePicks()) { stored, picks -> stored.sessionsWith(picks) }
            .distinctUntilChanged()

    override val rooms: Flow<Map<RoomId, Room>> = stored.filterNotNull().map { it.rooms }.distinctUntilChanged()

    override val syncState: Flow<SyncState> = combine(scheduleDao.observeState(), progress) { stored, progress ->
        // The database reports a success a moment later than the progress does.
        SyncState(progress.lastSuccess ?: stored?.lastSuccess, progress.running, progress.error)
    }.distinctUntilChanged()

    override fun session(id: SessionId): Flow<Session?> =
        sessions.map { sessions -> sessions.find { it.id == id } }.distinctUntilChanged()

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
            val result = load()
            progress.value = when (result) {
                is SyncResult.Failed -> progress.value.copy(running = false, error = result.error)
                SyncResult.Updated, SyncResult.Unchanged -> {
                    updatePlan()
                    awaitReaders()
                    Progress(lastSuccess = scheduleDao.state()?.lastSuccess)
                }
            }
            return result
        } finally {
            progress.update { it.copy(running = false) }
        }
    }

    private suspend fun load(): SyncResult {
        val state = scheduleDao.state()
        return when (val answer = fetch(state?.etag)) {
            is FeedResult.Failed -> SyncResult.Failed(answer.cause.toSyncError())
            // Without a schedule there was no ETag to compare with, so this answer makes no sense.
            FeedResult.NotModified if state == null -> SyncResult.Failed(SyncError.Server)
            FeedResult.NotModified -> {
                scheduleDao.setLastSuccess(clock.now())
                SyncResult.Unchanged
            }
            is FeedResult.Fresh -> if (store(answer)) SyncResult.Updated else SyncResult.Failed(SyncError.Format)
        }
    }

    /** Stores [fresh], or returns `false` if it lacks too much to be true. */
    private suspend fun store(fresh: FeedResult.Fresh): Boolean {
        val old = scheduleDao.read()
        if (fresh.sessions.size * 2 < old.sessions.count { !it.cancelled }) return false

        val picks = planDao.picks()
        val rows = withContext(mapping) { fresh.toRows(old, picks) }
        // Cancelled in between, the readers would keep the old schedule, and the server does not send this one again.
        withContext(NonCancellable) {
            scheduleDao.replace(rows, ScheduleStateEntity(fresh.etag, lastSuccess = clock.now()))
            revision.update { it + 1 }
        }
        return true
    }

    private suspend fun awaitReaders() {
        val current = revision.value
        stored.first { it != null && it.revision >= current }
    }

    /**
     * Copies what the schedule says about the picks to the plan. It runs after every update, not only after a change,
     * because the two databases share no transaction and the plan can have missed one.
     */
    private suspend fun updatePlan() {
        val remembered = planDao.picks().map { it.copy }
        val outdated = scheduleDao.copiesOf(remembered.map { it.id }) - remembered.toSet()
        if (outdated.isNotEmpty()) planDao.updateCopies(outdated)
    }

    private data class Progress(
        val running: Boolean = false,
        /** The last success since the app started. */
        val lastSuccess: Instant? = null,
        val error: SyncError? = null,
    )

    /** Tells one update from another, even if both have the same result. */
    private class Finished(val result: SyncResult)
}

/** The rows for this schedule. Sessions that are not in it any more stay, see [SessionEntity.cancelled]. */
private fun FeedResult.Fresh.toRows(old: ScheduleRows, picks: List<PickEntity>): ScheduleRows {
    val listed = sessions.mapTo(HashSet()) { it.id.value }
    val unreadable = skipped.mapTo(HashSet()) { it.value }

    val missing = old.sessions.filter { it.id !in listed }.map { it.copy(cancelled = it.id !in unreadable) }
    // The plan is the last source for a session that cannot be read and was not stored either.
    val known = old.sessions.mapTo(HashSet()) { it.id }
    val fromPlan = picks.filter { it.id in unreadable && it.id !in known }.map { it.toSession(cancelled = false) }

    val roomsOfMissing = missing.mapNotNullTo(HashSet()) { it.roomId }
    val currentRooms = rooms.values.map { RoomEntity(it.id.value, it.name) }
    val oldRooms = old.rooms.filter { it.id in roomsOfMissing && RoomId(it.id) !in rooms }

    val current = (sessions + fromPlan).mapIndexed { index, session -> session.toEntity(position = index) }
    return ScheduleRows(
        sessions = current + missing.mapIndexed { index, row -> row.copy(position = current.size + index) },
        rooms = currentRooms + oldRooms,
    )
}

private fun FeedError.toSyncError(): SyncError = when (this) {
    FeedError.Offline -> SyncError.Offline
    FeedError.Server -> SyncError.Server
    FeedError.Format -> SyncError.Format
}

/** The content of the schedule database in the types of the app. */
private class StoredSchedule(val revision: Int, rows: ScheduleRows) {
    private val cancelled: Map<String, Session>
    private val listed: List<Session>
    private val listedIds: Set<String>

    val rooms: Map<RoomId, Room> = rows.rooms.associate { row ->
        val id = RoomId(row.id)
        id to Room(id, row.name, RoomPlaces.bundled.hallOf(id), RoomPlaces.bundled.pointOf(id))
    }

    init {
        val (cancelledRows, listedRows) = rows.sessions.partition { it.cancelled }
        cancelled = cancelledRows.associate { it.id to it.toSession() }
        listed = listedRows.map { it.toSession() }
        listedIds = listedRows.mapTo(HashSet()) { it.id }
    }

    /** The sessions of the schedule and those [picks] that are not in it. */
    fun sessionsWith(picks: List<PickEntity>): List<Session> {
        val others = picks.filter { it.id !in listedIds }
            // Only a schedule can show that a session is gone.
            .map { cancelled[it.id] ?: it.toSession(cancelled = listed.isNotEmpty()) }
        return if (others.isEmpty()) listed else listed + others
    }
}
