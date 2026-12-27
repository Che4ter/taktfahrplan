package app.taktfahrplan

import androidx.lifecycle.Lifecycle.Event
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import app.taktfahrplan.core.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class RemindInForegroundTest {
    private val process = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    @Test
    fun remindInForeground_everyReturnToApp_looksAgain() {
        var count = 0
        val reminders = object : ReminderScheduler {
            override suspend fun reschedule() {
                count++
            }
        }
        process.lifecycle.addObserver(RemindInForeground(CoroutineScope(Dispatchers.Unconfined)) { reminders })

        process.lifecycle.handleLifecycleEvent(Event.ON_CREATE)
        assertEquals(0, count)

        process.lifecycle.handleLifecycleEvent(Event.ON_START)
        process.lifecycle.handleLifecycleEvent(Event.ON_STOP)
        process.lifecycle.handleLifecycleEvent(Event.ON_START)
        assertEquals(2, count)
    }
}
