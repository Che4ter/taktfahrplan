package app.taktfahrplan.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class EmptyStateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clicks = mutableListOf<String>()

    @Test
    fun emptyState_buttons_leadOn() {
        show()

        composeRule.onNodeWithText("Reset").performClick()
        composeRule.onNodeWithText("Monday").performClick()

        assertEquals(listOf("Reset", "Monday"), clicks)
    }

    @Test
    fun emptyState_text_isAHeading() {
        show()

        composeRule.onNode(isHeading()).assertTextEquals("Nothing matches these filters.")
    }

    @Test
    fun emptyState_light() = capture()

    @Test
    @Config(qualifiers = "+night", fontScale = 2f)
    fun emptyState_fontScale200_dark() = capture()

    private fun capture() {
        show()
        composeRule.onRoot().captureRoboImage()
    }

    private fun show() = composeRule.setContent {
        TaktfahrplanTheme {
            Surface {
                Column {
                    EmptyState(TaktfahrplanIcons.Filter, "Nothing matches these filters.", hint = "There is something on these days.") {
                        EmptyStateButton("Monday", { clicks += "Monday" })
                        EmptyStateButton("Reset", { clicks += "Reset" }, isMain = true)
                    }
                }
            }
        }
    }
}
