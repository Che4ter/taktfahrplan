package app.taktfahrplan.feature.plan.importing

import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.feature.plan.capture
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ImportSourceScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun importSource_light() = capture(problem = null)

    @Test
    @Config(qualifiers = "de-w360dp-h900dp-night-420dpi", fontScale = 2f)
    fun importSource_germanDarkFontScale200() = capture(ImportProblem.Unreadable)

    private fun capture(problem: ImportProblem?) {
        composeRule.setContent {
            TaktfahrplanTheme { ImportSourceScreen(problem, onChooseFile = {}, onPaste = {}, onBack = {}) }
        }
        composeRule.capture()
    }
}
