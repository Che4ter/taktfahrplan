package app.taktfahrplan.core.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import app.taktfahrplan.core.model.SessionId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** What the system gets, checked against the real classes of each Android version. */
@SuppressLint("NewApi") // reason: each test names the version it runs on, and the others run on 37
@RunWith(RobolectricTestRunner::class)
class LeaveNotificationTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val talk = Reminder(SessionId("talk"), "Hacking trains", "fork", start = at("14:20"), leaveAt = at("14:10"))
    private val unknownWay = talk.copy(leaveAt = null)

    @Test
    @Config(sdk = [37])
    fun notification_api37_usesMetricStyle() {
        val shown = show(talk, "13:55")

        val style = Notification.Builder.recoverBuilder(app, shown).style as Notification.MetricStyle
        val (leave, room) = style.metrics
        assertEquals(2, style.metrics.size)
        assertEquals("Leave in", leave.label)
        val timer = leave.value as Notification.Metric.TimeDifference
        assertTrue(timer.isTimer)
        assertEquals(at("14:10").toJavaInstant(), timer.zeroTime)
        assertEquals("Room", room.label)
        assertEquals("fork", (room.value as Notification.Metric.FixedText).value)
        assertEquals(leave, style.criticalMetric)
        assertTrue(shown.hasPromotableCharacteristics())
    }

    @Test
    @Config(sdk = [37])
    fun notification_api37AtLeavingTime_countsToTheStartAndSaysGo() {
        val shown = show(talk, "14:10")

        val style = Notification.Builder.recoverBuilder(app, shown).style as Notification.MetricStyle
        assertEquals(listOf("Starts in", "Room"), style.metrics.map { it.label })
        assertEquals(at("14:20").toJavaInstant(), (style.metrics.first().value as Notification.Metric.TimeDifference).zeroTime)
        assertEquals("Leave now", shown.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertEquals("Go now", shown.shortCriticalText)
        assertTrue(shown.hasPromotableCharacteristics())
    }

    @Test
    @Config(sdk = [37])
    fun notification_api37WithoutWayAndRoom_hasOnlyWhatIsKnown() {
        val shown = show(unknownWay.copy(place = null), "14:10")

        val style = Notification.Builder.recoverBuilder(app, shown).style as Notification.MetricStyle
        assertEquals(listOf("Starts in"), style.metrics.map { it.label })
    }

    @Test
    @Config(sdk = [36])
    fun notification_api36_requestsPromotion() {
        val shown = show(talk, "13:55")

        // The classes of the first Android 16 do not know the request yet, so only the notification itself can tell.
        assertTrue(NotificationCompat.isRequestPromotedOngoing(shown))
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertNull(shown.extras.getString(Notification.EXTRA_TEMPLATE))
        assertEquals("Hacking trains", shown.title)
        assertEquals("Leave at 14:10 · fork · 10 min walk", shown.text)
        assertTrue(shown.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(shown.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(at("14:10").toEpochMilliseconds(), shown.`when`)
        assertNull(NotificationCompat.getShortCriticalText(shown))
        assertEquals("Go now", NotificationCompat.getShortCriticalText(show(talk, "14:10")))
    }

    @Test
    @Config(sdk = [34])
    fun notification_api34_isStandard() {
        assertStandard(show(talk, "13:55"))
    }

    @Test
    fun notification_promotionDisabledByUser_isStandard() {
        assertStandard(show(talk, "13:55", canPromote = false))
    }

    private fun assertStandard(shown: Notification) {
        assertEquals("Hacking trains", shown.title)
        assertEquals("Leave at 14:10 · fork · 10 min walk", shown.text)
        assertEquals(0, shown.flags and Notification.FLAG_ONGOING_EVENT)
        assertNull(shown.extras.getString(Notification.EXTRA_TEMPLATE))
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(NotificationCompat.isRequestPromotedOngoing(shown))
        assertEquals(at("14:10").toEpochMilliseconds(), shown.`when`)
    }

    @Test
    fun notification_texts_sayWhatToDo() {
        val standard = { reminder: Reminder, time: String -> show(reminder, time, canPromote = false).text }

        assertEquals("Leave now · starts at 14:20 · fork", standard(talk, "14:12"))
        assertEquals("Starts at 14:20 · fork", standard(unknownWay, "14:12"))
        assertEquals("Starts at 14:20 · fork", standard(talk.copy(leaveAt = talk.start), "14:12"))
        assertEquals("Leave now · starts at 14:20", standard(talk.copy(place = null), "14:12"))
        assertEquals("Leave at 14:10 · 10 min walk", standard(talk.copy(place = null), "14:00"))
        assertEquals("Starts at 14:20", standard(unknownWay.copy(place = null), "14:12"))
    }

    @Test
    fun notification_estimatedWay_saysAbout() {
        val estimated = talk.copy(isEstimate = true)

        val standard = show(estimated, "13:55", canPromote = false)
        assertEquals("Leave at about 14:10 · fork · about 10 min walk", standard.text)
        assertEquals("Leave at about 14:10", standard.publicVersion.text)
        assertEquals(listOf(estimated), notifications().shown())
    }

    @Test
    @Config(qualifiers = "de")
    fun notification_german_isGerman() {
        assertEquals("Los um 14:10 · fork · 10 min Weg", show(talk, "13:55", canPromote = false).text)
        assertEquals("Jetzt los · Beginn um 14:20 · fork", show(talk, "14:12", canPromote = false).text)
        assertEquals(
            "Los etwa um 14:10 · fork · etwa 10 min Weg",
            show(talk.copy(isEstimate = true), "13:55", canPromote = false).text,
        )
        assertEquals(
            "Jetzt los · Beginn um 14:20 · fork · Stand 09:40",
            show(talk, "14:12", canPromote = false, scheduleFrom = at("09:40")).text,
        )
        assertEquals("Auslassen", show(talk, "14:12").actions.single().title)
    }

    @Test
    @Config(sdk = [37])
    fun notification_skipFailed_saysSo() {
        val standard = show(talk, "13:55", canPromote = false, skipFailed = true)
        assertEquals("Skip not saved · Leave at 14:10 · fork · 10 min walk", standard.text)

        val live = { time: String -> show(talk, time, skipFailed = true).extras.getCharSequence(Notification.EXTRA_SUB_TEXT) }
        assertEquals("Skip not saved", live("13:55"))
        assertEquals("Skip not saved · Leave now", live("14:10"))
    }

    @Test
    @Config(sdk = [37])
    fun notification_oldSchedule_saysFromWhen() {
        val standard = { from: Instant -> show(talk, "13:55", canPromote = false, scheduleFrom = from).text }
        assertEquals("Leave at 14:10 · fork · 10 min walk · as of 09:40", standard(at("09:40")))
        assertEquals("Leave at 14:10 · fork · 10 min walk · as of Sat 22:15", standard(at("22:15") - 1.days))

        val live = { time: String ->
            show(talk, time, scheduleFrom = at("09:40")).extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
        }
        assertEquals("as of 09:40", live("13:55"))
        assertEquals("Leave now · as of 09:40", live("14:10"))
    }

    @Test
    fun notification_lockedScreen_doesNotNameTheEvent() {
        val shown = show(talk, "13:55")

        assertEquals(Notification.VISIBILITY_PRIVATE, shown.visibility)
        val public = shown.publicVersion
        assertEquals("An event in your plan", public.title)
        assertEquals("Leave at 14:10", public.text)
        assertNull(public.actions)
        assertFalse(public.extras.toString().contains("Hacking"))
        assertFalse(public.extras.toString().contains("fork"))
        assertEquals("Leave now", show(talk, "14:12").publicVersion.text)
        assertEquals("Starts at 14:20", show(unknownWay, "14:12").publicVersion.text)
    }

    @Test
    fun notification_start_isWhenTheSystemRemovesIt() {
        assertEquals(25.minutes.inWholeMilliseconds, show(talk, "13:55").timeoutAfter)
    }

    @Test
    fun notification_intents_areImmutableAndKnowTheirSession() {
        val shown = show(talk, "13:55")
        val other = show(talk.copy(sessionId = SessionId("other")), "13:55")

        val skip = shown.actions.single()
        assertEquals("Skip", skip.title)
        // Otherwise anyone could change the plan on a locked phone.
        assertTrue(skip.isAuthenticationRequired)
        listOf(shown.contentIntent, shown.deleteIntent, skip.actionIntent).forEach { assertTrue(it.isImmutable) }
        assertTrue(shown.contentIntent.isActivity)
        assertEquals("talk", shadowOf(shown.contentIntent).savedIntent.getStringExtra("id"))
        assertEquals("other", shadowOf(other.contentIntent).savedIntent.getStringExtra("id"))
        assertEquals(ReminderReceiver::class.java.name, shadowOf(skip.actionIntent).savedIntent.component?.className)
    }

    /** The system cuts off what is longer. */
    @Test
    fun shortTexts_everyLanguage_fitWhereTheyStand() {
        listOf("en", "de", "es", "fr", "it", "nl", "pl").forEach { language ->
            val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val texts = app.createConfigurationContext(configuration)
            assertTrue(language, texts.getString(R.string.reminder_chip_leave_now).length <= 6)
            listOf(R.string.reminder_metric_leave_in, R.string.reminder_metric_starts_in, R.string.reminder_metric_room).forEach {
                assertTrue(language, texts.getString(it).length <= 10)
            }
        }
    }

    @Test
    @Config(sdk = [34, 37])
    fun notification_knownPlace_showsTheWayThere() {
        val shown = show(talk.copy(wayTarget = "fork"), "13:55")
        val other = show(talk.copy(sessionId = SessionId("other"), wayTarget = "one"), "13:55")

        assertEquals(listOf("Show the way", "Skip"), shown.actions.map { it.title })
        val way = shown.actions.first().actionIntent
        // The system does not let a receiver open the other app.
        assertTrue(way.isActivity)
        assertTrue(way.isImmutable)
        assertEquals("fork", shadowOf(way).savedIntent.getStringExtra("target"))
        assertEquals(at("14:20").toEpochMilliseconds(), shadowOf(way).savedIntent.getLongExtra("start", 0))
        assertEquals("one", shadowOf(other.actions.first().actionIntent).savedIntent.getStringExtra("target"))
        assertEquals("talk", shadowOf(shown.contentIntent).savedIntent.getStringExtra("id"))
        assertEquals(setOf("fork", "one"), notifications().shown().map { it.wayTarget }.toSet())
    }

    @Test
    fun notification_alert_soundsOnlyWhenAsked() {
        assertEquals(0, show(talk, "13:55").flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertTrue(show(talk, "13:55", alert = false).flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun shown_afterShow_isTheSameReminder() {
        show(unknownWay, "13:55")
        val other = talk.copy(sessionId = SessionId("other"))
        show(other, "13:55")

        assertEquals(setOf(unknownWay, other), notifications().shown().toSet())

        notifications().cancel(SessionId("talk"))
        assertEquals(listOf(other), notifications().shown())
    }

    @Test
    fun show_notificationsOff_saysSo() {
        shadowOf(manager).setNotificationsEnabled(false)

        assertFalse(notifications().show(talk, at("13:55"), alert = true))
        assertEquals(emptyList<Reminder>(), notifications().shown())
    }

    @Test
    fun channel_reminders_canInterruptWithoutASound() {
        manager.createNotificationChannel(NotificationChannel("leave", "Loud", NotificationManager.IMPORTANCE_HIGH))
        show(talk, "13:55")

        val channel = manager.getNotificationChannel(REMINDER_CHANNEL)
        assertEquals("Time to leave", channel.name)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue(channel.shouldVibrate())
        assertNull(channel.sound)
        assertNull(manager.getNotificationChannel("leave"))
    }

    private fun notifications(canPromote: Boolean = true) =
        SystemReminderNotifications(
            app,
            canPromote = { canPromote },
            openEvent = { Intent("open").putExtra("id", it.value) },
            showWay = { Intent("way").putExtra("target", it.target).putExtra("start", it.start.toEpochMilliseconds()) },
        )

    private fun show(
        reminder: Reminder,
        time: String,
        alert: Boolean = true,
        canPromote: Boolean = true,
        skipFailed: Boolean = false,
        scheduleFrom: Instant? = null,
    ): Notification {
        assertTrue(notifications(canPromote).show(reminder, at(time), alert, skipFailed, scheduleFrom))
        return manager.activeNotifications.single { it.id == reminder.sessionId.value.hashCode() }.notification
    }

    private val Notification.title: String?
        get() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private val Notification.text: String?
        get() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
}
