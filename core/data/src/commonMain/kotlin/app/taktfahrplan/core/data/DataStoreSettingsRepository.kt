package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.IOException
import okio.Path

private val colorMode = stringPreferencesKey("color_mode")
private val reminders = booleanPreferencesKey("reminders")
private val positioning = booleanPreferencesKey("positioning")
private val assistant = booleanPreferencesKey("assistant")
private val swipeHintShown = booleanPreferencesKey("swipe_hint_shown")
private val longPressHintShown = booleanPreferencesKey("long_press_hint_shown")

/** Keeps the settings in a preferences file. What it lacks has the default value. */
internal class DataStoreSettingsRepository(private val store: DataStore<Preferences>) : SettingsRepository {
    override val settings: Flow<Settings> =
        store.data.retryStorage(emptyPreferences()).map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(transform: (Settings) -> Settings) {
        try {
            store.edit { it.set(transform(it.toSettings())) }
        } catch (e: IOException) {
            throw StorageException(e)
        }
    }
}

/** The settings in [file], which must not be open twice. If it cannot be read, it starts again with the defaults. */
internal fun settingsStore(scope: CoroutineScope, file: () -> Path): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = file,
    )

private fun Preferences.toSettings(): Settings {
    val defaults = Settings()
    return Settings(
        colorMode = ColorMode.entries.find { it.name == this[colorMode] } ?: defaults.colorMode,
        reminders = this[reminders] ?: defaults.reminders,
        positioning = this[positioning] ?: defaults.positioning,
        assistant = this[assistant] ?: defaults.assistant,
        swipeHintShown = this[swipeHintShown] ?: defaults.swipeHintShown,
        longPressHintShown = this[longPressHintShown] ?: defaults.longPressHintShown,
    )
}

private fun MutablePreferences.set(settings: Settings) {
    this[colorMode] = settings.colorMode.name
    this[reminders] = settings.reminders
    this[positioning] = settings.positioning
    this[assistant] = settings.assistant
    this[swipeHintShown] = settings.swipeHintShown
    this[longPressHintShown] = settings.longPressHintShown
}
