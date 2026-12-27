package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the settings in memory. */
public class FakeSettingsRepository(settings: Settings = Settings()) : SettingsRepository {
    private val state = MutableStateFlow(settings)

    /** Lets [update] fail with a [StorageException]. */
    public var failing: Boolean = false

    override val settings: Flow<Settings> = state.asStateFlow()

    override val knownSettings: Settings get() = state.value

    override suspend fun update(transform: (Settings) -> Settings) {
        if (failing) throw StorageException(IllegalStateException("The test asked for it"))
        state.update(transform)
    }
}
