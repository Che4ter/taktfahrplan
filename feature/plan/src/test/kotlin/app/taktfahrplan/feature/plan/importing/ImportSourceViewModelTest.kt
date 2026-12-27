package app.taktfahrplan.feature.plan.importing

import android.net.Uri
import app.taktfahrplan.core.model.SharedSessions
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
@RunWith(RobolectricTestRunner::class)
class ImportSourceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val files = mutableMapOf<Uri, CompletableDeferred<ImportFile>>()
    private val viewModel = ImportSourceViewModel({ files.getValue(it).await() }, dispatcher)

    private val export = """{"lectures":[{"lecture_id":"6a1f","title":"Lego"}]}"""

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private fun file(name: String, content: ImportFile? = null): Uri {
        val uri = Uri.parse("content://org.example.files/$name")
        files[uri] = CompletableDeferred<ImportFile>().apply { if (content != null) complete(content) }
        return uri
    }

    private val state get() = viewModel.uiState.value

    @Test
    fun onFile_export_isParsed() = runTest(dispatcher) {
        viewModel.onFile(file("a", ImportFile.Text(export)))
        runCurrent()

        assertEquals(listOf("Lego"), state.found?.sessions?.map { it.title })
        assertNull(state.problem)
    }

    @Test
    fun onFile_emptyOrBroken_findsNothing() = runTest(dispatcher) {
        listOf("", "{\"lectures\":[", "Milk and bread").forEach { text ->
            viewModel.onFile(file("a", ImportFile.Text(text)))
            runCurrent()

            assertEquals(text, SharedSessions.None, state.found)
            viewModel.onOpened()
        }
    }

    @Test
    fun onFile_tooLargeOrUnreadable_saysSoAndOpensNothing() = runTest(dispatcher) {
        listOf(ImportFile.TooLarge to ImportProblem.TooLarge, ImportFile.Unreadable to ImportProblem.Unreadable)
            .forEach { (file, problem) ->
                viewModel.onFile(file("a", file))
                runCurrent()

                assertEquals(problem, state.problem)
                assertNull(state.found)
            }
    }

    /** The reading goes on while the activity is created anew, and nothing but the result waits for the screen. */
    @Test
    fun onFile_answeredLater_keepsTheResultUntilItIsOpened() = runTest(dispatcher) {
        val slow = file("slow")
        viewModel.onFile(slow)
        runCurrent()
        assertNull(state.found)

        files.getValue(slow).complete(ImportFile.Text(export))
        runCurrent()
        assertEquals(1, state.found?.sessions?.size)

        viewModel.onOpened()
        assertNull(state.found)
    }

    @Test
    fun onFile_anotherOne_replacesTheOneStillBeingRead() = runTest(dispatcher) {
        val slow = file("slow")
        viewModel.onFile(slow)
        runCurrent()
        viewModel.onFile(file("fast", ImportFile.Text("")))
        files.getValue(slow).complete(ImportFile.Text(export))
        runCurrent()

        assertEquals(SharedSessions.None, state.found)
    }

    @Test
    fun onPasted_text_isParsed() = runTest(dispatcher) {
        viewModel.onPasted(export)
        runCurrent()

        assertEquals(1, state.found?.sessions?.size)
    }

    @Test
    fun onPasted_noText_saysSo() = runTest(dispatcher) {
        listOf(null, "", " \n").forEach {
            viewModel.onPasted(it)
            runCurrent()

            assertEquals(ImportProblem.NoText, state.problem)
            assertNull(state.found)
        }
    }

    @Test
    fun onFile_afterAProblem_takesItAway() = runTest(dispatcher) {
        viewModel.onPasted(null)
        viewModel.onFile(file("a", ImportFile.Text(export)))
        runCurrent()

        assertNull(state.problem)
    }
}
