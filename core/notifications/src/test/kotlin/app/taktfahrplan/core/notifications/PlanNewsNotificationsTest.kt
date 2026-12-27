package app.taktfahrplan.core.notifications

import android.app.Notification
import android.app.NotificationManager
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlaceChange
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionPlace
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.testing.setPick
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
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

    /** Moved to 15:00 in the room fork. */
    private fun moved(id: String, from: String = "14:20") = UnseenChange(
        PlanChange.Moved(SessionId(id), "Title of $id", at(from), at(from) + 40.minutes, at("15:00"), at("15:40"), place = null),
        oldRoom = null,
        place = "fork",
    )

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
        assertEquals(setOf("Title of a", "1 recording is out"), titles.toSet())
    }

    @Test
    fun announce_deviceFull_showsThemAgain() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a")))
        app.data.planNews.failing = true
        news.announce()
        assertEquals(1, titles.size)

        manager.cancelAll()
        app.data.planNews.failing = false
        news.announce()
        assertEquals(1, titles.size)

        manager.cancelAll()
        news.announce()
        assertEquals(0, titles.size)
    }

    @Test
    fun announce_oneChange_saysWhatChanged() = app.scope.runTest {
        val place = PlaceChange(SessionPlace(here.id, null), SessionPlace(fork.id, null))
        val back = PlanChange.Reinstated(SessionId("a"), "Title of a", at("15:00"), at("15:40"), place.new)
        val dayBefore = moved("a", from = "14:20").change as PlanChange.Moved
        val expected = listOf(
            cancelled("a") to "Cancelled",
            moved("a") to "Now 15:00, fork",
            moved("a").copy(change = dayBefore.copy(oldStart = dayBefore.oldStart - 1.days)) to "Now Sun 15:00, fork",
            moved("a").copy(change = dayBefore.copy(oldStart = dayBefore.newStart)) to "Now 15:00 to 15:40, fork",
            moved("a").copy(isTakenBack = true) to "Back to 15:00",
            moved("a").copy(change = dayBefore.copy(oldStart = dayBefore.oldStart - 1.days), isTakenBack = true) to "Back to Sun 15:00",
            moved("a").copy(change = dayBefore.copy(oldStart = dayBefore.newStart), isTakenBack = true) to "Ends at 15:40 again",
            UnseenChange(PlanChange.RoomChanged(SessionId("a"), "Title of a", place), here, "fork") to "Other place, now fork",
            UnseenChange(back, oldRoom = null, place = "fork") to "Back in the schedule, 15:00, fork",
        )

        for ((change, text) in expected) {
            app.data.planNews.report(listOf(change))
            news.announce()

            assertEquals(listOf("Title of a"), titles)
            assertEquals(listOf(text), texts())
            assertEquals("1 change in your plan", shown.single().publicVersion.extras.getString(Notification.EXTRA_TITLE))
        }
    }

    @Test
    fun announce_newTitle_isToldWithTheOldOne() = app.scope.runTest {
        val renamed = UnseenChange(PlanChange.Renamed(SessionId("a"), "New"), oldRoom = null, place = "fork", oldTitle = "Old")
        val expected = listOf(
            renamed to "Now called “New”",
            moved("a").copy(oldTitle = "Old") to "Now 15:00, fork · Now called “Title of a”",
        )

        for ((change, text) in expected) {
            app.data.planNews.report(listOf(change))
            news.announce()

            assertEquals("Old", titles.single())
            assertEquals(listOf(text), texts())
        }
        assertEquals(listOf("changes"), shown.map { it.channelId })
    }

    @Test
    @Config(qualifiers = "de")
    fun announce_severalChanges_haveOneLineEach() = app.scope.runTest {
        app.data.planNews.report(listOf(cancelled("a"), moved("b"), moved("c").copy(isTakenBack = true)))

        news.announce()

        val lines = shown.single().extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().map { it.toString() }
        assertEquals(listOf("3 Änderungen in deinem Plan"), titles)
        assertEquals(listOf("Abgesagt · Title of a", "Jetzt 15:00, fork · Title of b", "Wieder um 15:00 · Title of c"), lines)
    }

    @Test
    fun announce_movedSessionWithReminder_isLeftOut() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(moved("talk"), moved("late", from = "18:00")))

        news.announce()

        assertEquals(setOf("Title of talk", "Title of late"), titles.toSet())
        assertEquals(listOf("Now 15:00, fork"), texts())
    }

    private val renamed = UnseenChange(PlanChange.Renamed(SessionId("talk"), "(moved event)"), oldRoom = null, oldTitle = "Old")

    /** The reminder has only the new title, which the visitor does not know. */
    @Test
    fun announce_newTitleWithReminder_isTold() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(renamed))

        news.announce()

        assertEquals(setOf("Title of talk", "Old"), titles.toSet())
        assertEquals(listOf("Now called “(moved event)”"), texts())
    }

    @Test
    fun reminder_afterTheNewTitle_leavesIt() = app.scope.runTest {
        app.data.planNews.report(listOf(renamed))
        news.announce()

        remind()

        assertEquals(setOf("Title of talk", "Old"), titles.toSet())
        assertEquals(listOf("Now called “(moved event)”"), texts())
    }

    @Test
    fun announce_onlyTheSessionWithReminder_showsNothingMore() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(moved("talk")))

        news.announce()

        assertEquals(listOf("Title of talk"), titles)
        assertEquals(emptyList<String>(), texts())
    }

    @Test
    fun announce_sessionWithReminderCancelled_isLoudOnce() = app.scope.runTest {
        remind()
        cancelTalk()
        app.data.planNews.report(listOf(cancelled("talk"), cancelled("late")))
        news.announce()

        val (loud, quiet) = shown.partition { it.channelId == REMINDER_CHANNEL }.let { it.first.single() to it.second.single() }
        assertEquals("Title of talk" to "Cancelled", loud.extras.getString(Notification.EXTRA_TITLE) to loud.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("Title of late", quiet.extras.getString(Notification.EXTRA_TITLE))

        manager.cancelAll()
        app.data.planNews.report(listOf(cancelled("talk"), cancelled("late"), moved("a", from = "18:00")))
        news.announce()
        assertEquals(listOf("changes"), shown.map { it.channelId })
    }

    @Test
    fun announce_loudCancellationStillOnScreen_isNotShownTwice() = app.scope.runTest {
        remind()
        cancelTalk()
        app.data.planNews.report(listOf(cancelled("talk")))
        news.announce()

        app.data.planNews.report(listOf(cancelled("talk"), moved("a", from = "18:00")))
        news.announce()

        assertEquals(listOf("changes", REMINDER_CHANNEL), shown.map { it.channelId }.sorted())
        assertEquals(setOf("Title of talk", "Title of a"), titles.toSet())
        assertEquals(listOf("Now 15:00, fork"), texts())
    }

    @Test
    fun announce_changesTurnedOff_onlyTheLoudCancellationComes() = app.scope.runTest {
        val channel = manager.getNotificationChannel("changes")
        channel.importance = NotificationManager.IMPORTANCE_NONE
        remind()
        cancelTalk()
        app.data.planNews.report(listOf(cancelled("talk"), cancelled("late")))
        news.announce()
        assertEquals(listOf(REMINDER_CHANNEL), shown.map { it.channelId })
        assertEquals(listOf("Title of talk"), titles)

        manager.cancelAll()
        news.announce()
        assertEquals(emptyList<String>(), titles)

        channel.importance = NotificationManager.IMPORTANCE_LOW
        news.announce()
        assertEquals(listOf("Title of talk · Title of late"), texts())
    }

    @Test
    fun announce_cancelledOrMovedLessThanAnHourBefore_isLoud() = app.scope.runTest {
        moveTo("13:21")
        app.data.planNews.expectedStarts = mapOf(SessionId("a") to at("14:20"), SessionId("b") to at("14:21"))
        app.data.planNews.report(listOf(cancelled("a"), cancelled("b"), moved("c", from = "14:20"), moved("d", from = "14:21")))

        news.announce()

        assertEquals(setOf("Title of a", "Title of c"), loudTitles())
        assertEquals(listOf("Title of b · Title of d"), texts())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel(REMINDER_CHANNEL).importance)
    }

    /** Whatever is not Going was only a thought, and another room or end keeps nobody from going. */
    @Test
    fun announce_soonButNothingToHurryFor_isQuiet() = app.scope.runTest {
        moveTo("14:00")
        val moved = moved("end").change as PlanChange.Moved
        val place = PlaceChange(SessionPlace(here.id, null), SessionPlace(fork.id, null))
        app.data.planNews.picks = mapOf(SessionId("maybe") to PickState.Maybe, SessionId("later") to PickState.WatchLater)
        app.data.planNews.expectedStarts =
            listOf("room", "back", "over", "heard").associate { SessionId(it) to at("14:20") } +
            mapOf(SessionId("over") to at("14:00"), SessionId("heard") to at("15:00"))
        app.data.planNews.report(
            listOf(
                moved("maybe"),
                moved("later"),
                UnseenChange(moved.copy(oldStart = moved.newStart), oldRoom = null, place = "fork"),
                UnseenChange(PlanChange.RoomChanged(SessionId("room"), "Title of room", place), here, "fork"),
                UnseenChange(PlanChange.Reinstated(SessionId("back"), "Title of back", at("14:20"), at("15:00"), place.new), null, "fork"),
                cancelled("over"),
                // The visitor knows the new time already, and only its place is news.
                moved("heard"),
            ),
        )

        news.announce()

        assertEquals(listOf("changes"), shown.map { it.channelId })
        assertEquals("7 changes in your plan", titles.single())
    }

    @Test
    fun announce_remindersOff_isQuiet() = app.scope.runTest {
        app.data.settingsRepository.update { it.copy(reminders = false) }
        moveTo("14:00")
        app.notifications.reminders.reschedule()
        app.data.planNews.report(listOf(moved("a")))

        news.announce()

        assertEquals(listOf("changes"), shown.map { it.channelId })
    }

    @Test
    fun announce_moreNewsWithALoudOne_isNotLoudAgain() = app.scope.runTest {
        moveTo("14:00")
        app.data.planNews.report(listOf(moved("a")))
        news.announce()
        assertEquals(setOf("Title of a"), loudTitles())
        manager.cancelAll()

        app.data.planNews.report(listOf(moved("a"), cancelled("late")))
        news.announce()

        assertEquals(emptySet<String>(), loudTitles())
        assertEquals(listOf("Title of a · Title of late"), texts())
    }

    @Test
    fun announce_deviceFull_isLoudOnlyOnce() = app.scope.runTest {
        moveTo("14:00")
        app.data.planNews.report(listOf(moved("a")))
        app.data.planNews.failing = true
        news.announce()
        assertEquals(setOf("Title of a"), loudTitles())
        manager.cancelAll()

        news.announce()

        assertEquals(emptySet<String>(), loudTitles())
        assertEquals(listOf("Now 15:00, fork"), texts())
    }

    @Test
    fun announce_loudMoveThenCancelled_isLoudAgainInItsPlace() = app.scope.runTest {
        moveTo("14:00")
        app.data.planNews.report(listOf(moved("a")))
        news.announce()

        moveTo("14:30")
        app.data.planNews.expectedStarts = mapOf(SessionId("a") to at("15:00"))
        app.data.planNews.report(listOf(cancelled("a")))
        news.announce()

        assertEquals(listOf(REMINDER_CHANNEL to "Cancelled"), shown.map { it.channelId to it.extras.getString(Notification.EXTRA_TEXT) })
    }

    /** A new title alone is no news, so nothing would come in place of the loud notification. */
    @Test
    fun start_loudMoveWithANewTitle_stays() = app.scope.runTest {
        moveTo("14:00")
        app.notifications.start()
        app.data.planNews.report(listOf(moved("a")))
        runCurrent()
        assertEquals(setOf("Title of a"), loudTitles())

        val change = moved("a").change as PlanChange.Moved
        app.data.planNews.report(listOf(moved("a").copy(change = change.copy(title = "MOVED Title of a"))))
        runCurrent()

        assertEquals(setOf("Title of a"), loudTitles())
        assertEquals(emptyList<String>(), quietTitles())
    }

    @Test
    fun announce_loudMoveOutdatedByQuietNews_goesAway() = app.scope.runTest {
        moveTo("14:00")
        app.data.planNews.report(listOf(moved("a")))
        news.announce()

        app.data.planNews.expectedStarts = mapOf(SessionId("a") to at("15:00"))
        app.data.planNews.report(listOf(moved("a").copy(place = "modify")))
        news.announce()

        assertEquals(listOf("changes"), shown.map { it.channelId })
        assertEquals(listOf("Now 15:00, modify"), texts())
    }

    /** Whoever turned off the quiet news never heard of the time that the reminder was for. */
    @Test
    fun announce_reminderOnScreenLosesItsTime_isLoud() = app.scope.runTest {
        remind()
        moveTalk("16:00")
        assertEquals(emptyList<String>(), titles)
        app.data.planNews.expectedStarts = mapOf(app.talk.id to at("18:00"))
        app.data.planNews.report(listOf(moved("talk"), moved("late", from = "18:00")))

        news.announce()

        assertEquals(setOf("Title of talk"), loudTitles())
        assertEquals(listOf("Title of late"), quietTitles())
    }

    @Test
    fun announce_movedButStillDue_isOnlyTheReminder() = app.scope.runTest {
        remind()
        moveTalk("14:22")
        app.data.planNews.report(listOf(moved("talk")))

        news.announce()

        assertEquals(listOf(REMINDER_CHANNEL), shown.map { it.channelId })
        assertEquals(emptyList<String>(), texts())
    }

    @Test
    fun announce_notGoingAnyMore_forgetsTheLostReminder() = app.scope.runTest {
        remind()
        moveTalk("16:00")
        app.data.planRepository.setPick(app.talk.id, PickState.Maybe)
        app.notifications.reminders.reschedule()
        app.data.planNews.picks = mapOf(app.talk.id to PickState.Maybe)
        app.data.planNews.report(listOf(moved("talk")))

        news.announce()

        assertEquals(emptySet<String>(), loudTitles())
    }

    @Test
    fun reminder_afterALoudMove_takesItsPlace() = app.scope.runTest {
        app.data.planRepository.setPick(app.talk.id, PickState.Going)
        moveTo("13:50")
        moveTalk("14:40")
        app.data.planNews.report(listOf(moved("talk"), moved("a")))
        news.announce()
        assertEquals(setOf("Title of talk", "Title of a"), loudTitles())

        moveTo("14:35")
        app.notifications.reminders.reschedule()

        val lines = shown.filter { it.channelId == REMINDER_CHANNEL }.flatMap { it.newsLines() }
        assertEquals(listOf("Title of a"), lines.map { it.title })
    }

    @Test
    fun start_loudMoveSeenInTheApp_goesAway() = app.scope.runTest {
        app.notifications.start()
        moveTo("14:00")
        app.data.planNews.report(listOf(moved("a")))
        runCurrent()
        assertEquals(setOf("Title of a"), loudTitles())

        app.data.planNews.markSeen(listOf(moved("a")))
        runCurrent()
        assertEquals(emptyList<String>(), titles)
    }

    @Test
    fun announce_cancelledSessionHasBegun_isQuiet() = app.scope.runTest {
        remind()
        cancelTalk()
        app.clock.advanceBy(at("14:20") - app.clock.now())
        app.data.planNews.expectedStarts = mapOf(app.talk.id to app.talk.start)
        app.data.planNews.report(listOf(cancelled("talk")))

        news.announce()

        assertEquals(listOf("changes"), shown.map { it.channelId })
    }

    @Test
    fun announce_begunWhileTheReminderStays_isQuiet() = app.scope.runTest {
        remind()
        app.clock.advanceBy(at("14:20") - app.clock.now())
        app.data.planNews.expectedStarts = mapOf(app.talk.id to app.talk.start)
        app.data.planNews.report(listOf(cancelled("talk")))

        news.announce()

        assertEquals(listOf("changes"), shown.map { it.channelId })
    }

    /** The reminder can still be there, if the plan could not be read since. */
    @Test
    fun announce_cancelledWhileTheReminderStays_replacesIt() = app.scope.runTest {
        remind()
        app.data.planNews.report(listOf(cancelled("talk")))

        news.announce()

        assertEquals(listOf(REMINDER_CHANNEL), shown.map { it.channelId })
        assertEquals("Cancelled", shown.single().extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun announce_cancelledAfterADismissedReminder_isLoud() = app.scope.runTest {
        remind()
        manager.cancelAll()
        app.notifications.launch { onDismissed(checkNotNull(app.talk.reminder())) }.join()
        cancelTalk()
        app.data.planNews.expectedStarts = mapOf(app.talk.id to app.talk.start)
        app.data.planNews.report(listOf(cancelled("talk")))

        news.announce()

        assertEquals(listOf(REMINDER_CHANNEL), shown.map { it.channelId })
    }

    @Test
    fun start_loudCancellationTakenBack_goesAgain() = app.scope.runTest {
        remind()
        app.notifications.start()
        cancelTalk()
        app.data.planNews.report(listOf(cancelled("talk")))
        runCurrent()
        assertEquals(listOf("Cancelled"), shown.map { it.extras.getString(Notification.EXTRA_TEXT) })

        app.data.planNews.report(emptyList())
        runCurrent()
        assertEquals(emptyList<String>(), titles)
    }

    @Test
    fun reminder_afterTheChange_takesItsPlace() = app.scope.runTest {
        app.data.planNews.report(listOf(moved("talk"), moved("late")))
        news.announce()
        assertEquals(listOf("Title of talk · Title of late"), texts())

        remind()
        assertEquals(setOf("Title of talk", "Title of late"), titles.toSet())
        assertEquals(listOf("Now 15:00, fork"), texts())

        manager.cancelAll()
        app.notifications.reminders.reschedule()
        assertEquals(listOf("Title of talk"), titles)
    }

    @Test
    fun announce_yesterdaysRecordingUnread_staysInTheList() = app.scope.runTest {
        app.data.recordingNews.report(listOf(recorded("a")))
        news.announce()
        app.data.recordingNews.report(listOf(recorded("b")))
        news.announce()
        assertEquals(listOf("2 recordings are out"), titles)

        manager.cancelAll()
        app.data.recordingNews.report(listOf(recorded("c")))
        news.announce()
        assertEquals(listOf("1 recording is out"), titles)
    }

    @Test
    fun start_changeTakenBack_leavesTheOthers() = app.scope.runTest {
        app.notifications.start()
        app.data.planNews.report(listOf(cancelled("a"), cancelled("b")))
        runCurrent()

        app.data.planNews.report(listOf(cancelled("b")))
        runCurrent()

        assertEquals(listOf("Title of b"), titles)
    }

    /** Lets the reminder for the talk come. */
    private suspend fun remind() {
        app.data.planRepository.setPick(app.talk.id, PickState.Going)
        app.clock.advanceBy(at("14:12") - app.clock.now())
        app.notifications.reminders.reschedule()
    }

    /** What the schedule does with it, as far as the reminders see it. */
    private suspend fun cancelTalk() {
        app.schedule.serve(listOf(app.talk.copy(cancelled = true), session("late", "18:00")))
        app.schedule.sync()
        app.notifications.reminders.reschedule()
    }

    private suspend fun moveTalk(start: String) {
        app.schedule.serve(listOf(session("talk", start), session("late", "18:00")))
        app.schedule.sync()
        app.notifications.reminders.reschedule()
    }

    private fun moveTo(time: String) = app.clock.advanceBy(at(time) - app.clock.now())

    /** The titles of the changes that are as loud as a reminder. */
    private fun loudTitles(): Set<String> =
        shown.filter { it.channelId == REMINDER_CHANNEL }.flatMap { it.newsLines() }.mapTo(HashSet()) { it.title }

    private fun quietTitles(): List<String> =
        shown.filter { it.channelId == "changes" }.flatMap { it.newsLines() }.map { it.title }

    private fun Session.reminder() = Reminder(id, title, "fork", start, leaveAt = null)

    /** What the notifications about changes say. */
    private fun texts(): List<String> =
        shown.filter { it.channelId == "changes" }.map { it.extras.getString(Notification.EXTRA_TEXT).orEmpty() }

    @Test
    @Config(qualifiers = "de")
    fun start_changesInTheApp_areAnnouncedUntilSeen() = app.scope.runTest {
        app.notifications.start()
        app.data.planNews.report(listOf(cancelled("a")))
        runCurrent()
        assertEquals(listOf("Abgesagt"), texts())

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
