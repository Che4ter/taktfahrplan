package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the settings in memory. */
public class FakeSettingsRepository(settings: Settings = Settings()) : SettingsRepository {
    private val state = MutableStateFlow(settings)

    override val settings: Flow<Settings> = state.asStateFlow()

    override suspend fun update(transform: (Settings) -> Settings) {
        state.update(transform)
    }
}
