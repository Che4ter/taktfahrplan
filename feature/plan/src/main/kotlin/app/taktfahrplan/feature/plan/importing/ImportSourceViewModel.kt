package app.taktfahrplan.feature.plan.importing

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.taktfahrplan.core.data.parseSharedSessions
import app.taktfahrplan.core.model.SharedSessions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [found] waits here until the screen for it is open. It is never saved, only what the import screen needs of it. */
internal data class ImportSourceUiState(val problem: ImportProblem? = null, val found: SharedSessions? = null)

internal enum class ImportProblem { EmptyClipboard, NothingFound }

/** Takes a text from the visitor and finds the sessions in it. */
class ImportSourceViewModel(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) : ViewModel() {
    /** Here and not in the saved state, because a long text is more than the system takes there. */
    internal val text = TextFieldState()

    private val state = MutableStateFlow(ImportSourceUiState())
    internal val uiState: StateFlow<ImportSourceUiState> = state.asStateFlow()

    private var reading: Job? = null

    /** Looks for sessions in what is in the field. */
    internal fun onContinue() = take(text.text.toString())

    /** Looks for sessions in what the clipboard holds. */
    internal fun onPasted(text: String?) {
        if (text.isNullOrBlank()) {
            reading?.cancel()
            state.value = ImportSourceUiState(ImportProblem.EmptyClipboard)
        } else {
            take(text)
        }
    }

    internal fun onOpened() = state.update { it.copy(found = null) }

    /** Only the latest text counts. */
    private fun take(text: String) {
        reading?.cancel()
        state.value = ImportSourceUiState()
        reading = viewModelScope.launch {
            val found = withContext(dispatcher) { parseSharedSessions(text) }
            // The visitor stays where another text can go in.
            state.value = if (found == SharedSessions.None) ImportSourceUiState(ImportProblem.NothingFound) else ImportSourceUiState(found = found)
        }
    }
}
