package app.taktfahrplan.core.data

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
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Keeps the plan in its own database. [scheduleDao] is only read, to copy the data of picked sessions. */
internal class LocalPlanRepository(database: PlanDatabase, private val scheduleDao: ScheduleDao) : PlanRepository {
    private val dao = database.dao()

    // One read for all tables, because a flow per table would show half of a change that touches several.
    override val plan: Flow<Plan> = database.invalidationTracker.createFlow(*PlanDatabase.tables)
        .map { dao.read().toPlan() }
        .retryStorage(Plan(emptyMap(), emptyList(), emptySet()))
        .distinctUntilChanged()

    override suspend fun setPick(id: SessionId, state: PickState?): Unit = storage {
        if (state == null) {
            dao.deletePicks(listOf(id.value))
            return
        }
        val copy = scheduleDao.copiesOf(listOf(id.value)).firstOrNull()
        if (copy != null) dao.upsertPick(copy.toPick(state)) else dao.setStates(listOf(id.value), state)
    }

    override suspend fun dismiss(repeatKey: String) = storage { dao.insertDismissed(DismissedEntity(repeatKey)) }

    override suspend fun undismiss(repeatKey: String) = storage { dao.deleteDismissed(repeatKey) }

    override suspend fun apply(suggestion: PlanSuggestion) = storage {
        dao.setStatesAndDelete(
            state = PickState.WatchLater,
            ids = suggestion.watchLater.map { it.value },
            deleted = suggestion.drop.map { it.value },
        )
    }

    override suspend fun saveOwn(item: PlanItem.Own) = storage { dao.upsertOwnItem(item.toEntity()) }

    override suspend fun deleteOwn(id: Long) = storage { dao.deleteOwnItem(id) }

    override suspend fun snapshot(): PlanSnapshot = storage { PlanSnapshot(dao.read().toPlan()) }

    override suspend fun restore(snapshot: PlanSnapshot): Unit = storage {
        val picks = snapshot.plan.picks.values
        // A session can have changed since. The plan takes back the decision, not the old time.
        val current = scheduleDao.copiesOf(picks.map { it.id.value }).associateBy { it.id }
        dao.replace(
            PlanRows(
                picks = picks.map { current[it.id.value]?.toPick(it.state) ?: it.toEntity() },
                own = snapshot.plan.own.map { it.toEntity() },
                dismissed = snapshot.plan.dismissed.map(::DismissedEntity),
            ),
        )
    }
}

private fun PlanRows.toPlan() = Plan(
    picks = picks.associate { SessionId(it.id) to it.toPlannedSession() },
    own = own.map { PlanItem.Own(it.id, it.title, it.startTime, it.endTime) },
    dismissed = dismissed.map { it.repeatKey }.toSet(),
)

private fun PickEntity.toPlannedSession() = PlannedSession(SessionId(id), state, title, startTime, endTime, place)

private fun PlannedSession.toEntity() = PickEntity(id.value, state, title, start, end, place)

private fun SessionCopy.toPick(state: PickState) = PickEntity(id, state, title, startTime, endTime, place)

private fun PlanItem.Own.toEntity() = OwnItemEntity(id, title, start, end)
