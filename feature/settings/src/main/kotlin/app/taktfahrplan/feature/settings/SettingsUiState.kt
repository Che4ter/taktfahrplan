package app.taktfahrplan.feature.settings

import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.notifications.NotificationState

internal sealed interface SettingsUiState {
    data object Loading : SettingsUiState

    data class Content(
        val language: AppLanguage,
        val colorMode: ColorMode,
        val appearance: Appearance,
        /** Whether the visitor wants reminders. They also need what [notifications] says about the system. */
        val reminders: Boolean,
        val notifications: NotificationState,
        /** What opens the links to events. */
        val linkOpener: LinkOpener,
        /** Set after a change could not be stored, until the screen has said so. */
        val saveFailed: Boolean = false,
    ) : SettingsUiState
}
