package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.ProbeRepository
import app.taktfahrplan.core.model.Probe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** A sample row for tests. */
public val testProbe: Probe = Probe(id = 1, label = "Saal 1")

/** Keeps probes in memory. */
public class FakeProbeRepository : ProbeRepository {
    private val state = MutableStateFlow(emptyList<Probe>())

    override val probes: Flow<List<Probe>> = state

    override suspend fun insert(probe: Probe) {
        state.update { it + probe }
    }
}
