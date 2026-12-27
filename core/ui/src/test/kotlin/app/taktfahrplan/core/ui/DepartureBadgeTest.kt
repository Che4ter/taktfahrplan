package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.Departure
import com.github.takahirom.roborazzi.captureRoboImage
import kotlin.time.Duration.Companion.minutes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class DepartureBadgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun badge_estimatedWalk_isReadOutAsOne() {
        show()

        composeRule.onNodeWithContentDescription("Leave in about 1 hour, 5 minutes").assertExists()
        composeRule.onNodeWithContentDescription("Started 3 minutes ago").assertExists()
    }

    @Test
    fun badge_small() = capture()

    @Test
    @Config(qualifiers = "de-w411dp-h1000dp-420dpi")
    fun badge_small_german() = capture()

    @Test
    @Config(qualifiers = "de-w411dp-h1600dp-420dpi", fontScale = 2f)
    fun badge_small_germanFontScale200() = capture()

    private fun capture() {
        show()
        composeRule.onRoot().captureRoboImage()
    }

    private fun show() = composeRule.setContent {
        TaktfahrplanTheme {
            Column(Modifier.background(TaktfahrplanTheme.colors.plan).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                listOf(
                    Departure.StartsIn(140.minutes),
                    Departure.LeaveIn(65.minutes),
                    Departure.LeaveIn(6.minutes),
                    Departure.LeaveNow,
                    Departure.Running(3.minutes),
                    Departure.Running(0.minutes),
                ).forEachIndexed { index, departure ->
                    WithDepartureBadge(departure, isWalkEstimate = index == 1, small = true) { Text("Title", it) }
                }
            }
        }
    }
}
