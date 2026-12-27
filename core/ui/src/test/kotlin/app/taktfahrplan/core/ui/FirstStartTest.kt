package app.taktfahrplan.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.SyncError
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class FirstStartTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun firstStartFailed_everyError_saysWhy() {
        var error by mutableStateOf(SyncError.Offline)
        composeRule.setContent { TaktfahrplanTheme { FirstStartFailed(error, isRetrying = false, onRetry = {}) } }

        val reasons = mapOf(
            SyncError.Offline to "No connection",
            SyncError.Slow to "The connection is too slow",
            SyncError.Server to "The server does not answer",
            SyncError.Format to "The schedule could not be read",
            SyncError.Storage to "The schedule could not be stored on this device",
        )
        SyncError.entries.forEach {
            error = it
            composeRule.onNodeWithText(reasons.getValue(it)).assertIsDisplayed()
        }
    }

    @Test
    fun firstStartFailed_retry_waitsForTheAnswer() {
        var retries = 0
        var isRetrying by mutableStateOf(false)
        composeRule.setContent {
            TaktfahrplanTheme { FirstStartFailed(SyncError.Offline, isRetrying, onRetry = { retries++ }) }
        }
        composeRule.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)

        isRetrying = true
        composeRule.onNodeWithText("Loading the schedule").assertIsNotEnabled()
    }

    @Test
    fun scheduleLoading_afterAMoment_isShownAndReadOut() {
        composeRule.setContent { TaktfahrplanTheme { ScheduleLoading() } }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertDoesNotExist()

        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithContentDescription("Loading the schedule").assertIsDisplayed()
    }

    /** The text is there to be seen, and with the indicator it is read out only once. */
    @Test
    fun scheduleLoading_text_isBelowTheIndicatorAndKeepsItsPlace() {
        composeRule.setContent { TaktfahrplanTheme { ScheduleLoading(Modifier.testTag("loading")) } }
        composeRule.mainClock.autoAdvance = false
        val before = composeRule.onNodeWithTag("loading", useUnmergedTree = true).getBoundsInRoot()

        composeRule.mainClock.advanceTimeBy(300)

        assertEquals(before, composeRule.onNodeWithTag("loading", useUnmergedTree = true).getBoundsInRoot())
        val indicator = composeRule.onNodeWithContentDescription("Loading the schedule").getBoundsInRoot()
        assertTrue("Only $indicator of $before", before.bottom - indicator.bottom > 20.dp)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h200dp-420dpi")
    fun scheduleLoading_german() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TaktfahrplanTheme {
                Surface { ScheduleLoading(Modifier.fillMaxWidth().padding(24.dp)) }
            }
        }
        composeRule.mainClock.advanceTimeBy(300)

        composeRule.onRoot().captureRoboImage()
    }

    /** Every friend, and three moments on the way to the next one. */
    @Test
    @Config(qualifiers = "w360dp-h300dp-420dpi")
    fun loadingCitizen_everyStep() {
        composeRule.setContent {
            TaktfahrplanTheme {
                Surface {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        repeat(4) { friend ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0f, 0.17f, 0.55f, 0.68f, 0.8f).forEach { step -> LoadingCitizen({ friend + step }) }
                            }
                        }
                    }
                }
            }
        }

        composeRule.onRoot().captureRoboImage()
    }
}
