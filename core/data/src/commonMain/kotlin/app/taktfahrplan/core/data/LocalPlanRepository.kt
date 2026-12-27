package app.taktfahrplan.core.data

import androidx.room3.withWriteTransaction
import app.taktfahrplan.core.data.db.DismissedEntity
import app.taktfahrplan.core.data.db.OwnItemEntity
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.PlanRows
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the plan in its own database. [scheduleDao] is only read, to copy the data of picked and dismissed sessions.
 *
 * The two databases share no transaction. Whoever reads from one to write to the other holds [copying], or an update of
 * the schedule in between would leave the old time in the plan.
 */
internal class LocalPlanRepository(
    private val database: PlanDatabase,
    private val scheduleDao: ScheduleDao,
    private val copying: Mutex,
    /** Hears of the sessions that are new in the plan, once they are stored. */
    private val onPicked: suspend (Set<SessionId>) -> Unit = {},
) : PlanRepository {
    private val dao = database.dao()

    // One read for all tables, because a flow per table would show half of a change that touches several.
    override val planState: Flow<PlanState> = database.invalidationTracker.createFlow(*PlanDatabase.tables)
        .map<_, PlanState> { PlanState.Readable(dao.read().toPlan()) }
        .retryStorage(PlanState.Unreadable)
        .distinctUntilChanged()

    override val plan: Flow<Plan> = planState
        .map { (it as? PlanState.Readable)?.plan ?: Plan(emptyMap(), emptyList(), emptySet()) }
        .distinctUntilChanged()

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange = withContext(NonCancellable) {
        // Closing a screen must not lose a change that waits. Also, Room tells the readers of the plan only after the
        // commit. Cancelled in between, they would keep the old plan.
        copying.withLock {
            storage { database.withWriteTransaction { changeInTransaction(known, next) } }
                .onSuccess { change -> reportPicks(change, known) }
        }
    }.getOrThrow()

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
        storePicks(before, wanted.picks, known)
        storeOwn(before.own, wanted.own)
        storeDismissed(before.dismissed, wanted.dismissed)
        return Result.success(PlanChange(before, dao.read().toPlan()))
    }

    private suspend fun storePicks(before: Plan, wanted: Map<SessionId, PickState>, known: Collection<PlannedSession>) {
        dao.deletePicks((before.picks.keys - wanted.keys).map { it.value })
        val changed = wanted.filter { (id, state) -> before.picks[id]?.state != state }
        if (changed.isEmpty()) return
        val copies = fromSchedule { copiesOf(changed.keys.map { it.value }) }
        val current = copies.getOrDefault(emptyList()).associateBy { it.id }
        val remembered = known.associateBy { it.id } + before.picks
        val picks = changed.mapNotNull { (id, state) ->
            val previousId = remembered[id]?.previousId?.value
            current[id.value]?.toPick(state, previousId) ?: remembered[id]?.copy(state = state)?.toEntity()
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
    PlannedSession(SessionId(id), state, title, startTime, endTime, place, previousId?.let(::SessionId))

internal fun PlannedSession.toEntity() = PickEntity(id.value, state, title, start, end, place, previousId?.value)

private fun SessionCopy.toPick(state: PickState, previousId: String?) =
    PickEntity(id, state, title, startTime, endTime, place, previousId)

private fun PlanItem.Own.toEntity() = OwnItemEntity(id, title, start, end, roomId?.value)
