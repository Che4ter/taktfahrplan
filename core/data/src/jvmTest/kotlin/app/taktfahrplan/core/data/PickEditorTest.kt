package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PickEditorTest {
    private val repository = FakePlanRepository(FakeScheduleRepository(congressSessions()))
    private val editor = PickEditor(repository)
    private val talk = congressSessions()[0].id
    private val other = congressSessions()[1].id

    @Test
    fun toggle_notPlanned_plansAndReports() = runTest {
        editor.toggle(talk, PickState.Maybe)

        assertEquals(PickState.Maybe, stateOf(talk))
        assertEquals(PickState.Maybe, editor.lastChange.first()?.state)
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
        val change = assertNotNull(editor.lastChange.first())
        assertNull(change.state)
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

    private suspend fun stateOf(id: SessionId): PickState? = repository.plan.first().picks[id]?.state
}
