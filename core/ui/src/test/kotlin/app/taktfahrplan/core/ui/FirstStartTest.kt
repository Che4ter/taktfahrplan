package app.taktfahrplan.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.SyncError
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
