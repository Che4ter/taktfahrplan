package app.taktfahrplan.feature.plan

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PlanItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h700dp-420dpi")
class OwnEntryFormTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val saved = mutableListOf<PlanItem.Own>()
    private val dinner = PlanItem.Own(1, "Dinner", berlin("27T18:00"), berlin("27T18:45"), fork.id)

    @Test
    fun ownEntryForm_light() = capture(dinner)

    @Test
    @Config(qualifiers = "+night")
    fun ownEntryForm_dark() = capture(dinner)

    @Test
    @Config(qualifiers = "de-w360dp-h740dp-420dpi")
    fun ownEntryForm_german() = capture(dinner)

    @Test
    @Config(qualifiers = "de-w360dp-h900dp-420dpi", fontScale = 2f)
    fun ownEntryForm_fontScale200() = capture(null)

    @Test
    fun ownEntryForm_timeAfterMidnight_staysInTheCongressDay() {
        show(dinner)
        composeRule.onNodeWithContentDescription("Start").assert(hasStateDescription("18:00")).performClick()
        composeRule.onNodeWithContentDescription("0 hours").performClick()
        composeRule.onNodeWithText("OK").performClick()

        composeRule.onNodeWithContentDescription("Start").assert(hasStateDescription("00:00"))
        composeRule.onNodeWithText("Save").performClick()
        assertEquals(berlin("28T00:00") to berlin("28T00:45"), saved.single().run { start to end })
    }

    private fun capture(entry: PlanItem.Own?) {
        show(entry)
        composeRule.capture()
    }

    private fun show(entry: PlanItem.Own?) = composeRule.setContent {
        TaktfahrplanTheme {
            Surface {
                val input = rememberOwnEntryInput(entry, berlin("27T18:00"))
                OwnEntryForm(input, entry?.id, CongressDay.Day1, listOf(fork, lab), onSave = saved::add, onDelete = {})
            }
        }
    }
}
