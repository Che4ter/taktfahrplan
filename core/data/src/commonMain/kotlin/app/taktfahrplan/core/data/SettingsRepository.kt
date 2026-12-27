package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.Flow

/** The visitor's settings on this device. */
public interface SettingsRepository {
    /** The current settings. While they cannot be read they stay as they were, or are the defaults at the start. */
    public val settings: Flow<Settings>

    /** The [settings] as somebody has last read them, without waiting. The defaults, if nobody has yet. */
    public val knownSettings: Settings

    /**
     * Stores the result of [transform], which gets the current settings.
     *
     * @throws StorageException if the settings cannot be read or stored
     */
    public suspend fun update(transform: (Settings) -> Settings)
}
