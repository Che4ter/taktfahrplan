package app.taktfahrplan.core.notifications

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Application
import android.content.Intent
import app.taktfahrplan.core.data.BackgroundSync
import app.taktfahrplan.core.data.DataContainer
import app.taktfahrplan.core.data.MediaSync
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeRecordingNews
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import org.robolectric.Shadows.shadowOf
import kotlin.random.Random

/** An app with its data in memory, whose visitor allows notifications. Its coroutines run when [scope] is told to. */
class TestApplication : Application(), NotificationsOwner {
    val scope = TestScope()
    val clock = FakeClock(at("12:00"))
    internal val talk = session("talk", "14:20")
    val schedule = FakeScheduleRepository(listOf(talk, session("late", "18:00")), rooms, clock)
    val data = InMemoryData(schedule, scope.backgroundScope, clock)

    override val notifications by lazy {
        NotificationsContainer(
            this,
            data,
            reminderStore(this, scope.backgroundScope),
            scope.backgroundScope,
            clock,
            openEvent = { id -> Intent("open").putExtra("id", id.value) },
            showWay = { way -> Intent("way").putExtra("target", way.target) },
            openPlan = { Intent("plan") },
            random = NoRandom,
        )
    }

    override fun onCreate() {
        super.onCreate()
        shadowOf(this).grantPermissions(POST_NOTIFICATIONS)
    }
}

class InMemoryData(override val scheduleRepository: FakeScheduleRepository, scope: CoroutineScope, clock: FakeClock) :
    DataContainer {
    override val planRepository = FakePlanRepository(scheduleRepository)
    override val settingsRepository = FakeSettingsRepository()
    override val positionRepository = FakePositionRepository(clock)
    override val mediaRepository = FakeMediaRepository(clock = clock)
    override val scheduleSync = ScheduleSync(scheduleRepository, scope, clock)
    override val mediaSync = MediaSync(mediaRepository, scheduleRepository, scope, clock)
    override val planNews = FakePlanNewsRepository()
    override val recordingNews = FakeRecordingNews()
    override val backgroundSync = BackgroundSync(scheduleSync, scheduleRepository, planRepository, mediaRepository, clock)
    override val whatsNext =
        WhatsNext(planRepository, scheduleRepository, positionRepository, clock, Dispatchers.Unconfined) { measured }
}

/** Always the lowest number, so that the tests know when the schedule is loaded. */
private object NoRandom : Random() {
    override fun nextBits(bitCount: Int): Int = 0
}
