package app.taktfahrplan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import app.taktfahrplan.core.testing.FakeMediaRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
