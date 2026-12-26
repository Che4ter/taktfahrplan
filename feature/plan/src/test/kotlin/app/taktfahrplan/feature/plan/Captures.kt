package app.taktfahrplan.feature.plan

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility

/** Takes a screenshot and checks its accessibility. */
@OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
internal fun ComposeContentTestRule.capture() {
    waitForIdle()
    onRoot().captureRoboImage()
    onRoot().checkRoboAccessibility(RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning))
}
