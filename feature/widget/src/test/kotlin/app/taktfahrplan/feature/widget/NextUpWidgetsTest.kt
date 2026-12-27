package app.taktfahrplan.feature.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Looper
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val ID = 7

/** What happens on the home screen while time goes by and data changes, also when it is the system that wakes the app. */
@RunWith(RobolectricTestRunner::class)
class NextUpWidgetsTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val manager = AppWidgetManager.getInstance(app)
    private val provider = ComponentName(app, NextUpWidgetReceiver::class.java)
    private val redrawReceiver = ComponentName(app, RedrawReceiver::class.java)

    @Before
    fun setUp() = ShadowAlarmManager.setAutoSchedule(false)

    @Test
    fun widget_planChanged_isUpdated() {
        go(testLate)
        place()
        assertShows("Hacker Jeopardy")

        go(testTalk)

        assertShows("Opening ceremony")
    }

    @Test
    fun widget_eventCancelledBySync_disappears() {
        go(testTalk)
        place()
        assertShows("Opening ceremony")

        app.schedule.serve(testSessions.map { if (it == testTalk) it.copy(cancelled = true) else it })
        runBlocking { app.schedule.sync() }

        assertShows("Nothing else is planned for today.")
    }

    @Test
    fun widget_eventMovedBySync_hasTheNewTime() {
        go(testTalk)
        place()
        assertShows("Starts at 14:20", "starts at")

        app.schedule.serve(testSessions.map { if (it == testTalk) it.copy(start = at("27T14:40")) else it })
        runBlocking { app.schedule.sync() }

        assertShows("14:40")
    }

    /** The process ended long ago, and the system starts it only to draw the widget. */
    @Test
    fun widget_processStartedColdByTheWidget_showsThePlan() {
        go(testTalk)
        bind()
        app.restart()

        sendUpdate()

        assertShows("Opening ceremony")
    }

    @Test
    fun widget_planNotReadable_keepsWhatItShows() {
        go(testTalk)
        place()
        assertShows("Opening ceremony")

        app.plan.unreadable = true
        runBlocking { app.widgets.refresh() }

        assertShows("Opening ceremony")
    }

    /** The alarm that woke the app is used up by then. */
    @Test
    fun widget_planNotReadable_triesAgainSoon() {
        go(testTalk)
        place()
        assertShows("Opening ceremony")
        app.plan.unreadable = true

        app.clock.advanceBy(at("27T14:30") - app.clock.now())
        runBlocking { app.widgets.refresh() }

        assertEquals(at("27T14:40"), redrawAlarm()?.let { Instant.fromEpochMilliseconds(it.triggerAtMs) })
    }

    @Test
    fun widget_changeWhileDrawing_isNotSkipped() {
        go(testTalk, testLate)
        bind()
        app.clock.advanceBy(at("27T14:19") - app.clock.now())
        app.timePerReading = 2.minutes

        runBlocking { app.widgets.refresh() }

        // The talk starts while this is worked out.
        assertEquals(at("27T14:20"), redrawAlarm()?.let { Instant.fromEpochMilliseconds(it.triggerAtMs) })
    }

    @Test
    fun widget_otherAppearanceInTheApp_isDrawnAgain() {
        place()
        val text = "Your plan is still empty."
        assertShows(text)
        val before = views().textView(text).currentTextColor

        runBlocking { app.settings.update { it.copy(appearance = Appearance.Dark) } }

        assertTrue("Still has the colour from before", waitUntil { views().textView(text).currentTextColor != before })
    }

    @Test
    fun widget_otherLanguage_isDrawnAgain() {
        go(testTalk)
        place()
        assertShows("Opening ceremony")

        RuntimeEnvironment.setQualifiers("+de")
        val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.GERMAN) }
        app.onConfigurationChanged(configuration)

        assertShows("Beginn", "Beginn um 14:20")
    }

    @Test
    fun widget_nextChange_isDrawnWithoutWakingThePhone() {
        go(testTalk, testLate)
        place()
        assertShows("Opening ceremony")

        val alarm = checkNotNull(redrawAlarm())
        assertEquals(at("27T14:20"), Instant.fromEpochMilliseconds(alarm.triggerAtMs))
        assertEquals(AlarmManager.RTC, alarm.getType())
        assertEquals(10.minutes.inWholeMilliseconds, alarm.windowLengthMs)

        app.clock.advanceBy(at("27T14:30") - app.clock.now())
        wake("app.taktfahrplan.REDRAW_WIDGET")

        assertShows("Hacker Jeopardy")
        assertEquals(at("27T15:00"), redrawAlarm()?.let { Instant.fromEpochMilliseconds(it.triggerAtMs) })
    }

    @Test
    fun widget_remindersWorkedOut_isDrawnAgain() {
        go(testTalk, testLate)
        place()
        assertShows("Opening ceremony")

        app.clock.advanceBy(at("27T14:30") - app.clock.now())
        app.remindersWorkedOut.tryEmit(Unit)

        assertShows("Hacker Jeopardy")
    }

    @Test
    fun widget_dayChange_bringsTheEventsOfTheNewDay() {
        val tomorrow = session("tomorrow", "28T11:00", "28T12:00", title = "Second day")
        app.schedule.serve(testSessions + tomorrow)
        runBlocking { app.schedule.sync() }
        go(tomorrow)
        place()
        assertShows("Nothing else is planned for today.")
        assertEquals(at("28T06:00"), redrawAlarm()?.let { Instant.fromEpochMilliseconds(it.triggerAtMs) })

        app.clock.advanceBy(at("28T06:00") - app.clock.now())
        wake("app.taktfahrplan.REDRAW_WIDGET")

        assertShows("Second day")
    }

    /** All times are those of the congress. */
    @Test
    fun widget_otherTimeZone_keepsTheTimesOfTheCongress() {
        val before = TimeZone.getDefault()
        try {
            go(testTalk, testLate)
            place()
            assertShows("14:20")

            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            app.clock.advanceBy(at("27T14:30") - app.clock.now())
            app.remindersWorkedOut.tryEmit(Unit)

            assertShows("Hacker Jeopardy")
            assertShows("20:00 · fork")
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun widget_noneOnTheHomeScreen_costsNothing() {
        go(testTalk)

        app.widgets.start()
        app.clock.advanceBy(at("27T14:30") - app.clock.now())
        runBlocking { app.widgets.refresh() }

        assertNull(app.widgets.content.value)
        assertNull(redrawAlarm())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, app.packageManager.getComponentEnabledSetting(redrawReceiver))
    }

    @Test
    fun widget_lastOneRemoved_stopsEverything() {
        go(testTalk)
        place()
        assertShows("Opening ceremony")
        assertNotNull(redrawAlarm())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, app.packageManager.getComponentEnabledSetting(redrawReceiver))

        send(Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED).setComponent(provider))

        assertNull(redrawAlarm())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, app.packageManager.getComponentEnabledSetting(redrawReceiver))
        go(testLate)
        assertNull(redrawAlarm())
    }

    @Test
    fun pinRequest_launcherWithoutSupport_isNotOffered() {
        shadowOf(manager).setRequestPinAppWidgetSupported(false)
        assertNull(app.widgets.pinRequest())

        shadowOf(manager).setRequestPinAppWidgetSupported(true)
        assertNotNull(app.widgets.pinRequest())
    }

    private fun assumePreviews() =
        assumeTrue("The picker shows previews since Android 15", Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM)

    @Test
    fun preview_nextStart_isNotPublishedAgain() {
        assumePreviews()
        publishPreview()
        val before = published.setBack()

        app.restart()
        app.widgets.start()
        waitUntil { published.lastModified() != before }

        assertEquals(before, published.lastModified())
    }

    @Test
    fun preview_newVersion_isPublishedAgain() {
        assumePreviews()
        publishPreview()
        val before = published.setBack()

        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).longVersionCode += 1
        app.restart()
        app.widgets.start()

        assertTrue(waitUntil { published.lastModified() != before })
    }

    @Test
    fun preview_otherLanguage_isPublishedInIt() {
        assumePreviews()
        publishPreview()
        assertTrue("${previewTexts()}", "Opening ceremony" in previewTexts())

        RuntimeEnvironment.setQualifiers("+de")
        app.restart()
        app.widgets.start()

        assertTrue("${previewTexts()}", waitUntil { "Eröffnung" in previewTexts() })
    }

    private val published = app.noBackupFilesDir.resolve("widget_preview")

    private fun publishPreview() {
        app.widgets.start()
        assertTrue(waitUntil { published.exists() })
    }

    /** Lets the file look older, and returns the time that it has now. */
    private fun File.setBack(): Long {
        check(setLastModified(lastModified() - 60_000))
        return lastModified()
    }

    private fun previewTexts(): List<String> {
        val everywhere = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN or
            AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD or
            AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX
        val views = checkNotNull(manager.getWidgetPreview(provider, null, everywhere))
        return emptyActivity().show(views, NextUpWidget.MediumPreview).texts()
    }

    private fun go(vararg sessions: Session) = runBlocking {
        sessions.forEach { app.plan.setPick(it.id, PickState.Going) }
    }

    /** Puts a widget on the home screen, the way the launcher does. */
    private fun place() {
        bind()
        sendUpdate()
    }

    private fun bind() {
        val info = AppWidgetProviderInfo().apply {
            provider = this@NextUpWidgetsTest.provider
            minWidth = 170
            minHeight = 110
        }
        shadowOf(manager).addBoundWidget(ID, info)
    }

    private fun sendUpdate() = send(
        Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .setComponent(provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(ID)),
    )

    private fun wake(action: String) = send(Intent(action).setComponent(redrawReceiver))

    private fun send(intent: Intent) {
        app.sendBroadcast(intent)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun views() = shadowOf(manager).getViewFor(ID)

    private fun assertShows(vararg oneOf: String) {
        val shows = waitUntil { views()?.texts().orEmpty().any { text -> oneOf.any { it in text } } }
        assertTrue("None of ${oneOf.toList()} in ${views()?.texts()}", shows)
    }

    private fun redrawAlarm(): ShadowAlarmManager.ScheduledAlarm? =
        shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.find {
            @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
            shadowOf(checkNotNull(it.operation)).savedIntent.component == redrawReceiver
        }
}
