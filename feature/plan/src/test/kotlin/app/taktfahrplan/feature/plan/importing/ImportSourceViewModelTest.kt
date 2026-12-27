package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.taktfahrplan.core.model.SharedSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class ImportSourceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val viewModel = ImportSourceViewModel(dispatcher)

    private val export = """{"lectures":[{"lecture_id":"6a1f","title":"Lego"}]}"""

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val state get() = viewModel.uiState.value

    @Test
    fun onContinue_textInTheField_isParsed() = runTest(dispatcher) {
        viewModel.text.setTextAndPlaceCursorAtEnd(export)
        viewModel.onContinue()
        runCurrent()

        assertEquals(listOf("Lego"), state.found?.sessions?.map { it.title })
        assertNull(state.problem)
    }

    @Test
    fun onPasted_text_waitsUntilItIsOpened() = runTest(dispatcher) {
        viewModel.onPasted(export)
        runCurrent()
        assertEquals(1, state.found?.sessions?.size)

        viewModel.onOpened()
        assertNull(state.found)
    }

    @Test
    fun onPasted_noText_saysSo() = runTest(dispatcher) {
        listOf(null, "", " \n").forEach {
            viewModel.onPasted(it)
            runCurrent()

            assertEquals(ImportSourceUiState(ImportProblem.EmptyClipboard), state)
        }
    }

    @Test
    fun onPasted_textWithoutEvents_saysSoAndOpensNothing() = runTest(dispatcher) {
        listOf("{\"lectures\":[", "Milk and bread").forEach {
            viewModel.onPasted(it)
            runCurrent()

            assertEquals(it, ImportSourceUiState(ImportProblem.NothingFound), state)
        }
    }

    /** The page for what was found names the limit. */
    @Test
    fun onPasted_tooLong_isPassedOn() = runTest(dispatcher) {
        viewModel.onPasted("a".repeat(1_000_001))
        runCurrent()

        assertEquals(SharedSessions.TooLong, state.found)
    }

    @Test
    fun onPasted_anotherOne_replacesTheOneStillBeingRead() = runTest(dispatcher) {
        viewModel.onPasted(export)
        viewModel.onPasted("Milk and bread")
        runCurrent()

        assertEquals(ImportSourceUiState(ImportProblem.NothingFound), state)
    }

    @Test
    fun onPasted_afterAProblem_takesItAway() = runTest(dispatcher) {
        viewModel.onPasted(null)
        viewModel.onPasted(export)
        runCurrent()

        assertNull(state.problem)
    }
}
