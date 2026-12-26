package app.taktfahrplan

import androidx.lifecycle.Lifecycle.Event
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class SyncInForegroundTest {
    private val clock = FakeClock()
    private val schedule = FakeScheduleRepository(clock = clock)
    private val sync = ScheduleSync(schedule, CoroutineScope(Dispatchers.Unconfined), clock)

    private val process = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    @Test
    fun syncInForeground_everyReturnToApp_syncsWhenOutdated() {
        process.lifecycle.addObserver(SyncInForeground { sync })

        // What a worker sees that starts the process without any screen.
        process.lifecycle.handleLifecycleEvent(Event.ON_CREATE)
        assertEquals(0, schedule.syncCount)

        process.lifecycle.handleLifecycleEvent(Event.ON_START)
        assertEquals(1, schedule.syncCount)

        process.lifecycle.handleLifecycleEvent(Event.ON_STOP)
        clock.advanceBy(16.minutes)
        process.lifecycle.handleLifecycleEvent(Event.ON_START)
        assertEquals(2, schedule.syncCount)
    }
}
