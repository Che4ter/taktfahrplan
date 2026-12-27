package app.taktfahrplan.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.backup.BackupAgent
import android.os.ParcelFileDescriptor
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.setPick
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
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

    /** The app can be open meanwhile, and Android itself does not empty an app that has an agent. */
    @Test
    fun restoredFiles_planFromBefore_isGoneBeforeTheFirstOne() {
        val plan = app.getDatabasePath("plan.db")
        checkNotNull(plan.parentFile).mkdirs()
        for (suffix in listOf("", "-wal", "-shm", "-journal")) plan.resolveSibling(plan.name + suffix).writeText("before")
        val agent = Robolectric.buildBackupAgent(RestoreAgent::class.java).create().get()

        agent.restore(plan, "restored plan")
        agent.restore(plan.resolveSibling("plan.db-wal"), "restored changes")

        val files = checkNotNull(plan.parentFile).listFiles().orEmpty().associate { it.name to it.readText() }
        assertEquals(mapOf("plan.db" to "restored plan", "plan.db-wal" to "restored changes"), files)
    }

    private fun RestoreAgent.restore(file: File, content: String) {
        val source = app.cacheDir.resolve("backup").apply { writeText(content) }
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use {
            onRestoreFile(it, source.length(), file, BackupAgent.TYPE_FILE, 384L, 0L)
        }
    }

    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private val ShadowAlarmManager.ScheduledAlarm.intent: PendingIntent
        get() = checkNotNull(operation)
}
