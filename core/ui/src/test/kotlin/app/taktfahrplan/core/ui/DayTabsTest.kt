package app.taktfahrplan.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.CongressDay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DayTabsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dayTabs_otherDayTapped_isSelected() {
        var day by mutableStateOf(CongressDay.Day1)
        composeRule.setContent { TaktfahrplanTheme { DayTabs(day, onSelect = { day = it }) } }
        composeRule.onNodeWithContentDescription("Sunday, December 27").assertIsSelected()

        composeRule.onNodeWithContentDescription("Tuesday, December 29").assertIsNotSelected().performClick()

        composeRule.onNodeWithContentDescription("Tuesday, December 29").assertIsSelected()
    }

    @Test
    fun dayTabs_hits_areReadOutForEveryDay() {
        composeRule.setContent {
            TaktfahrplanTheme { DayTabs(CongressDay.Day1, onSelect = {}, hits = mapOf(CongressDay.Day2 to 1)) }
        }

        composeRule.onNodeWithContentDescription("Sunday, December 27, 0 hits").assertIsSelected()
        composeRule.onNodeWithContentDescription("Monday, December 28, 1 hit").assertIsNotSelected()
    }

    @Test
    fun dayTabs_dayWithPicks_isMarkedAndReadOut() {
        composeRule.setContent {
            TaktfahrplanTheme {
                DayTabs(CongressDay.Day1, onSelect = {}, hits = null, marked = setOf(CongressDay.Day2))
            }
        }

        composeRule.onNodeWithContentDescription("Monday, December 28, with planned events").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Sunday, December 27").assertIsSelected()
    }
}
