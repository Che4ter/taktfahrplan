package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.DismissedEntity
import app.taktfahrplan.core.data.db.OwnItemEntity
import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.PlanDao
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.PlanRows
import app.taktfahrplan.core.data.db.ScheduleDao
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the plan in its own database. [scheduleDao] is only read, to copy the data of picked and dismissed sessions.
 *
 * The two databases share no transaction. Whoever reads from one to write to the other holds [copying], or an update of
 * the schedule in between would leave the old time in the plan.
 */
internal class LocalPlanRepository(
    database: PlanDatabase,
    private val scheduleDao: ScheduleDao,
    private val copying: Mutex,
) : PlanRepository {
    private val dao = database.dao()

    // One read for all tables, because a flow per table would show half of a change that touches several.
    override val plan: Flow<Plan> = database.invalidationTracker.createFlow(*PlanDatabase.tables)
        .map { dao.read().toPlan() }
        .retryStorage(Plan(emptyMap(), emptyList(), emptySet()))
        .distinctUntilChanged()

    override suspend fun setPick(id: SessionId, state: PickState?): Unit = write {
        val ids = listOf(id.value)
        if (state == null) {
            dao.deletePicks(ids)
            return
        }
        val copies = fromSchedule { copiesOf(ids) }
        val copy = copies.getOrDefault(emptyList()).firstOrNull()
        if (copy != null) {
            dao.upsertPick(copy.toPick(state))
        } else {
            val known = dao.setStates(ids, state) > 0
            // Without the schedule nobody knows what a new pick is.
            if (!known) copies.exceptionOrNull()?.let { throw it }
        }
    }

    override suspend fun dismiss(repeatKey: String) = write {
        dao.insertDismissed(DismissedEntity(repeatKey, titlesOf(setOf(repeatKey))[repeatKey]))
    }

    override suspend fun undismiss(repeatKey: String) = storage { dao.deleteDismissed(repeatKey) }

    override suspend fun apply(suggestion: PlanSuggestion) = write {
        dao.setStatesAndDelete(
            state = PickState.WatchLater,
            ids = suggestion.watchLater.map { it.value },
            deleted = suggestion.drop.map { it.value },
        )
    }

    override suspend fun saveOwn(item: PlanItem.Own) = storage { dao.upsertOwnItem(item.toEntity()) }

    override suspend fun deleteOwn(id: Long) = storage { dao.deleteOwnItem(id) }

    override suspend fun addPicks(ids: Set<SessionId>, state: PickState): Set<SessionId> = write {
        val picks = scheduleDao.copiesOf(ids.map { it.value }).map { it.toPick(state) }
        val rowIds = dao.insertNewPicks(picks)
        picks.zip(rowIds).filter { (_, rowId) -> rowId != PlanDao.NOT_INSERTED }.mapTo(HashSet()) { (pick) -> SessionId(pick.id) }
    }

    override suspend fun snapshot(): PlanSnapshot = storage { PlanSnapshot(dao.read().toPlan()) }

    override suspend fun restore(snapshot: PlanSnapshot): Unit = write {
        val picks = snapshot.plan.picks.values
        // A session can have changed since. The plan takes back the decision, not the old time.
        val current = fromSchedule { copiesOf(picks.map { it.id.value }) }
            .getOrDefault(emptyList())
            .associateBy { it.id }
        val storedTitles = dao.dismissed().filter { it.title != null }.associate { it.repeatKey to it.title }
        val titles = titlesOf(snapshot.plan.dismissed) + storedTitles
        dao.replace(
            PlanRows(
                picks = picks.map { current[it.id.value]?.toPick(it.state) ?: it.toEntity() },
                own = snapshot.plan.own.map { it.toEntity() },
                dismissed = snapshot.plan.dismissed.map { DismissedEntity(it, titles[it]) },
            ),
        )
    }

    private suspend inline fun <T> write(block: suspend () -> T): T = copying.withLock { storage(block) }

    /** Reads from the schedule. The visitor's change must not fail just because that does. */
    private suspend inline fun <T> fromSchedule(query: suspend ScheduleDao.() -> T): Result<T> = try {
        Result.success(storage { scheduleDao.query() })
    } catch (e: StorageException) {
        Result.failure(e)
    }

    private suspend fun titlesOf(repeatKeys: Set<String>): Map<String, String?> =
        fromSchedule { titlesOf(repeatKeys.toList()) }
            .getOrDefault(emptyList())
            .distinctBy { it.repeatKey }
            .associate { it.repeatKey to it.title }
}

private fun PlanRows.toPlan() = Plan(
    picks = picks.associate { SessionId(it.id) to it.toPlannedSession() },
    own = own.map { PlanItem.Own(it.id, it.title, it.startTime, it.endTime, it.roomId?.let(::RoomId)) },
    dismissed = dismissed.map { it.repeatKey }.toSet(),
)

private fun PickEntity.toPlannedSession() = PlannedSession(SessionId(id), state, title, startTime, endTime, place)

private fun PlannedSession.toEntity() = PickEntity(id.value, state, title, start, end, place)

private fun SessionCopy.toPick(state: PickState) = PickEntity(id, state, title, startTime, endTime, place)

private fun PlanItem.Own.toEntity() = OwnItemEntity(id, title, start, end, roomId?.value)
