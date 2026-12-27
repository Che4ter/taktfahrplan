package app.taktfahrplan.feature.update

import app.taktfahrplan.core.update.UpdateState

sealed interface UpdateUiState {
    data object Loading : UpdateUiState

    data class Content(val updates: UpdateState) : UpdateUiState
}
