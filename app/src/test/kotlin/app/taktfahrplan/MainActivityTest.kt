package app.taktfahrplan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.taktfahrplan.core.testing.FakeMediaRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_launch_showsNow() {
        composeRule.onNode(isScreen("Now")).assertIsDisplayed()
    }

    @Test
    fun mainActivity_visibleAndRotated_loadsStreamsOnce() {
        val media = (composeRule.activity.application as TestApplication).container.data.mediaRepository as FakeMediaRepository
        assertEquals(1, media.streamsRequests)

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertEquals(1, media.streamsRequests)
    }
}
