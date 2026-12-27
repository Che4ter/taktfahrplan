package app.taktfahrplan.core.notifications

import android.app.Notification
import android.app.NotificationManager
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class) // reason: runCurrent of the test scheduler
@RunWith(RobolectricTestRunner::class)
class PlanNewsNotificationsTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val news = app.notifications.news

    private fun cancelled(id: String) = UnseenChange(PlanChange.Cancelled(SessionId(id), "Title of $id"), oldRoom = null)

    private fun recorded(id: String) =
        PlannedSession(SessionId(id), PickState.WatchLater, "Title of $id", at("10:00"), at("11:00"), place = null)

    private val shown: List<Notification>
        get() = manager.activeNotifications.map { it.notification }

    private val titles: List<String>
        get() = shown.map { it.extras.getString(Notification.EXTRA_TITLE).orEmpty() }

    @Test
    fun announce_changes_areOneQuietNotification() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a"), cancelled("b")))

        news.announce()

        val notification = shown.single()
        assertEquals("2 changes in your plan", titles.single())
        assertEquals("Title of a · Title of b", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(notification.channelId).importance)
        assertEquals("plan", shadowOf(notification.contentIntent).savedIntent.action)
        assertEquals(null, notification.publicVersion.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun announce_sameChangesAgain_staysSilent() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a")))
        news.announce()
        manager.cancelAll()

        news.announce()

        assertEquals(emptyList<String>(), titles)
    }

    @Test
    fun announce_forbidden_waitsUntilAllowed() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a")))
        app.data.recordingNews.report(listOf(recorded("b")))
        shadowOf(manager).setNotificationsEnabled(false)
        news.announce()
        assertEquals(emptyList<String>(), titles)

        shadowOf(manager).setNotificationsEnabled(true)
        news.announce()
        assertEquals(setOf("1 change in your plan", "1 recording is out"), titles.toSet())
    }

    @Test
    fun announce_deviceFull_triesAgainLater() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a")))
        app.data.planNews.failing = true
        news.announce()
        assertEquals(emptyList<String>(), titles)

        app.data.planNews.failing = false
        news.announce()
        assertEquals(1, titles.size)
    }

    @Test
    fun announce_sessionWithReminder_isLeftOut() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(cancelled("talk"), cancelled("late")))

        news.announce()

        assertEquals(setOf("Title of talk", "1 change in your plan"), titles.toSet())
        assertEquals(listOf("Title of late"), texts())
    }

    @Test
    fun announce_onlyTheSessionWithReminder_showsNothingMore() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(cancelled("talk")))

        news.announce()

        assertEquals(listOf("Title of talk"), titles)
    }

    @Test
    fun reminder_afterTheChange_takesItsPlace() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("talk"), cancelled("late")))
        news.announce()
        assertEquals(listOf("Title of talk · Title of late"), texts())

        remind()
        assertEquals(listOf("Title of late"), texts())
        assertEquals(2, titles.size)

        manager.cancelAll()
        app.notifications.reminders.reschedule()
        assertEquals(listOf("Title of talk"), titles)
    }

    @Test
    fun start_changeTakenBack_leavesTheOthers() = app.scope.runTest {
        app.notifications.start()
        app.data.planNews.report(listOf(cancelled("a"), cancelled("b")))
        runCurrent()

        app.data.planNews.report(listOf(cancelled("b")))
        runCurrent()

        assertEquals(listOf("1 change in your plan"), titles)
        assertEquals(listOf("Title of b"), texts())
    }

    /** Lets the reminder for the talk come. */
    private suspend fun remind() {
        app.data.planRepository.setPick(app.talk.id, PickState.Going)
        app.clock.advanceBy(at("14:12") - app.clock.now())
        app.notifications.reminders.reschedule()
    }

    /** The titles of the sessions in the notifications about changes. */
    private fun texts(): List<String> =
        shown.filter { it.channelId == "changes" }.map { it.extras.getString(Notification.EXTRA_TEXT).orEmpty() }

    @Test
    @Config(qualifiers = "de")
    fun start_changesInTheApp_areAnnouncedUntilSeen() = app.scope.runTest {
        app.notifications.start()
        app.data.planNews.report(listOf(cancelled("a")))
        runCurrent()
        assertEquals(listOf("1 Änderung in deinem Plan"), titles)

        app.data.planNews.markSeen(listOf(cancelled("a")))
        runCurrent()
        assertTrue(titles.isEmpty())
    }

    @Test
    fun start_newRecordings_areAnnounced() = app.scope.runTest {
        app.notifications.start()
        runCurrent()

        app.data.recordingNews.report(listOf(recorded("a"), recorded("b")))
        app.data.mediaRepository.serve(Media.Empty.copy(recordings = mapOf(SessionId("a") to "https://media.ccc.de/v/a")))
        app.data.mediaRepository.refreshRecordings()
        runCurrent()

        assertEquals(listOf("2 recordings are out"), titles)
    }
}
