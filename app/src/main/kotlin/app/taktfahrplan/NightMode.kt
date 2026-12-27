package app.taktfahrplan

import android.app.UiModeManager
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Passes the appearance in [settings] on to the system, which changes the configuration of the app and recreates its
 * activities. Everything visible follows that configuration: the theme, the system bars, dialogs and resources.
 *
 * The system also keeps the mode for the splash screen of the next start, but it cannot be asked for it. So the settings
 * decide, and the system hears of them again at each start, for example after a transfer to a new device.
 */
internal suspend fun UiModeManager.follow(settings: Flow<Settings>) {
    settings.map { it.appearance }.distinctUntilChanged().collect { setApplicationNightMode(nightModeOf(it)) }
}

private fun nightModeOf(appearance: Appearance): Int = when (appearance) {
    // For a single app this mode means no mode of its own, not a change by the time of day.
    Appearance.System -> UiModeManager.MODE_NIGHT_AUTO
    Appearance.Light -> UiModeManager.MODE_NIGHT_NO
    Appearance.Dark -> UiModeManager.MODE_NIGHT_YES
}
