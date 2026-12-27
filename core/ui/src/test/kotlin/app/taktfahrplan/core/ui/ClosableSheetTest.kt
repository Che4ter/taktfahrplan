package app.taktfahrplan.core.ui

import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class ClosableSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var registry by mutableStateOf<SaveableStateRegistry?>(SaveableStateRegistry(null) { true })
    private var choices = 0

    @Test
    fun sheet_restoredWhileOpen_staysOpen() {
        show()

        restore()

        composeRule.onNodeWithText("Choose").assertIsDisplayed()
    }

    @Test
    fun sheet_restoredWhileItLeavesAfterAChoice_isGone() {
        show()

        restoreWhileLeaving { composeRule.onNodeWithText("Choose").performClick() }

        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(1, choices)
    }

    @Test
    fun sheet_restoredWhileItLeavesAfterBack_isGone() {
        show()

        restoreWhileLeaving {
            composeRule.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        }

        composeRule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun sheet_openedAgainAfterThat_opens() {
        show()
        restoreWhileLeaving { composeRule.onNodeWithText("Choose").performClick() }

        composeRule.onNodeWithText("Open").performClick()

        composeRule.onNodeWithText("Choose").assertIsDisplayed()
    }

    private fun show() {
        composeRule.setContent {
            registry?.let { CompositionLocalProvider(LocalSaveableStateRegistry provides it) { Screen() } }
        }
        composeRule.waitForIdle()
    }

    private fun restoreWhileLeaving(leave: () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        leave()
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNode(isDialog()).assertExists()
        restore()
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    /** Like a rotation, which waits for no animation. The restored states are copies, as they are out of a parcel. */
    private fun restore() {
        val saved = composeRule.runOnUiThread { checkNotNull(registry).performSave() }.mapValues { (_, values) ->
            values.map { if (it is MutableState<*>) mutableStateOf(it.value) else it }
        }
        registry = null
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNode(isDialog()).assertDoesNotExist()
        registry = SaveableStateRegistry(saved) { true }
    }

    @Composable
    private fun Screen() = TaktfahrplanTheme {
        var isOpen by rememberSaveable { mutableStateOf(true) }
        Button({ isOpen = true }) { Text("Open") }
        if (isOpen) {
            val sheet = rememberClosableSheet()
            ContentSheet(sheet, onClosed = { isOpen = false }) {
                Button(
                    onClick = {
                        sheet.close {
                            isOpen = false
                            choices++
                        }
                    },
                    modifier = Modifier.height(300.dp),
                ) { Text("Choose") }
            }
        }
    }
}
