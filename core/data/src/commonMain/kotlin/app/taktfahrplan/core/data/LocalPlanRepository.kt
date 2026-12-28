package app.taktfahrplan.core.data

import androidx.room3.withWriteTransaction
import app.taktfahrplan.core.data.db.DismissedEntity
import app.taktfahrplan.core.data.db.OwnItemEntity
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.PlanRows
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.data.db.isNewerPlan
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the plan in its own database, and as last read in memory for all readers together, as long as [scope] lives.
 * [scheduleDao] is only read, to copy the data of picked and dismissed sessions.
 *
 * The two databases share no transaction. Whoever reads from one to write to the other holds [copying], or an update of
 * the schedule in between would leave the old time in the plan.
 */
internal class LocalPlanRepository(
    private val database: PlanDatabase,
    private val scheduleDao: ScheduleDao,
    private val copying: Mutex,
    scope: CoroutineScope,
    /** Hears of the sessions that are new in the plan, once they are stored. */
    private val onPicked: suspend (Set<SessionId>) -> Unit = {},
) : PlanRepository {
    private val dao = database.dao()

    /** What all readers see, or `null` before the first look at the database. */
    private val shown = MutableStateFlow<PlanState?>(null)

    /** Held from a look at the database until [shown] has the result, so that an older plan never replaces a newer one. */
    private val showing = Mutex()

    /** Follows whatever changes in the database, from the first reader on. */
    private val following = scope.launch(start = CoroutineStart.LAZY) {
        // One read for all tables, because a flow per table would show half of a change that touches several.
        flow { emitAll(database.invalidationTracker.createFlow(*PlanDatabase.tables)) }
            .map { read() }
            .retryStorage { if (it.isNewerPlan()) PlanState.FromNewerApp else PlanState.Unreadable }
            // A plan that was read is shown already. While it cannot be read, the last one stays.
            .collect { shown.compareAndSet(null, it) }
    }

    override val planState: Flow<PlanState> = flow {
        following.start()
        // The next attempt can be far away, because timers stand still while the phone sleeps.
        if (shown.value.let { it != null && it !is PlanState.Readable }) refresh()
        emitAll(shown.filterNotNull())
    }

    override val plan: Flow<Plan> = planState
        .map { (it as? PlanState.Readable)?.plan ?: Plan(emptyMap(), emptyList(), emptySet()) }
        .distinctUntilChanged()

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange = withContext(NonCancellable) {
        // Closing a screen must not lose a change that waits, nor keep one that is stored from the readers.
        copying.withLock {
            showing.withLock {
                storage { database.withWriteTransaction { changeInTransaction(known, next) } }
                    .onSuccess { change -> shown.value = PlanState.Readable(change.after) }
            }.onSuccess { change -> reportPicks(change, known) }
        }
    }.getOrThrow()

    /** Shows what something else than [change] has stored. When it returns, every reader has it. */
    suspend fun refresh() {
        try {
            storage { read() }
        } catch (_: StorageException) {
            // The last plan stays, and whoever follows the database tries again.
        }
    }

    private suspend fun read(): PlanState = showing.withLock {
        PlanState.Readable(dao.read().toPlan()).also { shown.value = it }
    }

    /** One that the caller remembers was in the plan before and only returns, so it is not new. */
    private suspend fun reportPicks(change: PlanChange, known: Collection<PlannedSession>) {
        val new = change.after.picks.keys - change.before.picks.keys - known.mapTo(HashSet()) { it.id }
        if (new.isEmpty()) return
        try {
            onPicked(new)
        } catch (_: StorageException) {
            // The pick is worth more than the news about it.
        }
    }

    /** A failure of [next] is a result, because everything thrown in here counts as a failure of the storage. */
    private suspend fun changeInTransaction(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): Result<PlanChange> {
        val before = dao.read().toPlan()
        val wanted = runCatching { next(before.decisions()) }.getOrElse { return Result.failure(it) }
        if (wanted == before.decisions()) return Result.success(PlanChange(before, before))
        storePicks(before, wanted, known)
        storeOwn(before.own, wanted.own)
        storeDismissed(before.dismissed, wanted.dismissed)
        return Result.success(PlanChange(before, dao.read().toPlan()))
    }

    private suspend fun storePicks(before: Plan, wanted: PlanDecisions, known: Collection<PlannedSession>) {
        dao.deletePicks((before.picks.keys - wanted.picks.keys).map { it.value })
        val changed = wanted.picks.filter { (id, state) ->
            before.picks[id].let { it?.state != state || it.isWatched != (id in wanted.watched) }
        }
        if (changed.isEmpty()) return
        val copies = fromSchedule { copiesOf(changed.keys.map { it.value }) }
        val current = copies.getOrDefault(emptyList()).associateBy { it.id }
        val remembered = known.associateBy { it.id } + before.picks
        val picks = changed.mapNotNull { (id, state) ->
            val previousId = remembered[id]?.previousId?.value
            val isWatched = id in wanted.watched
            current[id.value]?.toPick(state, previousId, isWatched)
                ?: remembered[id]?.copy(state = state, isWatched = isWatched)?.toEntity()
        }
        // Without the schedule nobody knows what the others are.
        if (picks.size < changed.size) copies.exceptionOrNull()?.let { throw it }
        dao.upsertPicks(picks)
    }

    private suspend fun storeOwn(before: List<PlanItem.Own>, wanted: List<PlanItem.Own>) {
        dao.deleteOwnItems(before.map { it.id } - wanted.mapTo(HashSet()) { it.id })
        dao.upsertOwnItems((wanted - before.toSet()).map { it.toEntity() })
    }

    private suspend fun storeDismissed(before: Set<String>, wanted: Set<String>) {
        dao.deleteDismissed((before - wanted).toList())
        val new = wanted - before
        if (new.isEmpty()) return
        val titles = fromSchedule { titlesOf(new.toList()) }.getOrDefault(emptyList())
            .distinctBy { it.repeatKey }
            .associate { it.repeatKey to it.title }
        dao.insertDismissed(new.map { DismissedEntity(it, titles[it]) })
    }

    /** Reads from the schedule. The visitor's change must not fail just because that does. */
    private suspend inline fun <T> fromSchedule(query: suspend ScheduleDao.() -> T): Result<T> = try {
        Result.success(storage { scheduleDao.query() })
    } catch (e: StorageException) {
        Result.failure(e)
    }
}

private fun PlanRows.toPlan() = Plan(
    picks = picks.associate { SessionId(it.id) to it.toPlannedSession() },
    own = own.map { PlanItem.Own(it.id, it.title, it.startTime, it.endTime, it.roomId?.let(::RoomId)) },
    dismissed = dismissed.map { it.repeatKey }.toSet(),
)

internal fun PickEntity.toPlannedSession() =
    PlannedSession(SessionId(id), state, title, startTime, endTime, place, previousId?.let(::SessionId), isWatched)

internal fun PlannedSession.toEntity() = PickEntity(id.value, state, title, start, end, place, previousId?.value, isWatched)

private fun SessionCopy.toPick(state: PickState, previousId: String?, isWatched: Boolean) =
    PickEntity(id, state, title, startTime, endTime, place, previousId, isWatched)

private fun PlanItem.Own.toEntity() = OwnItemEntity(id, title, start, end, roomId?.value)
