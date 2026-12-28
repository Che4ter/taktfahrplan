package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanEdit
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.core.testing.setWatched
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class PickEditorTest {
    private val repository = FailingPlanRepository(FakePlanRepository(FakeScheduleRepository(congressSessions())))
    private val editor = PickEditor(repository)
    private val talk = congressSessions()[0]
    private val other = congressSessions()[1]

    @Test
    fun toggle_notPlanned_plansAndReports() = runTest {
        editor.toggle(talk, PickState.Maybe)

        assertEquals(PickState.Maybe, stateOf(talk.id))
        assertEquals(PickState.Maybe, assertIs<PickChange.Saved>(editor.lastChange.first()).state)
    }

    @Test
    fun toggle_otherState_replacesIt() = runTest {
        editor.toggle(talk, PickState.Maybe)
        editor.toggle(talk, PickState.Going)

        assertEquals(PickState.Going, stateOf(talk.id))
    }

    @Test
    fun toggle_sameState_removesThePick() = runTest {
        editor.toggle(talk, PickState.Going)
        editor.toggle(talk, PickState.Going)

        assertNull(stateOf(talk.id))
        assertNull(assertIs<PickChange.Saved>(editor.lastChange.first()).state)
    }

    @Test
    fun attempt_storageFails_isReportedWithoutUndo() = runTest {
        editor.attempt { }
        assertNull(editor.lastChange.first())

        editor.attempt { throw StorageException(IllegalStateException("The test asked for it")) }

        assertFalse(assertIs<PickChange.Failed>(editor.lastChange.first()).canUndo)
    }

    @Test
    fun toggle_twoOverlappingCalls_seeEachOther() = runTest {
        editor.set(talk, PickState.WatchLater)

        List(2) { launch { editor.toggle(talk, PickState.WatchLater) } }.joinAll()

        assertEquals(PickState.WatchLater, stateOf(talk.id))
    }

    @Test
    fun set_twoOverlappingCalls_keepThePick() = runTest {
        List(2) { launch { editor.set(talk, PickState.Maybe) } }.joinAll()
        assertEquals(PickState.Maybe, stateOf(talk.id))

        editor.set(talk, null)
        assertNull(stateOf(talk.id))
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
        assertNull(stateOf(talk.id))
    }

    @Test
    fun toggle_unknownSession_reportsNothing() = runTest {
        editor.toggle(session("unknown"), PickState.Going)

        assertNull(editor.lastChange.first())
    }

    @Test
    fun remove_notPlanned_reportsNothing() = runTest {
        editor.remove(talk.id)

        assertNull(editor.lastChange.first())
    }

    @Test
    fun undo_removedPick_bringsItBack() = runTest {
        repository.setPick(talk.id, PickState.Maybe)
        editor.remove(talk.id)
        editor.undo()

        assertEquals(PickState.Maybe, stateOf(talk.id))
        assertNull(editor.lastChange.first())
    }

    @Test
    fun setWatched_plannedSession_canBeUndone() = runTest {
        repository.setPick(talk.id, PickState.WatchLater)

        assertTrue(editor.setWatched(talk.id, true))
        assertEquals(true, repository.plan.first().picks.getValue(talk.id).isWatched)
        assertEquals(PlanEdit.Watched, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)

        editor.undo()
        assertEquals(false, repository.plan.first().picks.getValue(talk.id).isWatched)

        repository.setWatched(talk.id, true)
        editor.setWatched(talk.id, false)
        assertEquals(PlanEdit.NotWatched, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        editor.undo()
        assertEquals(PickState.WatchLater to true, repository.plan.first().picks.getValue(talk.id).run { state to isWatched })
    }

    @Test
    fun setWatched_notPlanned_changesNothing() = runTest {
        assertFalse(editor.setWatched(talk.id, true))

        assertEquals(emptyMap(), repository.plan.first().picks)
        assertNull(editor.lastChange.first())
    }

    @Test
    fun undo_removedPickThatWasWatched_bringsBackBoth() = runTest {
        repository.setPick(talk.id, PickState.Going)
        repository.setWatched(talk.id, true)

        editor.remove(talk.id)
        assertEquals(emptySet(), repository.plan.first().decisions().watched)
        editor.undo()

        assertEquals(PickState.Going to true, repository.plan.first().picks.getValue(talk.id).run { state to isWatched })
    }

    @Test
    fun undo_markOfASessionRemovedElsewhere_leavesItOut() = runTest {
        repository.setPick(talk.id, PickState.Going)
        repository.setWatched(talk.id, true)
        editor.setWatched(talk.id, false)
        repository.setPick(talk.id, null)

        editor.undo()

        assertEquals(PlanDecisions(emptyMap(), emptyList(), emptySet()), repository.plan.first().decisions())
    }

    @Test
    fun undo_twoChanges_takesBackOnlyTheLast() = runTest {
        editor.toggle(talk, PickState.Going)
        editor.toggle(other, PickState.Going)
        editor.undo()

        assertEquals(PickState.Going, stateOf(talk.id))
        assertNull(stateOf(other.id))
    }

    @Test
    fun undo_planChangedElsewhere_takesBackOnlyTheOwnChange() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.setPick(other.id, PickState.Going)
        repository.dismiss("yoga")

        assertTrue(editor.undo())
        assertNull(stateOf(talk.id))
        assertEquals(PickState.Going, stateOf(other.id))
        assertEquals(setOf("yoga"), repository.plan.first().dismissed)
    }

    @Test
    fun undo_sameSessionChangedElsewhere_keepsThatChange() = runTest {
        editor.toggle(talk, PickState.Going)
        repository.setPick(talk.id, PickState.Maybe)
        editor.undo()

        assertEquals(PickState.Maybe, stateOf(talk.id))
    }

    @Test
    fun undo_anotherWriterAtTheSameTime_losesNothing() = runTest {
        editor.toggle(talk, PickState.Going)

        listOf(launch { editor.undo() }, launch { repository.setPick(other.id, PickState.Going) }).joinAll()

        assertNull(stateOf(talk.id))
        assertEquals(PickState.Going, stateOf(other.id))
    }

    @Test
    fun set_anotherWriterAtTheSameTime_isNotPartOfTheUndo() = runTest {
        listOf(launch { editor.set(talk, PickState.Going) }, launch { repository.setPick(other.id, PickState.Going) }).joinAll()
        editor.undo()

        assertNull(stateOf(talk.id))
        assertEquals(PickState.Going, stateOf(other.id))
    }

    @Test
    fun undo_severalChanges_goesBackOneByOne() = runTest {
        assertFalse(editor.canUndo.first())
        editor.set(talk, PickState.Going)
        editor.dismiss("yoga")
        editor.set(other, PickState.Maybe)

        assertTrue(editor.undo())
        assertNull(stateOf(other.id))
        assertTrue(editor.undo())
        assertEquals(emptySet(), repository.plan.first().dismissed)
        assertEquals(PickState.Going, stateOf(talk.id))
        assertTrue(editor.canUndo.first())
        assertTrue(editor.undo())
        assertNull(stateOf(talk.id))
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

        assertEquals(PickState.Going, stateOf(talk.id))
        editor.undo()
        assertNull(stateOf(talk.id))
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

        assertTrue(editor.turnDown(talk))
        assertEquals(PlanEdit.Dismissed, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(setOf(other.id), repository.plan.first().picks.keys)
        assertEquals(setOf(talk.repeatKey), repository.plan.first().dismissed)
        assertFalse(editor.turnDown(talk))

        editor.undo()
        assertEquals(PickState.Maybe, stateOf(talk.id))
        assertEquals(emptySet(), repository.plan.first().dismissed)
    }

    @Test
    fun showAgain_sessionTurnedDownLongAgo_canBeUndone() = runTest {
        repository.dismiss(talk.repeatKey)

        assertTrue(editor.showAgain(talk))
        assertEquals(PlanEdit.ShownAgain, assertIs<PickChange.Edited>(editor.lastChange.first()).edit)
        assertEquals(emptySet(), repository.plan.first().dismissed)

        editor.undo()
        assertEquals(setOf(talk.repeatKey), repository.plan.first().dismissed)
    }

    @Test
    fun everyPick_sessionThatWasTurnedDown_bringsItBackUntilUndone() = runTest {
        val picks = listOf<suspend () -> Unit>(
            { editor.set(talk, PickState.Maybe) },
            { editor.toggle(talk, PickState.Going) },
        )
        repository.dismiss(talk.repeatKey)

        picks.forEach { pick ->
            pick()
            assertEquals(emptySet(), repository.plan.first().dismissed)

            editor.undo()
            assertEquals(setOf(talk.repeatKey), repository.plan.first().dismissed)
            assertNull(stateOf(talk.id))
        }
    }

    @Test
    fun remove_repeatsTurnedDown_leavesThemOut() = runTest {
        editor.set(talk, PickState.Going)
        repository.dismiss(talk.repeatKey)

        editor.set(talk, null)

        assertEquals(setOf(talk.repeatKey), repository.plan.first().dismissed)
    }

    @Test
    fun everyEdit_storageFails_isReported() = runTest {
        val edits = listOf<suspend () -> Boolean>(
            { editor.set(talk, PickState.Going) },
            { editor.dismiss("yoga") },
            { editor.turnDown(talk) },
            { editor.showAgain(talk) },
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

        assertEquals(PickState.Going, stateOf(talk.id))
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
        assertNull(stateOf(talk.id))
        repository.isFailing = false
        editor.undo()
        assertNull(stateOf(talk.id))
    }

    @Test
    fun remove_storageFails_keepsThePick() = runTest {
        repository.setPick(talk.id, PickState.Going)
        repository.isFailing = true
        editor.remove(talk.id)

        assertIs<PickChange.Failed>(editor.lastChange.first())
        assertEquals(PickState.Going, stateOf(talk.id))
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
        assertEquals(PickState.Going, stateOf(talk.id))

        repository.isFailing = false
        editor.undo()
        assertNull(stateOf(talk.id))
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

    /** The screen is closed right after two taps. */
    @Test
    fun change_cancelledWhileItWaits_isStored() = runTest {
        val screen = launch {
            launch { editor.toggle(talk, PickState.Going) }
            launch { editor.toggle(other, PickState.Maybe) }
        }
        while (repository.calls == 0) yield()
        screen.cancelAndJoin()

        assertEquals(setOf(talk.id, other.id), repository.plan.first().picks.keys)
    }

    private suspend fun ownEntries(): List<PlanItem.Own> = repository.plan.first().own

    private suspend fun stateOf(id: SessionId): PickState? = repository.plan.first().picks[id]?.state
}

/** Passes everything on to [delegate], unless the device is told to fail. */
private class FailingPlanRepository(private val delegate: PlanRepository) : PlanRepository by delegate {
    var isFailing = false
    var calls = 0
        private set
    var writes = 0
        private set

    override suspend fun change(
        known: Collection<PlannedSession>,
        next: (PlanDecisions) -> PlanDecisions,
    ): PlanChange {
        calls++
        if (isFailing) throw StorageException(IllegalStateException("The test asked for it"))
        // A real device takes its time, so other calls get in between.
        yield()
        return delegate.change(known, next).also {
            if (!it.isEmpty) writes++
            yield()
        }
    }
}
