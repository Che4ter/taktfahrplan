package app.taktfahrplan.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.setPick
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
@RunWith(RobolectricTestRunner::class)
class RestoreAgentTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Test
    fun restoredPlan_nobodyOpensTheApp_getsItsReminders() {
        ShadowAlarmManager.setAutoSchedule(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        runBlocking { app.data.planRepository.setPick(app.talk.id, PickState.Going) }

        Robolectric.buildBackupAgent(RestoreAgent::class.java).create().get().onRestoreFinished()

        val start = alarms.scheduledAlarms.single()
        val untilStart = Instant.fromEpochMilliseconds(start.triggerAtMs) - Clock.System.now()
        assertTrue("$untilStart", untilStart > 0.minutes && untilStart <= 1.minutes)

        start.intent.send()
        ShadowLooper.idleMainLooper()
        app.scope.runCurrent()

        val times = alarms.scheduledAlarms.map { Instant.fromEpochMilliseconds(it.triggerAtMs) }
        assertTrue("$times", times.any { it > app.clock.now() && it < app.talk.start })
    }

    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private val ShadowAlarmManager.ScheduledAlarm.intent: PendingIntent
        get() = checkNotNull(operation)
}
