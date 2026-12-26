package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.Flow

/** The visitor's settings on this device. */
public interface SettingsRepository {
    public val settings: Flow<Settings>

    /** Stores the result of [transform], which gets the current settings. */
    public suspend fun update(transform: (Settings) -> Settings)
}
