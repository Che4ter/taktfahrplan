package app.taktfahrplan.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
class LicensesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val licenses = listOf(
        License("Example License 2.0", listOf("org.example:one 1.0", "org.example:two 2.0"), listOf("First.", "Second.")),
        License("Other License", listOf("org.example:three 3.0"), listOf("Third.")),
    )

    @Test
    fun licensesScreen_content_listsLibrariesAndTexts() {
        show(LicensesUiState.Content(licenses))

        licenses.flatMap { listOf(it.name) + it.libraries + it.text }.forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        composeRule.onRoot().captureRoboImage()
    }

    @Test
    fun licensesScreen_back_goesBackEvenWhileLoading() {
        var back = 0
        show(LicensesUiState.Loading, onBack = { back++ })

        composeRule.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, back)
    }

    @Test
    fun parseLicenses_fileOfTheBuild_isRead() {
        val json = """[{"name":"Example License 2.0","libraries":["org.example:one 1.0","org.example:two 2.0"],""" +
            """"text":["First.","Second."]},{"name":"Other License","libraries":["org.example:three 3.0"],"text":["Third."]}]"""

        assertEquals(licenses, parseLicenses(json))
    }

    private fun show(uiState: LicensesUiState, onBack: () -> Unit = {}) =
        composeRule.setContent { TaktfahrplanTheme { LicensesScreen(uiState, onBack) } }
}
