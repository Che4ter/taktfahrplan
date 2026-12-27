package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.first
import kotlin.test.assertEquals

/** What [SettingsRepository] promises. [repository] must be new. */
internal suspend fun checkSettings(repository: SettingsRepository) {
    assertEquals(
        Settings(
            colorMode = ColorMode.Kind,
            appearance = Appearance.System,
            reminders = true,
            positioning = false,
            assistant = false,
            scheduleView = ScheduleView.Calendar,
            swipeHintShown = false,
            longPressHintShown = false,
        ),
        repository.settings.first(),
    )

    repository.update { it.copy(colorMode = ColorMode.Track, reminders = false) }
    repository.update { it.copy(appearance = Appearance.Dark) }
    repository.update { it.copy(positioning = true, assistant = true, scheduleView = ScheduleView.List) }
    repository.update { it.copy(swipeHintShown = true) }
    repository.update { it.copy(longPressHintShown = true) }

    assertEquals(changedSettings, repository.settings.first())
}

/** What [checkSettings] leaves behind. */
internal val changedSettings = Settings(
    colorMode = ColorMode.Track,
    appearance = Appearance.Dark,
    reminders = false,
    positioning = true,
    assistant = true,
    scheduleView = ScheduleView.List,
    swipeHintShown = true,
    longPressHintShown = true,
)
