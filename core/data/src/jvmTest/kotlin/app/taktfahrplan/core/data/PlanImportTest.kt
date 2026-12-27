package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class PlanImportTest {
    private val a = session("a")
    private val b = session("b")
    private val c = session("c")
    private val schedule = FakeScheduleRepository(listOf(a, b, c), mapOf(fork.id to fork))
    private val repository = FakePlanRepository(schedule)
    private val planImport = PlanImport(repository)
    private val all = listOf(a, b, c)

    @Test
    fun undo_import_bringsBackExactlyThePlanBefore() = runTest {
        repository.setPick(a.id, PickState.Going)
        repository.dismiss("lego")
        repository.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours))
        val before = repository.plan.first()

        planImport.add(all, PickState.Maybe)
        assertEquals(all.map { it.id }.toSet(), repository.plan.first().picks.keys)
        assertEquals(ImportedPicks(1, count = 2, undoFailed = false), planImport.lastImport.first())

        planImport.undo()
        assertEquals(before, repository.plan.first())
        assertNull(planImport.lastImport.first())
    }

    @Test
    fun add_sessionThatWasTurnedDown_bringsItBackUntilUndone() = runTest {
        listOf(a, b).forEach { repository.dismiss(it.repeatKey) }

        planImport.add(listOf(a), PickState.Going)
        assertEquals(setOf(b.repeatKey), repository.plan.first().dismissed)

        planImport.undo()
        assertEquals(setOf(a.repeatKey, b.repeatKey), repository.plan.first().dismissed)
    }

    @Test
    fun undo_planChangedElsewhere_keepsEverything() = runTest {
        planImport.add(listOf(a, b), PickState.Maybe)
        repository.setPick(a.id, PickState.Going)
        val changed = repository.plan.first()

        assertNull(planImport.lastImport.first())
        planImport.undo()

        assertEquals(changed, repository.plan.first())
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
        planImport.add(listOf(a), PickState.Maybe)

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
        assertEquals(all.map { it.id }.toSet(), repository.plan.first().picks.keys)

        repository.failing = false
        planImport.undo()
        assertEquals(emptyMap(), repository.plan.first().picks)
    }

    @Test
    fun add_cancelledOnceStored_canStillBeUndone() = runTest {
        val stored = CompletableDeferred<Unit>()
        val slow = object : PlanRepository by repository {
            override suspend fun change(
                known: Collection<PlannedSession>,
                next: (PlanDecisions) -> PlanDecisions,
            ): PlanChange = repository.change(known, next).also {
                stored.complete(Unit)
                yield()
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
        assertEquals(all.map { it.id }.toSet(), repository.plan.first().picks.keys)
    }
}
