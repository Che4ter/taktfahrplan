package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.text.input.TextFieldState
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
    fun importSource_light() = capture()

    @Test
    @Config(qualifiers = "de-w360dp-h900dp-night-420dpi")
    fun importSource_germanDarkNothingFound() = capture("Milch und Brot", ImportProblem.NothingFound)

    @Test
    @Config(qualifiers = "de-w360dp-h1500dp-night-420dpi", fontScale = 2f)
    fun importSource_germanDarkFontScale200() = capture(problem = ImportProblem.EmptyClipboard)

    private fun capture(text: String = "", problem: ImportProblem? = null) {
        composeRule.setContent {
            TaktfahrplanTheme { ImportSourceScreen(TextFieldState(text), problem, onContinue = {}, onPaste = {}, onBack = {}) }
        }
        composeRule.capture()
    }
}
