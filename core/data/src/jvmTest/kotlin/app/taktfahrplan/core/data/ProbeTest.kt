package app.taktfahrplan.core.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.taktfahrplan.core.data.db.ProbeDatabase
import app.taktfahrplan.core.data.db.RoomProbeRepository
import app.taktfahrplan.core.testing.testProbe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ProbeTest {
    @Test
    fun probe_insertAndRead_returnsRow() = runTest {
        val database = Room.inMemoryDatabaseBuilder<ProbeDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
            .build()
        val repository: ProbeRepository = RoomProbeRepository(database.probeDao())

        repository.insert(testProbe)

        assertEquals(listOf(testProbe), repository.probes.first())
        database.close()
    }
}
