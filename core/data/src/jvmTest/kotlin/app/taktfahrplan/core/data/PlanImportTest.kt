package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class PlanImportTest {
    private val a = session("a")
    private val b = session("b")
    private val c = session("c")
    private val schedule = FakeScheduleRepository(listOf(a, b, c), mapOf(fork.id to fork))
    private val repository = FakePlanRepository(schedule)
    private val planImport = PlanImport(repository)
    private val all = setOf(a.id, b.id, c.id)

    @Test
    fun undo_import_bringsBackExactlyThePlanBefore() = runTest {
        repository.setPick(a.id, PickState.Going)
        repository.dismiss("lego")
        repository.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours))
        val before = repository.snapshot()

        planImport.add(all, PickState.Maybe)
        assertEquals(all, repository.plan.first().picks.keys)
        assertEquals(ImportedPicks(1, count = 2, undoFailed = false), planImport.lastImport.first())

        planImport.undo()
        assertEquals(before, repository.snapshot())
        assertNull(planImport.lastImport.first())
    }

    @Test
    fun undo_planChangedElsewhere_keepsEverything() = runTest {
        planImport.add(setOf(a.id, b.id), PickState.Maybe)
        repository.setPick(a.id, PickState.Going)
        val changed = repository.snapshot()

        assertNull(planImport.lastImport.first())
        planImport.undo()

        assertEquals(changed, repository.snapshot())
    }

    @Test
    fun lastImport_scheduleMovesASession_canStillBeUndone() = runTest {
        planImport.add(all, PickState.Maybe)
        schedule.serve(listOf(a.copy(start = a.start + 1.hours, end = a.end + 1.hours), b, c))
        schedule.sync()

        assertNotNull(planImport.lastImport.first())
        planImport.undo()
        assertEquals(emptyMap(), repository.plan.first().picks)
    }

    @Test
    fun add_nothingNew_reportsNothing() = runTest {
        repository.setPick(a.id, PickState.Going)
        planImport.add(setOf(a.id), PickState.Maybe)

        assertEquals(PickState.Going, repository.plan.first().picks[a.id]?.state)
        assertNull(planImport.lastImport.first())
    }

    @Test
    fun add_storageFails_throwsAndPlansNothing() = runTest {
        repository.failing = true
        assertFailsWith<StorageException> { planImport.add(all, PickState.Maybe) }

        assertEquals(emptyMap(), repository.plan.first().picks)
        assertNull(planImport.lastImport.first())
    }

    @Test
    fun undo_storageFails_canBeTriedAgain() = runTest {
        planImport.add(all, PickState.Maybe)
        repository.failing = true
        planImport.undo()

        assertTrue(assertNotNull(planImport.lastImport.first()).undoFailed)
        assertEquals(all, repository.plan.first().picks.keys)

        repository.failing = false
        planImport.undo()
        assertEquals(emptyMap(), repository.plan.first().picks)
    }

    @Test
    fun add_cancelledOnceStored_canStillBeUndone() = runTest {
        val stored = CompletableDeferred<Unit>()
        val slow = object : PlanRepository by repository {
            override suspend fun addPicks(ids: Set<SessionId>, state: PickState): Set<SessionId> {
                val added = repository.addPicks(ids, state)
                stored.complete(Unit)
                yield()
                return added
            }
        }
        val planImport = PlanImport(slow)
        val leaving = launch { planImport.add(all, PickState.Maybe) }
        stored.await()
        leaving.cancelAndJoin()

        assertEquals(3, planImport.lastImport.first()?.count)
        planImport.undo()
        assertEquals(emptyMap(), repository.plan.first().picks)
    }

    @Test
    fun forget_import_endsUndo() = runTest {
        planImport.add(all, PickState.Maybe)
        planImport.forget(assertNotNull(planImport.lastImport.first()))
        planImport.undo()

        assertNull(planImport.lastImport.first())
        assertEquals(all, repository.plan.first().picks.keys)
    }
}
