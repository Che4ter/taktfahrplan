package app.taktfahrplan.feature.update

import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.update.UpdateFailure
import app.taktfahrplan.core.update.UpdateSearch
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.core.update.UpdateStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateRoutesTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val updates = FakeAppUpdates()
    private val viewModel = UpdateViewModel(updates)
    private var atStart by mutableStateOf(true)

    private val activity
        get() = shadowOf(composeRule.activity)

    private fun showFrame() = composeRule.setContent {
        TaktfahrplanTheme { UpdateFrame(viewModel, atStart) { Text("Programme") } }
    }

    /** It scrolls in the settings too. */
    private fun showSettings() = composeRule.setContent {
        TaktfahrplanTheme { UpdateSettings(viewModel, Modifier.verticalScroll(rememberScrollState())) }
    }

    private fun click(text: String) = composeRule.onNodeWithText(text).performClick()

    private fun callsAfter(action: () -> Unit): List<String> {
        composeRule.waitForIdle()
        updates.calls.clear()
        action()
        composeRule.waitForIdle()
        return updates.calls.toList()
    }

    @Test
    fun updateFrame_newVersion_isBelowTheContentAndNotOverIt() {
        showFrame()

        val content = composeRule.onNodeWithText("Programme").assertIsDisplayed().getUnclippedBoundsInRoot()
        val notice = composeRule.onNodeWithText("New version 0.0.6 available").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(content.bottom <= notice.top)
    }

    @Test
    fun updateFrame_elsewhere_staysQuiet() {
        atStart = false
        showFrame()

        composeRule.onNodeWithText("New version 0.0.6 available").assertDoesNotExist()
        atStart = true
        composeRule.onNodeWithText("New version 0.0.6 available").assertIsDisplayed()
    }

    @Test
    fun updateFrame_nothingNewOrHidden_showsOnlyTheContent() {
        updates.state.value = UpdateState(enabled = true, offer = null)
        showFrame()
        composeRule.onNodeWithText("Update").assertDoesNotExist()

        updates.state.value = UpdateState(enabled = true, offer.copy(isHidden = true))
        composeRule.onNodeWithText("Update").assertDoesNotExist()

        updates.step(UpdateStep.Downloading(received = 1))
        composeRule.onNodeWithText("New version 0.0.6 available").assertIsDisplayed()
    }

    @Test
    fun updateFrame_buttons_askForWhatTheySay() {
        showFrame()
        assertEquals(listOf("hide"), callsAfter { click("Later") })
        assertEquals(listOf("update false"), callsAfter { click("Update") })

        updates.step(UpdateStep.NeedsMeteredConsent)
        assertEquals(listOf("update true"), callsAfter { click("Download anyway") })

        updates.step(UpdateStep.Downloading(received = 0))
        assertEquals(listOf("cancel"), callsAfter { click("Cancel") })

        updates.step(UpdateStep.Ready)
        assertEquals(listOf("install"), callsAfter { click("Install") })

        updates.step(UpdateStep.Failed(UpdateFailure.Offline))
        assertEquals(listOf("update false"), callsAfter { click("Try again") })
        assertEquals(listOf("cancel"), callsAfter { click("Close") })
    }

    @Test
    fun updateFrame_needsPermission_leadsToThePageOfThisApp() {
        updates.step(UpdateStep.NeedsPermission)
        showFrame()
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        assertEquals(listOf("opened true"), callsAfter { click("Open settings") })

        val page = checkNotNull(activity.nextStartedActivity)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, page.action)
        assertEquals("package:${composeRule.activity.packageName}", page.dataString)
    }

    @Test
    fun updateFrame_returnToTheApp_isReported() {
        showFrame()

        val calls = callsAfter {
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }

        assertEquals(listOf("return"), calls)
    }

    @Test
    fun updateFrame_androidAsks_opensTheQuestionOnce() {
        showFrame()

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()

        assertEquals("confirm", activity.nextStartedActivity?.action)
        assertNull(activity.nextStartedActivity)

        click("Continue")
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateFrame_androidAsksWhileTheVisitorIsElsewhere_waitsUntilTheReturn() {
        atStart = false
        showFrame()

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        atStart = true
        composeRule.waitForIdle()
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateSettings_androidAsks_opensTheQuestion() {
        updates.step(UpdateStep.Confirm(Intent("confirm")))
        showSettings()
        composeRule.waitForIdle()

        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateFrame_androidAsksInTheBackground_waitsForTheVisitor() {
        showFrame()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateSettings_hiddenVersion_isShownWithoutLater() {
        updates.state.value = UpdateState(enabled = true, offer.copy(isHidden = true))
        showSettings()

        composeRule.onNodeWithText("New version 0.0.6 available").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Later").assertDoesNotExist()
        assertEquals(listOf("update false"), callsAfter { composeRule.onNodeWithText("Update").performScrollTo().performClick() })
    }

    @Test
    fun updateSettings_searchNow_asksAndSaysHowItWent() {
        updates.state.value = UpdateState(enabled = true, offer = null)
        showSettings()
        assertEquals(listOf("search"), callsAfter { click("Search now") })

        updates.state.value = UpdateState(enabled = true, offer = null, search = UpdateSearch.Searching)
        composeRule.onNodeWithText("Searching").assertIsNotEnabled()

        updates.state.value = UpdateState(enabled = true, offer = null, search = UpdateSearch.UpToDate)
        composeRule.onNodeWithText("You have the newest version.").assertIsDisplayed()

        updates.state.value = UpdateState(enabled = true, offer = null, search = UpdateSearch.Failed)
        composeRule.onNodeWithText("GitHub does not answer. Try again later.").assertIsDisplayed()

        updates.state.value = UpdateState(enabled = true, offer = null, search = UpdateSearch.TestsFailed)
        composeRule.onNodeWithText("GitHub does not answer about test versions right now. Try again later.").assertIsDisplayed()
        assertEquals(listOf("search"), callsAfter { click("Search now") })
    }

    @Test
    fun updateSettings_turnedOffOrInstalling_hasNoSearch() {
        updates.state.value = UpdateState(enabled = false, offer = null)
        showSettings()
        composeRule.onNodeWithText("Search now").assertDoesNotExist()

        updates.state.value = UpdateState(enabled = true, offer, UpdateStep.Downloading(received = 1))
        composeRule.onNodeWithText("Search now").assertDoesNotExist()
    }

    @Test
    fun updateSettings_testVersions_areOffUntilTheVisitorWantsThem() {
        showSettings()

        composeRule.onNodeWithText("Test versions").assertIsOff()
        assertEquals(listOf("test versions true"), callsAfter { click("Test versions") })

        updates.state.value = UpdateState(enabled = true, offer.copy(versionName = "0.5.0-beta.1", isTest = true), testVersions = true)
        composeRule.onNodeWithText("Test versions").assertIsOn()
        composeRule.onNodeWithText("Test version 0.5.0-beta.1 available").performScrollTo().assertIsDisplayed()

        updates.state.value = UpdateState(enabled = false, offer = null)
        composeRule.onNodeWithText("Test versions").assertDoesNotExist()
    }

    @Test
    fun updateSettings_switch_turnsTheSearchOff() {
        showSettings()

        composeRule.onNodeWithText("Look for updates").assertIsOn()
        assertEquals(listOf("enabled false"), callsAfter { click("Look for updates") })
    }
}
