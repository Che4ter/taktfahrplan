package app.taktfahrplan

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.work.CoroutineWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import app.taktfahrplan.feature.widget.NextUpWidgetReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ID = 7

/** The widget of the whole app: it is in the manifest, it follows the plan, and it leads to the right screens. */
@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application: TestApplication = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock()
    private val talk = session("talk", title = "Hacking trains").let {
        it.copy(start = clock.now() + 5.hours, end = clock.now() + 6.hours)
    }
    private val schedule = FakeScheduleRepository(listOf(talk), mapOf(fork.id to fork), clock)
    private val manager = AppWidgetManager.getInstance(application)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
        application.container = AppContainer(FakeDataContainer(schedule, clock), clock)
    }

    @Test
    fun widget_changeFoundInTheBackground_isShown() =
        assertShowsChangeFoundBy(TestListenableWorkerBuilder<ScheduleSyncWorker>(application).build())

    @Test
    fun widget_changeFoundForAReminder_isShown() =
        assertShowsChangeFoundBy(TestListenableWorkerBuilder<ReminderSyncWorker>(application, inputDataFor(5.minutes)).build())

    private fun assertShowsChangeFoundBy(worker: CoroutineWorker) {
        runBlocking { application.container.data.planRepository.setPick(talk.id, PickState.Going) }
        place()

        schedule.serve(listOf(talk.copy(title = "Hacking trams")))
        clock.advanceBy(1.hours)
        runBlocking { worker.doWork() }

        assertShows("Hacking trams")
    }

    @Test
    fun intentsOfTheWidget_openTheirScreens() {
        val screens = listOf(
            scheduleIntent(application) to "Schedule",
            planIntent(application) to "My day",
            nowIntent(application) to "Now",
        )
        screens.forEach { (intent, title) ->
            val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
            composeRule.waitUntil(5_000) { composeRule.onAllNodes(isScreen(title)).fetchSemanticsNodes().isNotEmpty() }
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun nowIntent_whileAnEventIsOpen_returnsToNow() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, eventIntent(application, talk.id)).setup()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Hacking trains")).fetchSemanticsNodes().isNotEmpty() }

        activity.newIntent(nowIntent(application))

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(isScreen("Now")).fetchSemanticsNodes().isNotEmpty() }
        activity.pause().stop().destroy()
    }

    @Test
    fun widgetReceiver_isDeclaredForTheLauncher() {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(application.packageName)

        val receivers = application.packageManager.queryBroadcastReceivers(intent, 0)

        assertEquals(listOf(NextUpWidgetReceiver::class.java.name), receivers.map { it.activityInfo.name })
    }

    /** Without following the plan, so that only the worker can draw it. */
    private fun place() {
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(application, NextUpWidgetReceiver::class.java)
            minWidth = 170
            minHeight = 110
        }
        shadowOf(manager).addBoundWidget(ID, info)
    }

    private fun assertShows(title: String) {
        runBlocking {
            withTimeoutOrNull(5.seconds) {
                while (title !in texts()) {
                    shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
                    delay(20.milliseconds)
                }
            }
        }
        assertTrue("No $title in ${texts()}", title in texts())
    }

    private fun texts() = shadowOf(manager).getViewFor(ID)?.all().orEmpty().filterIsInstance<TextView>().map { it.text.toString() }

    private fun View.all(): List<View> =
        listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()
}
