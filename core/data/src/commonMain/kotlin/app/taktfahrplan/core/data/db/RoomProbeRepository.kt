package app.taktfahrplan.core.data.db

import app.taktfahrplan.core.data.ProbeRepository
import app.taktfahrplan.core.model.Probe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomProbeRepository(private val dao: ProbeDao) : ProbeRepository {
    override val probes: Flow<List<Probe>> =
        dao.observeAll().map { rows -> rows.map { Probe(it.id, it.label) } }

    override suspend fun insert(probe: Probe) {
        dao.insert(ProbeEntity(probe.id, probe.label))
    }
}
