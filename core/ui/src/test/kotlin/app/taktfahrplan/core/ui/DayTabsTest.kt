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
}
