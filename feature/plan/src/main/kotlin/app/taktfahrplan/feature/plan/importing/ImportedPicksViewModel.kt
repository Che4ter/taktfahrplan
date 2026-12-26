package app.taktfahrplan.feature.plan.importing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.ImportedPicks
import app.taktfahrplan.core.data.PlanImport
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The last import, for as long as it can be undone. */
class ImportedPicksViewModel(private val planImport: PlanImport) : ViewModel() {
    internal val lastImport: StateFlow<ImportedPicks?> =
        planImport.lastImport.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    internal fun undo() {
        viewModelScope.launch { planImport.undo() }
    }

    internal fun onShown(import: ImportedPicks) = planImport.forget(import)

    companion object {
        fun factory(planImport: PlanImport): ViewModelProvider.Factory = viewModelFactory {
            initializer { ImportedPicksViewModel(planImport) }
        }
    }
}
