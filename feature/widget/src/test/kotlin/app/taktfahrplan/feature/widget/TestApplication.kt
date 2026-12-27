package app.taktfahrplan.feature.widget

import android.app.Application
import android.content.Intent
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** An app with its data in memory. Its links open actions that say what they are for. */
class TestApplication : Application(), WidgetsOwner {
    val clock = FakeClock(at("27T13:00"))

    /** What goes by whenever the widgets look at the clock. */
    var timePerReading = Duration.ZERO
    val schedule = FakeScheduleRepository(testSessions, rooms, clock)
    val plan = FakePlanRepository(schedule)
    val position = FakePositionRepository(clock)
    val settings = FakeSettingsRepository()
    val remindersWorkedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    var process = Job()
        private set

    private var ofThisProcess: NextUpWidgets? = null

    // Not before the application has its context.
    override val widgets: NextUpWidgets
        get() = ofThisProcess ?: newWidgets().also { ofThisProcess = it }

    /** Everything is as after the start of a new process. */
    fun restart() {
        process.cancel()
        process = Job()
        ofThisProcess = null
    }

    override fun onCreate() {
        super.onCreate()
        WorkManagerTestInitHelper.initializeTestWorkManager(this, Configuration.Builder().build())
    }

    private fun newWidgets() = NextUpWidgets(
        context = this,
        whatsNext = WhatsNext(plan, schedule, position, clock, Dispatchers.Unconfined) { walking },
        settingsRepository = settings,
        remindersWorkedOut = remindersWorkedOut,
        clock = object : Clock {
            override fun now(): Instant = this@TestApplication.clock.now().also { this@TestApplication.clock.advanceBy(timePerReading) }
        },
        scope = CoroutineScope(process + Dispatchers.Unconfined),
        links = WidgetLinks(
            event = { Intent("event").putExtra("id", it.value) },
            plan = { Intent("plan") },
            now = { Intent("now") },
            schedule = { Intent("schedule") },
        ),
    )
}

internal val testTalk = session("talk", "27T14:20", "27T15:00", title = "Opening ceremony")
internal val testWorkshop = session("workshop", "27T15:00", "27T16:00", access, title = "Lockpicking for beginners")
internal val testLate = session("late", "27T20:00", "27T21:00", title = "Hacker Jeopardy")
internal val testSessions = listOf(testTalk, testWorkshop, testLate)
