package app.taktfahrplan.core.ui

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.MediaState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MediaButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = shadowOf(RuntimeEnvironment.getApplication())
    private val recorded = MediaState.Recorded("https://media.ccc.de/v/40c3-talk")

    private fun show(state: MediaState, title: String? = null) = composeRule.setContent {
        TaktfahrplanTheme {
            val snackbars = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalUriHandler provides rememberReportingUriHandler(snackbars)) {
                Scaffold(snackbarHost = { SnackbarHost(snackbars) }) { MediaButton(state, Modifier.padding(it), title) }
            }
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun mediaButton_recorded_opensThePage() {
        show(recorded)
        composeRule.onNodeWithText("Aufzeichnung ansehen").performClick()

        val intent = application.nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://media.ccc.de/v/40c3-talk", intent.dataString)
    }

    @Test
    fun mediaButton_noAppForTheLink_saysSo() {
        application.checkActivities(true)
        show(recorded, title = "Lessons learned")

        composeRule.onNodeWithContentDescription("Watch recording, Lessons learned").performClick()
        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
    }

    @Test
    fun mediaButton_nothingToOpen_isMissing() {
        show(MediaState.RecordingPending)

        composeRule.onNode(hasClickAction()).assertDoesNotExist()
    }
}
