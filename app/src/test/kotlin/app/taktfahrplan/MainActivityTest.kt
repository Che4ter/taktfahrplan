package app.taktfahrplan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakePlanNewsRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val data
        get() = (composeRule.activity.application as TestApplication).container.data

    private val schedule
        get() = data.scheduleRepository as FakeScheduleRepository

    @Test
    fun mainActivity_launch_showsNow() {
        composeRule.onNode(isScreen("Now")).assertIsDisplayed()
    }

    /** The system measures the start until then. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-420dpi")
    fun mainActivity_firstScheduleOnTheScreen_isFullyDrawn() {
        composeRule.waitForIdle()
        draw()
        assertFalse(shadowOf(composeRule.activity).reportFullyDrawn)

        schedule.syncError = null
        schedule.serve(listOf(session("talk", start = "27T12:10")))
        runBlocking { schedule.sync() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Session talk").fetchSemanticsNodes().isNotEmpty()
        }
        draw()

        assertTrue(shadowOf(composeRule.activity).reportFullyDrawn)
    }

    /** The report waits for the next frame, and below Android 17 Robolectric gives a window none by itself. */
    private fun draw() = composeRule.runOnUiThread { composeRule.activity.window.decorView.viewTreeObserver.dispatchOnDraw() }

    @Test
    fun mainActivity_visibleAndRotated_loadsStreamsOnce() {
        val media = data.mediaRepository as FakeMediaRepository
        assertEquals(1, media.streamsRequests)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertEquals(1, media.streamsRequests)
    }

    @Test
    fun mainActivity_rotated_doesNotSyncAgain() {
        // The first sync fails, so nothing but the rotation speaks against a second one.
        assertEquals(1, schedule.syncCount)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertEquals(1, schedule.syncCount)
    }

    @Test
    fun mainActivity_backAtOnce_syncs() {
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(2, schedule.syncCount)

        composeRule.activityRule.scenario.recreate()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(3, schedule.syncCount)
    }

    @Test
    fun mainActivity_backInTheApp_letsTheMediaTryAgain() {
        val media = data.mediaRepository as FakeMediaRepository
        assertEquals(1, media.openings)

        composeRule.activityRule.scenario.recreate()
        assertEquals(1, media.openings)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(2, media.openings)
    }

    @Test
    fun mainActivity_changeOnTheScreen_countsAsShown() {
        val news = data.planNews as FakePlanNewsRepository
        val onScreen = cancelled("a")
        news.report(listOf(onScreen))
        composeRule.waitUntil(timeoutMillis = 5_000) { news.shown == setOf(onScreen) }

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        val hidden = cancelled("b")
        news.report(listOf(onScreen, hidden))
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()
        assertEquals(setOf(onScreen), news.shown)

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { news.shown == setOf(onScreen, hidden) }
    }

    private fun cancelled(id: String) = UnseenChange(PlanChange.Cancelled(SessionId(id), "Title of $id"), oldRoom = null)
}
