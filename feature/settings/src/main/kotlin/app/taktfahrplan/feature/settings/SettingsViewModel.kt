package app.taktfahrplan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The language comes from the system, everything else from the settings of the app. */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val languageSettings: LanguageSettings,
) : ViewModel() {
    private val language = MutableStateFlow(languageSettings.current())
    private val saveFailed = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> =
        combine(language, settingsRepository.settings, saveFailed) { language, settings, saveFailed ->
            SettingsUiState.Content(language, settings.colorMode, settings.appearance, saveFailed)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState.Loading)

    fun chooseLanguage(language: AppLanguage) {
        languageSettings.choose(language)
        refreshLanguage()
    }

    /** Asks the system again, because the language can also be changed in the system settings. */
    fun refreshLanguage() {
        language.value = languageSettings.current()
    }

    fun setColorMode(mode: ColorMode) = update { it.copy(colorMode = mode) }

    fun setAppearance(appearance: Appearance) = update { it.copy(appearance = appearance) }

    private fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch {
            try {
                settingsRepository.update(transform)
            } catch (_: StorageException) {
                saveFailed.value = true
            }
        }
    }

    fun onSaveFailedShown() {
        saveFailed.value = false
    }

    companion object {
        fun factory(
            settingsRepository: SettingsRepository,
            languageSettings: LanguageSettings,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(settingsRepository, languageSettings) }
        }
    }
}
