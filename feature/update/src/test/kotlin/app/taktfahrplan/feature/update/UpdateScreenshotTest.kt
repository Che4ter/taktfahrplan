package app.taktfahrplan.feature.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.update.UpdateFailure
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.core.update.UpdateStep
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class UpdateScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val actions = UpdateActions({}, {}, {}, {}, {})
    private val downloading = UpdateStep.Downloading(received = 5_100_000)

    @Test
    fun updateFrame_light() = capture { Frame(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "+de-night")
    fun updateFrame_germanDark() = capture { Frame(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun updateFrame_germanFontScale200() = capture { Frame(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "+de")
    fun updateFrame_downloadingGerman() = capture { Frame(downloading) }

    @Test
    @Config(qualifiers = "+night")
    fun updateFrame_failedDark() = capture { Frame(UpdateStep.Failed(UpdateFailure.Intercepted)) }

    @Test
    fun updateNotice_everyStep_light() = capture(checkAccessibility = false) { EveryStep() }

    @Test
    @Config(qualifiers = "de-w360dp-h3000dp-420dpi", fontScale = 2f)
    fun updateNotice_everyStep_germanFontScale200() = capture(checkAccessibility = false) { EveryStep() }

    @Test
    @Config(qualifiers = "+de")
    fun updateSettings_german() = capture { UpdateSettings(UpdateState(enabled = true, offer), {}, {}, {}, actions) }

    @Test
    @Config(qualifiers = "+de-night")
    fun updateSettings_testVersion_germanDark() = capture {
        val test = offer.copy(versionName = "0.5.0-beta.1", isTest = true)
        UpdateSettings(UpdateState(enabled = true, test, testVersions = true), {}, {}, {}, actions)
    }

    @Composable
    private fun Frame(step: UpdateStep) =
        UpdateFrame(UpdateState(enabled = true, offer, step), actions, onHide = {}, Modifier.fillMaxSize()) { Text("Programme") }

    @Composable
    private fun EveryStep() = Column(Modifier.verticalScroll(rememberScrollState())) {
        listOf(
            UpdateStep.NeedsPermission,
            UpdateStep.NeedsMeteredConsent,
            downloading,
            UpdateStep.Ready,
            UpdateStep.Failed(UpdateFailure.Untrusted),
            UpdateStep.Failed(UpdateFailure.Storage),
        ).forEach {
            UpdateNotice(offer, it, actions)
            HorizontalDivider()
        }
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(checkAccessibility: Boolean = true, content: @Composable () -> Unit) {
        composeRule.setContent { TaktfahrplanTheme { Surface(content = content) } }
        composeRule.onRoot().captureRoboImage()
        // Several notices at once have the same buttons, which the check would report.
        if (!checkAccessibility) return
        composeRule.onRoot().checkRoboAccessibility(RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning))
    }
}
