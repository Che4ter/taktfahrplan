package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.first
import kotlin.test.assertEquals

/** What [SettingsRepository] promises. [repository] must be new. */
internal suspend fun checkSettings(repository: SettingsRepository) {
    assertEquals(
        Settings(
            colorMode = ColorMode.Kind,
            reminders = true,
            positioning = false,
            assistant = false,
            swipeHintShown = false,
            longPressHintShown = false,
        ),
        repository.settings.first(),
    )

    repository.update { it.copy(colorMode = ColorMode.Track, reminders = false) }
    repository.update { it.copy(positioning = true, assistant = true) }
    repository.update { it.copy(swipeHintShown = true) }
    repository.update { it.copy(longPressHintShown = true) }

    assertEquals(changedSettings, repository.settings.first())
}

/** What [checkSettings] leaves behind. */
internal val changedSettings = Settings(
    ColorMode.Track,
    reminders = false,
    positioning = true,
    assistant = true,
    swipeHintShown = true,
    longPressHintShown = true,
)
