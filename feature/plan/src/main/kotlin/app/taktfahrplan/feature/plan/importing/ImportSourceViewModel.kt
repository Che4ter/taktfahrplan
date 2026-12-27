package app.taktfahrplan.feature.plan.importing

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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

internal enum class ImportProblem { TooLarge, Unreadable, NoText }

/** Takes a file or a text from the visitor and finds the sessions in it. */
class ImportSourceViewModel(
    private val read: suspend (Uri) -> ImportFile,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val state = MutableStateFlow(ImportSourceUiState())
    internal val uiState: StateFlow<ImportSourceUiState> = state.asStateFlow()

    private var reading: Job? = null

    internal fun onFile(uri: Uri) = take { read(uri) }

    internal fun onPasted(text: String?) {
        if (text.isNullOrBlank()) fail(ImportProblem.NoText) else take { ImportFile.Text(text) }
    }

    /** There is no app on the phone to choose a file with. */
    internal fun onNoPicker() = fail(ImportProblem.Unreadable)

    internal fun onOpened() = state.update { it.copy(found = null) }

    private fun fail(problem: ImportProblem) {
        reading?.cancel()
        state.value = ImportSourceUiState(problem)
    }

    /** Only the latest of what the visitor chose counts. */
    private fun take(source: suspend () -> ImportFile) {
        reading?.cancel()
        state.value = ImportSourceUiState()
        reading = viewModelScope.launch {
            state.value = when (val file = source()) {
                is ImportFile.Text ->
                    ImportSourceUiState(found = withContext(dispatcher) { parseSharedSessions(file.text) })
                ImportFile.TooLarge -> ImportSourceUiState(ImportProblem.TooLarge)
                ImportFile.Unreadable -> ImportSourceUiState(ImportProblem.Unreadable)
            }
        }
    }

    companion object {
        /** Reads files with the rights of the app of this [context]. */
        fun factory(context: Context): ViewModelProvider.Factory {
            val application = context.applicationContext
            return viewModelFactory { initializer { ImportSourceViewModel(application::readImportFile) } }
        }
    }
}
