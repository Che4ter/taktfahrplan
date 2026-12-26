package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class PickEditorTest {
    private val repository = FailingPlanRepository(FakePlanRepository(FakeScheduleRepository(congressSessions())))
    private val editor = PickEditor(repository)
    private val talk = congressSessions()[0].id
    private val other = congressSessions()[1].id

    @Test
    fun toggle_notPlanned_plansAndReports() = runTest {
        editor.toggle(talk, PickState.Maybe)

        assertEquals(PickState.Maybe, stateOf(talk))
        assertEquals(PickState.Maybe, assertIs<PickChange.Saved>(editor.lastChange.first()).state)
    }

    @Test
    fun toggle_otherState_replacesIt() = runTest {
        editor.toggle(talk, PickState.Maybe)
        editor.toggle(talk, PickState.Going)

        assertEquals(PickState.Going, stateOf(talk))
    }

    @Test
    fun toggle_sameState_removesThePick() = runTest {
        editor.toggle(talk, PickState.Going)
        editor.toggle(talk, PickState.Going)

        assertNull(stateOf(talk))
        assertNull(assertIs<PickChange.Saved>(editor.lastChange.first()).state)
    }

    @Test
    fun toggle_withoutState_removesAnyPick() = runTest {
        editor.toggle(talk)
        assertEquals(PickState.Going, stateOf(talk))

        editor.set(talk, PickState.WatchLater)
        editor.toggle(talk)
        assertNull(stateOf(talk))
    }

    @Test
    fun toggle_twoOverlappingCalls_seeEachOther() = runTest {
        editor.set(talk, PickState.WatchLater)

        List(2) { launch { editor.toggle(talk) } }.joinAll()

        assertEquals(PickState.Going, stateOf(talk))
    }

    @Test
    fun set_twoOverlappingCalls_keepThePick() = runTest {
        List(2) { launch { editor.set(talk, PickState.Maybe) } }.joinAll()
        assertEquals(PickState.Maybe, stateOf(talk))

        editor.set(talk, null)
        assertNull(stateOf(talk))
    }

    @Test
    fun set_stateItAlreadyHas_keepsTheUndoAndWritesNothing() = runTest {
        editor.set(talk, PickState.Maybe)
        val change = assertNotNull(editor.lastChange.first())
        val writes = repository.writes

        List(2) { launch { editor.set(talk, PickState.Maybe) } }.joinAll()

        assertEquals(writes, repository.writes)
        assertEquals(change, editor.lastChange.first())
        editor.undo()
        assertNull(stateOf(talk))
    }

    @Test
    fun toggle_unknownSession_reportsNothing() = runTest {
        editor.toggle(SessionId("unknown"), PickState.Going)

        assertNull(editor.lastChange.first())
    }

    @Test
    fun remove_notPlanned_reportsNothing() = runTest {
        editor.remove(talk)

        assertNull(editor.lastChange.first())
    }

    @Test
    fun undo_removedPick_bringsItBack() = runTest {
        repository.setPick(talk, PickState.Maybe)
        editor.remove(talk)
        editor.undo()

        assertEquals(PickState.Maybe, stateOf(talk))
        assertNull(editor.lastChange.first())
    }

    @Test
    fun undo_twoChanges_takesBackOnlyTheLast() = runTest {
        editor.toggle(talk, PickState.Going)
        editor.toggle(other, PickState.Going)
        editor.undo()

        assertEquals(PickState.Going, stateOf(talk))
        assertNull(stateOf(other))
    }

    @Test
    fun undo_planChangedElsewhere_keepsThatChange() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.setPick(other, PickState.Going)

        assertNull(editor.lastChange.first())
        editor.undo()
        assertEquals(PickState.Going, stateOf(talk))
        assertEquals(PickState.Going, stateOf(other))
    }

    @Test
    fun forget_lastChange_endsUndo() = runTest {
        editor.toggle(talk, PickState.Going)
        editor.forget(assertNotNull(editor.lastChange.first()))
        editor.undo()

        assertEquals(PickState.Going, stateOf(talk))
        assertNull(editor.lastChange.first())
    }

    @Test
    fun forget_earlierChange_keepsTheLast() = runTest {
        editor.toggle(talk, PickState.Going)
        val first = assertNotNull(editor.lastChange.first())
        editor.toggle(other, PickState.Going)
        editor.forget(first)

        assertNotEquals(first, assertNotNull(editor.lastChange.first()))
    }

    @Test
    fun toggle_storageFails_isReportedAndCannotBeUndone() = runTest {
        repository.isFailing = true
        editor.toggle(talk, PickState.Going)

        assertFalse(assertIs<PickChange.Failed>(editor.lastChange.first()).canUndo)
        assertNull(stateOf(talk))
        repository.isFailing = false
        editor.undo()
        assertNull(stateOf(talk))
    }

    @Test
    fun remove_storageFails_keepsThePick() = runTest {
        repository.setPick(talk, PickState.Going)
        repository.isFailing = true
        editor.remove(talk)

        assertIs<PickChange.Failed>(editor.lastChange.first())
        assertEquals(PickState.Going, stateOf(talk))
    }

    @Test
    fun toggle_failsAgain_isANewChange() = runTest {
        repository.isFailing = true
        editor.toggle(talk, PickState.Going)
        val first = editor.lastChange.first()
        editor.toggle(talk, PickState.Going)

        assertNotEquals(first, editor.lastChange.first())
    }

    @Test
    fun toggle_onlyReadingBackFails_isNoFailureButHasNoUndo() = runTest {
        repository.failsAfterWrite = true
        editor.toggle(talk, PickState.Going)

        assertEquals(PickState.Going, stateOf(talk))
        assertNull(editor.lastChange.first())
    }

    @Test
    fun undo_storageFails_canBeTriedAgain() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.isFailing = true
        editor.undo()

        assertTrue(assertIs<PickChange.Failed>(editor.lastChange.first()).canUndo)
        assertEquals(PickState.Going, stateOf(talk))

        repository.isFailing = false
        editor.undo()
        assertNull(stateOf(talk))
        assertNull(editor.lastChange.first())
    }

    @Test
    fun toggle_cancelled_isNoFailure() = runTest {
        repository.isHanging = true
        val change = launch { editor.toggle(talk, PickState.Going) }
        runCurrent()
        change.cancelAndJoin()

        assertTrue(change.isCancelled)
        assertNull(editor.lastChange.first())
    }

    private suspend fun stateOf(id: SessionId): PickState? = repository.plan.first().picks[id]?.state
}

/** Passes everything on to [delegate], unless the device is told to fail or to take forever. */
private class FailingPlanRepository(private val delegate: PlanRepository) : PlanRepository by delegate {
    var isFailing = false
    var failsAfterWrite = false
    var isHanging = false
    var writes = 0
        private set

    override suspend fun setPick(id: SessionId, state: PickState?) {
        act { delegate.setPick(id, state) }
        writes++
        if (failsAfterWrite) isFailing = true
    }

    override suspend fun snapshot() = act { delegate.snapshot() }

    override suspend fun restore(snapshot: PlanSnapshot) = act { delegate.restore(snapshot) }

    private suspend fun <T> act(block: suspend () -> T): T {
        if (isFailing) throw StorageException(IllegalStateException("The test asked for it"))
        if (isHanging) awaitCancellation()
        // A real device takes its time, so other calls get in between.
        yield()
        return block()
    }
}
