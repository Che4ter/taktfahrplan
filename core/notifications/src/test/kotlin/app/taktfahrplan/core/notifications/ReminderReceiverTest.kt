package app.taktfahrplan.core.notifications

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The way through the system: its alarms, its broadcasts and its notifications. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
@RunWith(RobolectricTestRunner::class)
class ReminderReceiverTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val plan = app.data.planRepository

    init {
        ShadowAlarmManager.setAutoSchedule(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        runBlocking {
            plan.setPick(app.talk.id, PickState.Going)
            app.data.positionRepository.setRoom(here.id)
        }
    }

    @Test
    fun bootCompleted_reschedulesAlarms() {
        val reasons = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
        for (reason in reasons) {
            // As after a restart, which leaves no alarm.
            alarms.scheduledAlarms.map { it.intent }.forEach(app.getSystemService(AlarmManager::class.java)::cancel)
            assertEquals(emptyList<Instant>(), alarmTimes())

            broadcast(Intent(reason).setPackage(app.packageName))

            assertEquals(reason, listOf(at("13:50"), at("13:55")), alarmTimes())
        }
    }

    /** The widget is drawn again at these moments. */
    @Test
    fun remindersWorkedOut_afterAnAlarmOrAChangeOfTheClock_saysSo() {
        var count = 0
        app.scope.backgroundScope.launch { app.notifications.remindersWorkedOut.collect { count++ } }
        app.scope.runCurrent()

        for (reason in listOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
            val before = count
            broadcast(Intent(reason).setPackage(app.packageName))
            assertTrue(reason, count > before)
        }
    }

    @Test
    fun rescheduleReceiver_unknownAction_isIgnored() {
        broadcast(Intent(app, RescheduleReceiver::class.java).setAction("something else"))

        assertEquals(emptyList<Instant>(), alarmTimes())
    }

    @Test
    fun alarms_reminder_wakesTheDeviceEvenWhenIdle() {
        reschedule()

        val (refresh, reminder) = alarms.scheduledAlarms.sortedBy { it.triggerAtMs }
        listOf(refresh, reminder).forEach {
            assertEquals(AlarmManager.RTC_WAKEUP, it.getType())
            assertEquals(ShadowAlarmManager.WINDOW_EXACT, it.windowLengthMs)
            assertTrue(it.intent.isImmutable)
        }
        assertTrue(reminder.isAllowWhileIdle)
        // The system allows few of the others in idle mode, so this one waits until the device is used.
        assertFalse(refresh.isAllowWhileIdle)
    }

    @Test
    fun alarms_exactOnesNotAllowed_areInexactInstead() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        reschedule()

        assertInexact()
    }

    @Test
    @Config(shadows = [RefusingAlarmManager::class])
    fun alarms_exactOnesRefused_areInexactInstead() {
        reschedule()

        assertInexact()
    }

    private fun assertInexact() {
        assertEquals(listOf(at("13:50"), at("13:55")), alarmTimes())
        alarms.scheduledAlarms.forEach {
            assertNotEquals(ShadowAlarmManager.WINDOW_EXACT, it.windowLengthMs)
            assertTrue(it.isAllowWhileIdle)
        }
    }

    @Test
    fun bootCompleted_planUnreadableForLong_triesOnceMore() {
        plan.unreadable = true
        broadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.packageName))
        app.scope.advanceTimeBy(9.seconds)
        settle()
        val retry = alarms.scheduledAlarms.single()
        assertEquals(listOf(at("12:03")), alarmTimes())
        assertTrue(retry.isAllowWhileIdle)

        plan.unreadable = false
        app.clock.advanceBy(3.minutes)
        fire(retry.intent)

        assertEquals(listOf(at("13:50"), at("13:55")), alarmTimes())
    }

    @Test
    fun alarms_twoInTheSameMinute_bringTheirOwnReminder() {
        val other = session("other", "14:20")
        app.schedule.serve(listOf(app.talk, other))
        runBlocking {
            app.schedule.sync()
            plan.setPick(other.id, PickState.Going)
        }
        reschedule()
        val due = alarms.scheduledAlarms.filter { it.triggerAtMs == at("13:55").toEpochMilliseconds() }.map { it.intent }
        assertEquals(2, due.size)
        app.clock.advanceBy(at("13:55") - app.clock.now())
        plan.unreadable = true

        due.forEach(::fire)
        app.scope.advanceTimeBy(1.seconds)
        settle()

        assertEquals(setOf("Title of talk", "Title of other"), titles().toSet())
    }

    @Test
    fun alarms_manyPicks_areOnlyAFew() {
        val many = List(40) { session("many $it", "%02d:%02d".format(15 + it / 6, it % 6 * 10)) }
        app.schedule.serve(many + app.talk)
        runBlocking {
            app.schedule.sync()
            many.forEach { plan.setPick(it.id, PickState.Going) }
        }

        reschedule()
        assertEquals(6, alarms.scheduledAlarms.size)
        assertEquals(at("13:55"), alarmTimes()[1])

        runBlocking { many.drop(1).forEach { plan.setPick(it.id, null) } }
        reschedule()
        assertEquals(listOf("13:50", "13:55", "14:35").map(::at), alarmTimes())
    }

    @Test
    fun alarm_firing_showsTheReminder() {
        reschedule()
        app.clock.advanceBy(at("13:55") - app.clock.now())
        app.schedule.syncError = SyncError.Offline

        fire(reminderAlarm())

        assertEquals(listOf("Title of talk"), titles())
    }

    @Test
    fun alarm_firingWithUnreadablePlan_showsTheReminder() {
        reschedule()
        val alarm = reminderAlarm()
        app.clock.advanceBy(at("13:55") - app.clock.now())
        plan.unreadable = true

        fire(alarm)
        app.scope.advanceTimeBy(1.seconds)
        app.scope.runCurrent()

        assertEquals(listOf("Title of talk"), titles())
    }

    @Test
    fun skipAction_removesNotificationAndPick() {
        showTalk()

        fire(manager.activeNotifications.single().notification.actions.single().actionIntent)

        assertEquals(emptyList<String>(), titles())
        assertEquals(emptySet<Any>(), runBlocking { plan.plan.first() }.picks.keys)
        assertEquals(emptyList<Instant>(), alarmTimes())
    }

    @Test
    fun dismissal_swipedAway_staysAway() {
        showTalk()
        val shown = manager.activeNotifications.single()
        manager.cancel(shown.id)

        fire(shown.notification.deleteIntent)
        reschedule()

        assertEquals(emptyList<String>(), titles())
        assertEquals(setOf(app.talk.id), runBlocking { plan.plan.first() }.picks.keys)
    }

    @Test
    fun receivers_manifest_areNotExported() {
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_RECEIVERS.toLong())
        val receivers = checkNotNull(app.packageManager.getPackageInfo(app.packageName, flags).receivers)
            .filter { it.name.startsWith("app.taktfahrplan") }

        assertEquals(2, receivers.size)
        receivers.forEach { assertFalse(it.name, it.exported) }
    }

    private fun showTalk() {
        app.clock.advanceBy(at("13:55") - app.clock.now())
        reschedule()
        assertEquals(listOf("Title of talk"), titles())
    }

    private fun reschedule() {
        app.scope.backgroundScope.launch { app.notifications.reminders.reschedule() }
        settle()
    }

    private fun reminderAlarm(): PendingIntent =
        alarms.scheduledAlarms.single { it.triggerAtMs == at("13:55").toEpochMilliseconds() }.intent

    private fun broadcast(intent: Intent) {
        app.sendBroadcast(intent)
        settle()
    }

    private fun fire(intent: PendingIntent) {
        intent.send()
        settle()
    }

    private fun settle() {
        ShadowLooper.idleMainLooper()
        app.scope.runCurrent()
        ShadowLooper.idleMainLooper()
    }

    private fun alarmTimes(): List<Instant> =
        alarms.scheduledAlarms.map { Instant.fromEpochMilliseconds(it.triggerAtMs) }.sorted()

    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private val ShadowAlarmManager.ScheduledAlarm.intent: PendingIntent
        get() = checkNotNull(operation)

    private fun titles(): List<String> =
        manager.activeNotifications.map { it.notification.extras.getCharSequence("android.title").toString() }
}

/** A system that says yes to exact alarms and then takes none. */
@Implements(AlarmManager::class)
class RefusingAlarmManager : ShadowAlarmManager() {
    @Implementation
    override fun setExact(type: Int, triggerAtMs: Long, operation: PendingIntent): Unit = throw SecurityException()

    @Implementation
    override fun setExactAndAllowWhileIdle(type: Int, triggerAtMs: Long, operation: PendingIntent): Unit =
        throw SecurityException()
}
