package app.taktfahrplan.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.update.AppUpdates
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The update itself belongs to the app and goes on without this. */
class UpdateViewModel(private val updates: AppUpdates) : ViewModel() {
    internal val uiState: StateFlow<UpdateUiState> = updates.state
        .map(UpdateUiState::Content)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UpdateUiState.Loading)

    fun setEnabled(enabled: Boolean) = updates.setEnabled(enabled)

    fun setTestVersions(wanted: Boolean) = updates.setTestVersions(wanted)

    fun searchNow() = updates.searchNow()

    fun hide() = updates.hideOffer()

    fun update(allowMetered: Boolean) = updates.update(allowMetered)

    fun install() = updates.install()

    fun cancel() = updates.cancel()

    fun onReturnToApp() = updates.onReturnToApp()

    fun onSystemScreenOpened(opened: Boolean) = updates.onSystemScreenOpened(opened)

    companion object {
        fun factory(updates: AppUpdates): ViewModelProvider.Factory =
            viewModelFactory { initializer { UpdateViewModel(updates) } }
    }
}
