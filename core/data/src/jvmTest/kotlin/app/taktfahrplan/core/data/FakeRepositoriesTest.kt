package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.core.testing.dismiss
import app.taktfahrplan.core.testing.setPick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** The fakes other modules test with behave like the real repositories. */
class FakeRepositoriesTest : RepositoryContract() {
    override fun TestScope.newInstallation(): Subject = object : Subject {
        override val schedule = FakeScheduleRepository(clock = clock)
        override val plan = FakePlanRepository(schedule)
        override val requests get() = schedule.syncCount

        override fun serve(sessions: List<Session>, rooms: List<Room>, duration: Duration) {
            schedule.syncError = null
            schedule.syncDuration = duration
            schedule.serve(sessions, rooms.associateBy { it.id })
        }

        override fun failWith(error: SyncError, duration: Duration) {
            schedule.syncError = error
            schedule.syncDuration = duration
        }
    }

    @Test
    fun fakeSchedule_congressSessions_isLoaded() = runTest {
        val schedule = FakeScheduleRepository(congressSessions(), congressRooms())

        assertEquals(1135, schedule.sessions.first().size)
        assertEquals(55, schedule.rooms.first().size)
        assertNotNull(schedule.syncState.first().lastSuccess)
    }

    @Test
    fun fakePlan_failing_throwsAndKeepsPlan() = runTest {
        val plan = FakePlanRepository(FakeScheduleRepository(congressSessions()))
        plan.dismiss("lego")
        plan.failing = true

        assertFailsWith<StorageException> { plan.setPick(congressSessions().first().id, PickState.Going) }

        assertEquals(setOf("lego"), plan.plan.first().dismissed)
        assertEquals(emptyMap(), plan.plan.first().picks)
    }

    @Test
    fun fakeSettings_update_changesSettings() = runTest {
        checkSettings(FakeSettingsRepository())
    }

    @Test
    fun fakePosition_changes_areKept() = runTest {
        checkPosition(FakePositionRepository())
    }
}
