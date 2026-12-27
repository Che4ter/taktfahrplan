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
import app.taktfahrplan.core.notifications.NotificationAccess
import app.taktfahrplan.core.notifications.NotificationPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The language and what notifications may do come from the system, everything else from the settings of the app. */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val languageSettings: LanguageSettings,
    private val notificationAccess: NotificationAccess,
) : ViewModel() {
    private val language = MutableStateFlow(languageSettings.current())
    private val notifications = MutableStateFlow(notificationAccess.current())
    private val saveFailed = MutableStateFlow(false)

    internal val uiState: StateFlow<SettingsUiState> =
        combine(
            language,
            settingsRepository.settings,
            notifications,
            saveFailed,
        ) { language, settings, notifications, saveFailed ->
            SettingsUiState.Content(
                language = language,
                colorMode = settings.colorMode,
                appearance = settings.appearance,
                reminders = settings.reminders,
                notifications = notifications,
                saveFailed = saveFailed,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState.Loading)

    fun chooseLanguage(language: AppLanguage) {
        languageSettings.choose(language)
        refresh()
    }

    /** Asks the system again, because the visitor can change all of it in the system settings. */
    fun refresh() {
        language.value = languageSettings.current()
        notifications.value = notificationAccess.current()
    }

    fun setColorMode(mode: ColorMode) = update { it.copy(colorMode = mode) }

    fun setAppearance(appearance: Appearance) = update { it.copy(appearance = appearance) }

    fun setReminders(wanted: Boolean) = update { it.copy(reminders = wanted) }

    fun openNotificationPage(page: NotificationPage) = notificationAccess.open(page)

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
            notificationAccess: NotificationAccess,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(settingsRepository, languageSettings, notificationAccess) }
        }
    }
}
