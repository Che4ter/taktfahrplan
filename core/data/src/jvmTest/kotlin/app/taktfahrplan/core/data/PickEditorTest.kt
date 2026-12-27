package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.setPick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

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
    fun undo_planChangedElsewhere_takesBackOnlyTheOwnChange() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.setPick(other, PickState.Going)
        repository.dismiss("yoga")

        assertTrue(editor.undo())
        assertNull(stateOf(talk))
        assertEquals(PickState.Going, stateOf(other))
        assertEquals(setOf("yoga"), repository.plan.first().dismissed)
    }

    @Test
    fun undo_sameSessionChangedElsewhere_keepsThatChange() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.setPick(talk, PickState.Maybe)
        editor.undo()

        assertEquals(PickState.Maybe, stateOf(talk))
    }

    @Test
    fun undo_anotherWriterAtTheSameTime_losesNothing() = runTest {
        editor.toggle(talk, PickState.Going)

        listOf(launch { editor.undo() }, launch { repository.setPick(other, PickState.Going) }).joinAll()

        assertNull(stateOf(talk))
        assertEquals(PickState.Going, stateOf(other))
    }

    @Test
    fun set_anotherWriterAtTheSameTime_isNotPartOfTheUndo() = runTest {
        listOf(launch { editor.set(talk, PickState.Going) }, launch { repository.setPick(other, PickState.Going) }).joinAll()
        editor.undo()

        assertNull(stateOf(talk))
        assertEquals(PickState.Going, stateOf(other))
    }

    @Test
    fun undo_severalChanges_goesBackOneByOne() = runTest {
        assertFalse(editor.canUndo.first())
        editor.set(talk, PickState.Going)
        editor.dismiss("yoga")
        editor.set(other, PickState.Maybe)

        assertTrue(editor.undo())
        assertNull(stateOf(other))
        assertTrue(editor.undo())
        assertEquals(emptySet(), repository.plan.first().dismissed)
        assertEquals(PickState.Going, stateOf(talk))
        assertTrue(editor.canUndo.first())
        assertTrue(editor.undo())
        assertNull(stateOf(talk))
        assertFalse(editor.canUndo.first())
        assertFalse(editor.undo())
    }

    @Test
    fun undo_firstOfTwoFails_keepsTheWholeHistory() = runTest {
        editor.set(talk, PickState.Going)
        editor.set(other, PickState.Going)
        repository.isFailing = true
        assertFalse(editor.undo())
        editor.forget(assertNotNull(editor.lastChange.first()))

        repository.isFailing = false
        assertTrue(editor.undo())
        assertTrue(editor.undo())
        assertEquals(emptyMap(), repository.plan.first().picks)
    }

    @Test
    fun set_sameStateAgain_changesNothing() = runTest {
        assertTrue(editor.set(talk, PickState.Going))
        assertFalse(editor.set(talk, PickState.Going))

        assertEquals(PickState.Going, stateOf(talk))
        editor.undo()
        assertNull(stateOf(talk))
    }

    @Test
    fun dismiss_thenUndo_bringsItBack() = runTest {
        assertTrue(editor.dismiss("yoga"))
        assertEquals(PlanEdit.Dismissed, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(setOf("yoga"), repository.plan.first().dismissed)
        assertFalse(editor.dismiss("yoga"))

        editor.undo()
        assertEquals(emptySet(), repository.plan.first().dismissed)
    }

    @Test
    fun apply_thenUndo_bringsEveryPickBack() = runTest {
        val third = congressSessions()[2].id
        listOf(talk, other, third).forEach { repository.setPick(it, PickState.Maybe) }

        editor.apply(PlanSuggestion(keep = setOf(talk), watchLater = setOf(other), drop = setOf(third)))
        assertEquals(PlanEdit.Resolved, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(listOf(PickState.Maybe, PickState.WatchLater, null), listOf(talk, other, third).map { stateOf(it) })

        editor.undo()
        assertEquals(List(3) { PickState.Maybe }, listOf(talk, other, third).map { stateOf(it) })
    }

    @Test
    fun ownEntry_savedChangedAndDeleted_canBeUndone() = runTest {
        val dinner = PlanItem.Own(0, "Dinner", noon, noon + 1.hours, RoomId("fork"))
        editor.saveOwn(dinner)
        assertEquals(PlanEdit.OwnSaved, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        val saved = ownEntries().single()
        assertEquals(dinner.copy(id = saved.id), saved)

        editor.saveOwn(saved.copy(title = "Lunch"))
        editor.deleteOwn(saved.id)
        assertEquals(PlanEdit.OwnDeleted, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(emptyList(), ownEntries())

        editor.undo()
        assertEquals(listOf("Lunch"), ownEntries().map { it.title })
        editor.undo()
        assertEquals(listOf(saved), ownEntries())
        editor.undo()
        assertEquals(emptyList(), ownEntries())
    }

    @Test
    fun turnDown_pickedSession_leavesThePlanUntilUndone() = runTest {
        editor.set(talk, PickState.Maybe)
        editor.set(other, PickState.Going)

        assertTrue(editor.turnDown(talk, "yoga"))
        assertEquals(PlanEdit.Dismissed, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(setOf(other), repository.plan.first().picks.keys)
        assertEquals(setOf("yoga"), repository.plan.first().dismissed)
        assertFalse(editor.turnDown(talk, "yoga"))

        editor.undo()
        assertEquals(PickState.Maybe, stateOf(talk))
        assertEquals(emptySet(), repository.plan.first().dismissed)
    }

    @Test
    fun everyEdit_storageFails_isReported() = runTest {
        val suggestion = PlanSuggestion(keep = emptySet(), watchLater = emptySet(), drop = setOf(talk))
        val edits = listOf<suspend () -> Boolean>(
            { editor.set(talk, PickState.Going) },
            { editor.dismiss("yoga") },
            { editor.turnDown(talk, "yoga") },
            { editor.apply(suggestion) },
            { editor.saveOwn(PlanItem.Own(0, "Dinner", noon, noon + 1.hours)) },
            { editor.deleteOwn(1) },
        )
        repository.isFailing = true
        edits.forEachIndexed { index, edit ->
            assertFalse(edit())
            val change = assertIs<PickChange.Failed>(editor.lastChange.first())
            assertEquals(index + 1, change.number)
            assertFalse(change.canUndo)
        }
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
    fun forget_undoFailed_keepsTheStepToRetry() = runTest {
        editor.dismiss("yoga")
        val dismissed = assertNotNull(editor.lastChange.first())
        repository.isFailing = true
        editor.undo()
        // The screen lets go of the old message once it shows the failure.
        editor.forget(dismissed)

        assertTrue(assertIs<PickChange.Failed>(editor.lastChange.first()).canUndo)
        repository.isFailing = false
        assertTrue(editor.undo())
        assertEquals(emptySet(), repository.plan.first().dismissed)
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

    private suspend fun ownEntries(): List<PlanItem.Own> = repository.plan.first().own

    private suspend fun stateOf(id: SessionId): PickState? = repository.plan.first().picks[id]?.state
}

/** Passes everything on to [delegate], unless the device is told to fail or to take forever. */
private class FailingPlanRepository(private val delegate: PlanRepository) : PlanRepository by delegate {
    var isFailing = false
    var isHanging = false
    var writes = 0
        private set

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange {
        if (isFailing) throw StorageException(IllegalStateException("The test asked for it"))
        if (isHanging) awaitCancellation()
        // A real device takes its time, so other calls get in between.
        yield()
        return delegate.change(known, next).also {
            if (!it.isEmpty) writes++
            yield()
        }
    }
}
