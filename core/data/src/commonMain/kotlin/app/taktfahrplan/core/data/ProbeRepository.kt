package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Probe
import kotlinx.coroutines.flow.Flow

/** Stores probes. Proves the module chain until the real repositories exist. */
public interface ProbeRepository {
    /** All probes, ordered by id. */
    public val probes: Flow<List<Probe>>

    /** Adds [probe]. */
    public suspend fun insert(probe: Probe)
}
