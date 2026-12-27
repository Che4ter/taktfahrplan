package app.taktfahrplan

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.update.AppUpdates
import app.taktfahrplan.core.update.Offer
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.navigation.AppNavigation
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class GithubUpdatesTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val offer = Offer("0.0.6", size = 12_000_000, LocalizedText(de = "Erinnerungen", en = "Reminders"), isHidden = false)
    private val updates = OfferedUpdates(UpdateState(enabled = true, offer))

    @Test
    fun newVersion_isOnTheStartAndInTheSettingsOnly() {
        show()
        val notice = composeRule.onNodeWithText("New version 0.0.6 available")
        notice.assertIsDisplayed()

        composeRule.onNode(hasText("My day") and isSelectable()).performClick()
        notice.assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        notice.performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Look for updates").performScrollTo().assertIsDisplayed()
    }

    private fun show() {
        val container = AppContainer(FakeDataContainer(), FakeClock(), GithubUpdates(updates))
        composeRule.setContent { TaktfahrplanTheme { AppNavigation(container) } }
    }
}

/** Has something to offer and does nothing about it. */
private class OfferedUpdates(state: UpdateState) : AppUpdates {
    override val downloadPage = "https://example.org/releases"
    override val state = MutableStateFlow(state)

    override fun checkIfDue() = Unit

    override fun setEnabled(enabled: Boolean) = Unit

    override fun hideOffer() = Unit

    override fun update(allowMetered: Boolean) = Unit

    override fun cancel() = Unit

    override fun onReturnToApp() = Unit

    override fun onSystemScreenOpened(opened: Boolean) = Unit
}
