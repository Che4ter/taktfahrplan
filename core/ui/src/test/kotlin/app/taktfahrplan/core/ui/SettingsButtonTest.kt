package app.taktfahrplan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** A top bar gives its buttons another colour than a row of chips. */
    @Test
    fun settingsButton_anyPlace_hasTheColourOfTheText() {
        var expected = Color.Unspecified
        composeRule.setContent {
            TaktfahrplanTheme {
                expected = MaterialTheme.colorScheme.onSurface
                CompositionLocalProvider(LocalContentColor provides Color.Magenta) {
                    Box(Modifier.background(Color.White)) { SettingsButton(onClick = {}) }
                }
            }
        }

        val image = composeRule.onNodeWithContentDescription("Settings").captureToImage().toPixelMap()
        assertTrue(image.buffer.any { it == expected.toArgb() })
    }
}
