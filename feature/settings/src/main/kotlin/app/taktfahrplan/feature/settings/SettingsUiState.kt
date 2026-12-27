package app.taktfahrplan.feature.settings

import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode

sealed interface SettingsUiState {
    data object Loading : SettingsUiState

    data class Content(
        val language: AppLanguage,
        val colorMode: ColorMode,
        val appearance: Appearance,
        /** Set after a change could not be stored, until the screen has said so. */
        val saveFailed: Boolean = false,
    ) : SettingsUiState
}
