package app.taktfahrplan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

internal sealed interface LicensesUiState {
    data object Loading : LicensesUiState

    data class Content(val licenses: List<License>) : LicensesUiState
}

/** Reads the licenses with [read] on [dispatcher]. */
class LicensesViewModel(read: () -> List<License>, dispatcher: CoroutineDispatcher) : ViewModel() {
    internal val uiState: StateFlow<LicensesUiState> = flow { emit(LicensesUiState.Content(read())) }
        .flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.Lazily, LicensesUiState.Loading)

    companion object {
        fun factory(read: () -> List<License>): ViewModelProvider.Factory =
            viewModelFactory { initializer { LicensesViewModel(read, Dispatchers.IO) } }
    }
}
