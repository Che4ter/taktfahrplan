package app.taktfahrplan

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.activity.ComponentDialog
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.setPick
import com.github.takahirom.roborazzi.captureRoboImage
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** The reminders in the whole app, from a pick to the screen that a tap on the notification opens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ReminderTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val clock = FakeClock()
    private val talk = session("talk", title = "Hacking trains")
    private val data = FakeDataContainer(FakeScheduleRepository(listOf(talk), mapOf(fork.id to fork), clock), clock)
    private val manager = application.getSystemService(NotificationManager::class.java)
    private val alarms = shadowOf(application.getSystemService(AlarmManager::class.java))

    init {
        ShadowAlarmManager.setAutoSchedule(false)
        application.container = AppContainer(data, clock)
    }

    @Test
    fun reminder_pickToTap_opensTheEvent() {
        application.container.notifications.start()
        go()
        composeRule.waitUntil(5_000) { alarms.scheduledAlarms.size == 2 }
        // The way is not known, so it comes ten minutes before the start.
        val alarm = alarms.scheduledAlarms.maxBy { it.triggerAtMs }
        assertEquals((talk.start - 10.minutes).toEpochMilliseconds(), alarm.triggerAtMs)

        clock.advanceBy(talk.start - 10.minutes - clock.now())
        fire(alarm)
        composeRule.waitUntil(5_000) { notifications().isNotEmpty() }

        val tap = shadowOf(notifications().single().notification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, tap.component?.className)
        launch(tap)
        waitFor(hasText("Hacking trains") and isHeading())
        closeSheet()
        waitForScreen("Now")
    }

    @Test
    fun eventIntent_appOpen_opensTheEventInIt() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        composeRule.onNode(hasText("My day") and hasClickAction()).performClick()
        waitForScreen("My day")

        activity.newIntent(eventIntent(application, talk.id))

        waitFor(hasText("Hacking trains") and isHeading())
        assertNull(activity.get().intent.extras)
        closeSheet()
        waitForScreen("My day")
    }

    @Test
    fun eventIntent_roomSheetOpen_goesBackToIt() {
        openEventOverTheRoomSheet()
        closeSheet()

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Hacking trains") and isHeading()).fetchSemanticsNodes().isEmpty() }
        composeRule.onNode(hasText("Where are you?") and isHeading()).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-320dpi")
    fun eventIntent_roomSheetOpenOnMediumWidth_closesItForTheEventBesideIt() {
        openEventOverTheRoomSheet()

        composeRule.onNode(hasText("Where are you?") and isHeading()).assertDoesNotExist()
    }

    private fun openEventOverTheRoomSheet() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        openRoomSheet()

        // The system pauses an activity in front before it gets another intent.
        activity.pause().newIntent(eventIntent(application, talk.id)).resume()

        waitFor(hasText("Hacking trains") and isHeading())
    }

    @Test
    fun roomSheet_rotated_staysOpen() {
        val activity = launch(Intent(Intent.ACTION_MAIN))
        openRoomSheet()

        activity.recreate()

        waitFor(hasText("Where are you?") and isHeading())
    }

    private fun openRoomSheet() {
        waitFor(hasContentDescription("Choose your room"))
        composeRule.onNodeWithContentDescription("Choose your room").performClick()
        waitFor(hasText("Where are you?") and isHeading())
    }

    @Test
    fun eventIntent_rotatedAfterGoingBack_doesNotOpenItAgain() {
        val activity = launch(eventIntent(application, talk.id))
        waitFor(hasText("Hacking trains") and isHeading())
        closeSheet()
        waitForScreen("Now")

        activity.recreate()

        waitForScreen("Now")
        composeRule.onNode(hasText("Hacking trains") and isHeading()).assertDoesNotExist()
    }

    @Test
    fun eventIntent_nonsenseFromAnotherApp_isIgnored() {
        val nonsense = listOf<Bundle.(String) -> Unit>(
            { putInt(it, 7) },
            { putString(it, " ") },
            { putString(it, "x".repeat(100_000)) },
            { clear() },
        )
        for (put in nonsense) {
            val intent = eventIntent(application, SessionId("a"))
            val key = checkNotNull(intent.extras).keySet().single()
            val activity = launch(intent.replaceExtras(Bundle().apply { put(key) }))
            waitForScreen("Now")
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun permission_firstGoing_isAskedForWithTheReason() {
        shadowOf(manager).setNotificationsEnabled(false)
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitForScreen("Now")
        composeRule.onNodeWithText("Remind you to leave?").assertDoesNotExist()

        go()
        waitFor(hasText("Remind you to leave?"))
        composeRule.onNodeWithText("Allow").performClick()

        val asked = shadowOf(activity.get()).lastRequestedPermission
        assertEquals(listOf(POST_NOTIFICATIONS), asked.requestedPermissions.toList())
        waitForNo("Remind you to leave?")
    }

    @Test
    @Suppress("DEPRECATION") // reason: this is how the system gives the answer
    fun permission_given_announcesWhatWaited() {
        shadowOf(manager).setNotificationsEnabled(false)
        val change = PlanChange.Cancelled(SessionId("a"), "Fixing trains")
        data.planNews.report(listOf(UnseenChange(change, oldRoom = null)))
        go()
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitFor(hasText("Remind you to leave?"))
        composeRule.onNodeWithText("Allow").performClick()
        val asked = shadowOf(activity.get()).lastRequestedPermission

        shadowOf(manager).setNotificationsEnabled(true)
        activity.get().onRequestPermissionsResult(
            asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_GRANTED),
        )

        composeRule.waitUntil(5_000) { notifications().isNotEmpty() }
        assertEquals("Fixing trains", notifications().single().notification.extras.getString("android.title"))
    }

    @Test
    @Config(qualifiers = "+de")
    fun permission_dialog_german() {
        shadowOf(manager).setNotificationsEnabled(false)
        go()
        launch(Intent(Intent.ACTION_MAIN))
        waitFor(hasText("Ans Loslaufen erinnern?"))

        composeRule.onNode(isDialog()).captureRoboImage()
    }

    @Test
    fun permission_notNow_isNeverAskedForAgain() {
        shadowOf(manager).setNotificationsEnabled(false)
        go()
        val activity = launch(Intent(Intent.ACTION_MAIN))
        waitFor(hasText("Remind you to leave?"))

        composeRule.onNodeWithText("Not now").performClick()
        waitForNo("Remind you to leave?")
        assertNull(shadowOf(activity.get()).lastRequestedPermission)

        runBlocking { data.planRepository.setPick(talk.id, null) }
        go()
        activity.recreate()
        waitForScreen("Now")
        composeRule.onNodeWithText("Remind you to leave?").assertDoesNotExist()
        assertEquals(false, runBlocking { application.container.notifications.permissionRequest.due.first() })
    }

    private fun closeSheet() = composeRule.runOnIdle {
        (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed()
    }

    private fun go() {
        runBlocking { data.planRepository.setPick(talk.id, PickState.Going) }
    }

    @Suppress("DEPRECATION") // reason: Robolectric offers nothing else
    private fun fire(alarm: ShadowAlarmManager.ScheduledAlarm) {
        checkNotNull(alarm.operation).send()
        ShadowLooper.idleMainLooper()
    }

    private fun notifications(): List<StatusBarNotification> = manager.activeNotifications.toList()

    private fun launch(intent: Intent): ActivityController<MainActivity> =
        Robolectric.buildActivity(MainActivity::class.java, intent).setup()

    private fun waitForScreen(title: String) = waitFor(hasText(title) and isHeading())

    private fun waitFor(matcher: SemanticsMatcher) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNo(text: String) =
        composeRule.waitUntil(timeoutMillis = 5_000) { composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }
}
