package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.departureAt
import app.taktfahrplan.core.model.nextUp
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakePlanRepository
import app.taktfahrplan.core.testing.FakePositionRepository
import app.taktfahrplan.core.testing.FakeScheduleRepository
import app.taktfahrplan.core.testing.FakeSettingsRepository
import app.taktfahrplan.core.testing.saveOwn
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** When a reminder comes, what it says and when it goes, in a day without a phone. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: control over virtual time
class LeaveRemindersTest {
    private val clock = FakeClock(at("12:00"))
    private val alarms = FakeReminderAlarms()
    private val notifications = FakeReminderNotifications()
    private val memory = FakeReminderMemory()

    /** How old the schedule may be for each load that was handed to the system. */
    private val requestedSyncs = mutableListOf<Duration>()
    private val settings = FakeSettingsRepository()
    private val position = FakePositionRepository(clock)
    private val talk = session("talk", "14:20")
    private val late = session("late", "18:00")
    private var schedule = FakeScheduleRepository(listOf(talk, late), rooms, clock)
    private var plan = FakePlanRepository(schedule)

    @Test
    fun schedule_goingWithTenMinuteWalk_showsTwentyFiveMinutesBefore() = runTest {
        val reminders = planned(talk)

        reminders.reschedule()

        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        assertEquals(at("14:10"), alarms.reminders.single().leaveAt)

        moveTo("13:55")
        reminders.reschedule()

        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(emptyMap<String, Instant>(), alarms.times)
    }

    @Test
    fun schedule_maybe_hasNoReminder() = runTest {
        val reminders = planned(talk, state = PickState.Maybe)
        plan.setPick(late.id, PickState.WatchLater)

        reminders.reschedule()

        assertEquals(emptyMap<String, Instant>(), alarms.times)
        assertNull(alarms.updateAt)
    }

    @Test
    fun schedule_ownEntry_hasNoReminder() = runTest {
        val reminders = planned()
        plan.saveOwn(PlanItem.Own(0, "Dinner", at("14:00"), at("15:00"), fork.id))

        reminders.reschedule()

        assertEquals(emptyMap<String, Instant>(), alarms.times)
    }

    @Test
    fun schedule_unknownWalk_remindsTenMinutesBefore() = runTest {
        val reminders = planned(talk, from = null)

        reminders.reschedule()

        assertEquals(mapOf("talk" to at("14:10")), alarms.times)
    }

    /** Without its place it would count as unknown, and the reminder would come too late for a long way. */
    @Test
    fun schedule_roomAddedDuringTheCongress_remindsWithAnEstimate() = runTest {
        val added = Room(RoomId("room-added"), "added", fork.hall, point = null)
        val inIt = session("in it", "14:20", added)
        schedule = FakeScheduleRepository(listOf(inIt), rooms + (added.id to added), clock)
        plan = FakePlanRepository(schedule)
        val reminders = planned(inIt)

        reminders.reschedule()

        val reminder = alarms.reminders.single()
        val estimate = checkNotNull(measured.among(rooms.values + added).minutes(here.id, added.id)).minutes
        assertTrue("Only $estimate", estimate >= 10.minutes)
        assertEquals(inIt.start - estimate, reminder.leaveAt)
        assertEquals(inIt.start - estimate - 15.minutes, reminder.showFrom)
        assertTrue(reminder.isEstimate)
        assertEquals("added", reminder.place)
    }

    @Test
    fun schedule_alreadyInTheRoom_remindsFifteenMinutesBefore() = runTest {
        val reminders = planned(talk)
        position.setRoom(fork.id)

        reminders.reschedule()

        assertEquals(mapOf("talk" to at("14:05")), alarms.times)
    }

    @Test
    fun schedule_pickedTooLateForTheAlarm_showsAtOnce() = runTest {
        moveTo("14:12")
        val reminders = planned(talk)

        reminders.reschedule()

        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun schedule_overlappingPicks_remindsOfBoth() = runTest {
        val other = session("other", "14:15", modify)
        schedule(talk, other)
        val reminders = planned(talk, other)

        reminders.reschedule()

        assertEquals(mapOf("talk" to at("13:55"), "other" to at("13:56")), alarms.times)
    }

    @Test
    fun schedule_anyMinute_saysWhatNowSays() = runTest {
        val reminders = planned(talk)
        for (minute in 0..<25) {
            clock.advanceBy(at("13:55") + minute.minutes - clock.now())
            reminders.reschedule()

            val next = nextUp(schedule.sessions.first(), clock.now(), here.id, plan.plan.first(), measured.among(rooms.values))
            val expected = if (next?.departureAt(clock.now()) == Departure.LeaveNow) Phase.LeaveNow else Phase.LeaveLater
            assertEquals("After $minute minutes", expected, notifications["talk"]?.phaseAt(clock.now()))
            assertEquals(next?.leaveAt, notifications["talk"]?.leaveAt)
        }
    }

    @Test
    fun reschedule_sessionMoved_replacesAlarm() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()

        schedule.serve(listOf(session("talk", "16:00", modify), late))
        schedule.sync()
        reminders.reschedule()

        assertEquals(mapOf("talk" to at("15:41")), alarms.times)
        assertEquals("modify", alarms.reminders.single().place)
    }

    @Test
    fun reschedule_shownSessionMovesToLater_takesItBackAndRemindsAgain() = runTest {
        val reminders = shown(talk)

        schedule.serve(listOf(session("talk", "16:00"), late))
        schedule.sync()
        reminders.reschedule()

        assertEquals(emptyList<String>(), notifications.ids)
        assertEquals(mapOf("talk" to at("15:35")), alarms.times)
    }

    @Test
    fun reschedule_sessionCancelled_removesAlarmAndNotification() = runTest {
        val reminders = shown(talk, late)
        assertEquals(mapOf("late" to at("17:35")), alarms.times)

        schedule.serve(listOf(session("something else", "20:00")))
        schedule.sync()
        reminders.reschedule()

        assertEquals(emptyMap<String, Instant>(), alarms.times)
        assertEquals(emptyList<String>(), notifications.ids)
    }

    @Test
    fun reschedule_unreadablePlan_keepsAlarmsAndNotifications() = runTest {
        val reminders = shown(talk, late)

        plan.unreadable = true
        reminders.reschedule()

        assertEquals(mapOf("late" to at("17:35")), alarms.times)
        assertEquals(listOf("talk"), notifications.ids)
    }

    @Test
    fun reschedule_planReadableAgain_goesOn() = runTest {
        val reminders = planned(talk)
        plan.unreadable = true
        launch {
            delay(1.seconds)
            plan.unreadable = false
        }

        reminders.reschedule()

        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
    }

    @Test
    fun restore_planReadableAfterFiveSeconds_setsAlarms() = runTest {
        val reminders = planned(talk)
        plan.unreadable = true
        launch {
            delay(5.seconds)
            plan.unreadable = false
        }

        reminders.restore()

        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        assertNull(alarms.retryAt)
    }

    @Test
    fun restore_planNeverReadable_triesOnceMoreAFewMinutesLater() = runTest {
        val reminders = planned(talk)
        plan.unreadable = true

        reminders.restore()

        assertEquals(at("12:03"), alarms.retryAt)
        // The system ends a receiver that takes longer than ten seconds.
        assertTrue("Took $currentTime ms", currentTime < 9_000)
    }

    @Test
    fun retry_planReadableByThen_setsAlarms() = runTest {
        val reminders = planned(talk)
        plan.unreadable = true
        reminders.restore()

        moveTo("12:03")
        plan.unreadable = false
        reminders.retry()

        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        assertNull(alarms.retryAt)
    }

    @Test
    fun retry_planStillUnreadable_isTheLastOne() = runTest {
        val reminders = planned(talk)
        plan.unreadable = true
        reminders.restore()

        moveTo("12:03")
        reminders.retry()

        assertEquals(at("12:03"), alarms.retryAt)
    }

    @Test
    fun reschedule_scheduleWithoutThePick_keepsAlarms() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        val before = alarms.times

        // What a schedule looks like that could not be read. The plan still has the session.
        val unread = reminders(FakeScheduleRepository(clock = clock))
        unread.reschedule()

        assertEquals(before, alarms.times)
    }

    @Test
    fun reschedule_remindersOff_cancelsEverything() = runTest {
        val reminders = shown(talk, late)

        settings.update { it.copy(reminders = false) }
        plan.unreadable = true
        reminders.reschedule()

        assertEquals(emptyMap<String, Instant>(), alarms.times)
        assertNull(alarms.updateAt)
        assertEquals(emptyList<String>(), notifications.ids)
    }

    @Test
    fun reminder_leavingTime_saysSoWithoutAnotherSound() = runTest {
        val reminders = shown(talk)
        assertEquals(Phase.LeaveLater, notifications["talk"]?.phaseAt(clock.now()))
        assertEquals(at("14:05"), alarms.updateAt)

        moveTo("14:10")
        reminders.onAlarm(null)

        assertEquals(Phase.LeaveNow, notifications["talk"]?.phaseAt(clock.now()))
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun reminder_start_goesAway() = runTest {
        val reminders = shown(talk)

        moveTo("14:20")
        reminders.reschedule()

        assertEquals(emptyList<String>(), notifications.ids)
    }

    @Test
    fun reminder_alarmAMillisecondEarly_showsIt() = runTest {
        val reminders = planned(talk)
        clock.advanceBy(at("13:55") - clock.now() - 0.001.seconds)

        reminders.reschedule()

        assertEquals(listOf("talk"), notifications.ids)
    }

    @Test
    fun reminder_beforeShowing_refreshesSchedule() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        assertEquals(at("13:50"), alarms.updateAt)

        moveTo("13:50")
        schedule.serve(listOf(session("talk", "14:20", modify), late))
        reminders.onAlarm(null)

        assertEquals(1, schedule.syncCount)
        assertEquals(emptyList<String>(), notifications.ids)
        assertEquals(mapOf("talk" to at("14:01")), alarms.times)
    }

    /** Otherwise all phones with the same next session ask the server in the same second. */
    @Test
    fun reminder_refresh_isSpreadOverTheDevices() = runTest {
        memory.offset = 200.seconds
        val reminders = planned(talk)

        reminders.reschedule()
        assertEquals(at("13:50") - 200.seconds, alarms.updateAt)
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)

        moveTo("13:55")
        reminders.reschedule()
        assertEquals(at("14:05") - 200.seconds, alarms.updateAt)
    }

    @Test
    fun reminder_scheduleJustLoaded_asksTheServerOnlyOnce() = runTest {
        memory.offset = 4.minutes
        val reminders = planned(talk)
        reminders.reschedule()

        moveTo("13:46")
        reminders.onAlarm(null)
        assertEquals(1, schedule.syncCount)
        moveTo("13:55")
        reminders.onAlarm(alarms.reminders.single())
        assertEquals(1, schedule.syncCount)

        moveTo("14:01")
        reminders.onAlarm(null)
        assertEquals(2, schedule.syncCount)
        assertEquals(at("14:10"), alarms.updateAt)
        moveTo("14:10")
        reminders.onAlarm(null)
        assertEquals(2, schedule.syncCount)
        assertEquals(Phase.LeaveNow, notifications["talk"]?.phaseAt(clock.now()))
    }

    /** The hourly load comes at any time. If it counted, all phones would ask at the reminder itself. */
    @Test
    fun reminder_scheduleLoadedShortlyBeforeTheRefresh_loadsUnlessItStaysCurrent() = runTest {
        for ((loadedAt, requests) in listOf("13:43" to 2, "13:45" to 1)) {
            moveTo("12:00")
            notifications.cancel(talk.id)
            schedule(talk, late)
            memory.offset = 4.minutes
            val reminders = planned(talk)
            moveTo(loadedAt)
            schedule.sync()

            moveTo("13:46")
            reminders.onAlarm(null)
            assertEquals("Loaded at $loadedAt", requests, schedule.syncCount)

            moveTo("13:55")
            reminders.onAlarm(alarms.reminders.single())
            assertEquals("Loaded at $loadedAt", requests, schedule.syncCount)
        }
    }

    @Test
    fun reminder_unknownWalk_loadsOnceMoreBeforeTheStart() = runTest {
        memory.offset = 2.minutes
        val reminders = planned(talk, from = null)
        reminders.reschedule()
        assertEquals(at("14:03"), alarms.updateAt)
        moveTo("14:03")
        reminders.onAlarm(null)
        moveTo("14:10")
        reminders.onAlarm(alarms.reminders.single())
        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(1, schedule.syncCount)
        assertEquals(at("14:13"), alarms.updateAt)

        schedule.serve(listOf(late))
        moveTo("14:13")
        reminders.onAlarm(null)

        assertEquals(2, schedule.syncCount)
        assertEquals(emptyList<String>(), notifications.ids)
        assertNull(alarms.updateAt)
    }

    @Test
    fun reminder_earlierRefreshFailed_triesAgain() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        schedule.syncError = SyncError.Offline
        moveTo("13:50")
        reminders.onAlarm(null)

        moveTo("13:55")
        reminders.onAlarm(alarms.reminders.single())

        assertEquals(2, schedule.syncCount)
    }

    @Test
    fun reminder_refreshFailsOrHangs_showsOnTime() = runTest {
        val failures = listOf<FakeScheduleRepository.() -> Unit>(
            { syncError = SyncError.Offline },
            { syncDuration = 10.hours },
        )
        for (failure in failures) {
            schedule(talk, late)
            val reminders = planned(talk)
            reminders.reschedule()
            schedule.failure()
            moveTo("13:55")
            val began = currentTime

            val alarm = backgroundScope.launch { reminders.onAlarm(alarms.reminders.single()) }
            runCurrent()

            assertEquals(listOf("talk"), notifications.ids)
            assertEquals(began, currentTime)
            // The system ends a receiver that takes longer than ten seconds.
            alarm.join()
            assertTrue("Took ${currentTime - began} ms", currentTime - began < 9_000)
            assertEquals(listOf("talk"), notifications.ids)
            notifications.cancel(talk.id)
            clock.advanceBy(at("12:00") - clock.now())
        }
    }

    /** The process can end after the receiver has, and with it a download on a slow network. */
    @Test
    fun reminder_oldSchedule_isAlsoLoadedByTheSystem() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        assertEquals(emptyList<Duration>(), requestedSyncs)

        moveTo("13:50")
        reminders.onAlarm(null)
        assertEquals(listOf(5.minutes), requestedSyncs)

        moveTo("13:55")
        reminders.onAlarm(alarms.reminders.single())
        assertEquals(1, requestedSyncs.size)
    }

    @Test
    fun reminder_scheduleOlderThanTwoHours_saysFromWhen() = runTest {
        schedule.syncError = SyncError.Offline
        val reminders = planned(talk)
        moveTo("13:55")
        reminders.onAlarm(null)
        assertNull(notifications.schedulesFrom["talk"])

        moveTo("14:10")
        reminders.onAlarm(null)
        assertEquals(at("12:00"), notifications.schedulesFrom["talk"])
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun start_unchangedScheduleIsLoaded_noLongerSaysFromWhen() = runTest {
        val reminders = planned(talk)
        moveTo("14:05")
        reminders.start()
        runCurrent()
        assertEquals(at("12:00"), notifications.schedulesFrom["talk"])

        schedule.sync()
        runCurrent()

        assertEquals(listOf("talk"), notifications.ids)
        assertNull(notifications.schedulesFrom["talk"])
    }

    @Test
    fun reminder_refreshIsSlow_updatesTheNotificationAfterwards() = runTest {
        val reminders = planned(talk)
        moveTo("13:55")
        schedule.syncDuration = 3.seconds
        schedule.serve(listOf(session("talk", "14:20", here), late))

        val alarm = launch { reminders.onAlarm(null) }
        runCurrent()
        assertEquals("fork", notifications["talk"]?.place)
        // The other room is nearer, but what is shown stays. It only says something else, and that aloud.
        alarm.join()

        assertEquals("here", notifications["talk"]?.place)
        assertEquals(listOf("talk", "talk"), notifications.alerts)
    }

    @Test
    fun reminder_unreadablePlan_showsWhatTheAlarmKnows() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        val alarm = alarms.reminders.single()
        plan.unreadable = true
        moveTo("13:55")
        val began = currentTime

        val firing = launch { reminders.onAlarm(alarm) }
        testScheduler.advanceTimeBy(1_001)

        assertEquals(alarm, notifications["talk"])
        firing.join()
        assertTrue("Took ${currentTime - began} ms", currentTime - began < 9_000)
    }

    @Test
    fun reminder_whileSomethingElseWaitsForThePlan_isNoLater() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        val alarm = alarms.reminders.single()
        plan.unreadable = true
        moveTo("13:55")

        backgroundScope.launch { reminders.reschedule() }
        backgroundScope.launch { reminders.onAlarm(alarm) }
        testScheduler.advanceTimeBy(1_001)

        assertEquals(alarm, notifications["talk"])
    }

    @Test
    fun reminder_unreadablePlanAfterTheStart_staysAway() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        val alarm = alarms.reminders.single()
        plan.unreadable = true
        moveTo("14:20")

        reminders.onAlarm(alarm)

        assertEquals(emptyList<String>(), notifications.ids)
    }

    @Test
    fun reminder_shownAgain_isSilent() = runTest {
        val reminders = shown(talk)

        reminders.reschedule()
        reminders.onAlarm(null)

        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun reminder_newProcess_doesNotSoundAgain() = runTest {
        shown(talk)

        reminders().reschedule()

        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun reminder_allowedOnlyLater_soundsThen() = runTest {
        notifications.allowed = false
        val reminders = shown(talk)
        assertEquals(emptyList<String>(), notifications.ids)

        notifications.allowed = true
        reminders.reschedule()

        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun reminder_swipedAway_staysAway() = runTest {
        val reminders = shown(talk)

        reminders.onDismissed(notifications.swipeAway("talk"))
        reminders.reschedule()
        moveTo("14:10")
        reminders().onAlarm(null)

        assertEquals(emptyList<String>(), notifications.ids)
        assertNull(alarms.updateAt)
    }

    @Test
    fun reminder_swipedAwayThenRoomChanges_comesBack() = runTest {
        val reminders = shown(talk)
        reminders.onDismissed(notifications.swipeAway("talk"))

        schedule.serve(listOf(session("talk", "14:20", modify), late))
        moveTo("14:05")
        reminders.onAlarm(null)

        assertEquals("modify", notifications["talk"]?.place)
        assertEquals(listOf("talk", "talk"), notifications.alerts)
    }

    private val talkAgain = talk.copy(id = SessionId("talk again"))

    /** The host deletes the talk and enters it again, possibly in another place. */
    private suspend fun enterAgain(session: Session = talkAgain) {
        schedule.serve(listOf(session, late))
        schedule.sync()
    }

    @Test
    fun enteredAgain_reminderOnScreen_staysWithoutASound() = runTest {
        val reminders = shown(talk)

        enterAgain()
        reminders.reschedule()

        assertEquals(listOf("talk again"), notifications.ids)
        assertEquals(listOf("talk"), notifications.alerts)

        // After a restart only what is on screen tells that it is known.
        reminders().reschedule()
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun enteredAgain_reminderOnScreenAfterARestart_staysWithoutASound() = runTest {
        shown(talk)

        enterAgain()
        reminders().reschedule()

        assertEquals(listOf("talk again"), notifications.ids)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun enteredAgain_reminderInAnotherRoom_isNews() = runTest {
        val reminders = shown(talk)

        enterAgain(talkAgain.copy(roomId = modify.id))
        reminders.reschedule()

        assertEquals("modify", notifications["talk again"]?.place)
        assertEquals(listOf("talk", "talk again"), notifications.alerts)
    }

    @Test
    fun twinPicked_reminderOnScreen_staysWithoutASound() = runTest {
        schedule(talk, talkAgain, late)
        val reminders = shown(talk)
        plan.setPick(talkAgain.id, PickState.Maybe)

        enterAgain()
        reminders.reschedule()

        assertEquals(listOf("talk again"), notifications.ids)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun enteredAgain_reminderSwipedAway_staysAway() = runTest {
        val reminders = shown(talk)
        reminders.onDismissed(notifications.swipeAway("talk"))

        enterAgain()
        reminders.reschedule()

        assertEquals(emptyList<String>(), notifications.ids)
    }

    @Test
    fun enteredAgain_positionExpired_keepsItsLeavingTime() = runTest {
        val reminders = shown(talk)
        position.expire()

        enterAgain()
        reminders.reschedule()

        assertEquals(at("14:10"), notifications["talk again"]?.leaveAt)
    }

    @Test
    fun reminder_positionExpires_keepsItsLeavingTime() = runTest {
        val reminders = shown(talk)

        position.expire()
        moveTo("14:00")
        reminders.reschedule()

        assertEquals(at("14:10"), notifications["talk"]?.leaveAt)
        assertEquals(at("14:05"), alarms.updateAt)
    }

    /** Whatever the reason to look at the plan is, and also if another process than the first one does. */
    @Test
    fun reminder_positionExpiresBeforeTheAlarm_keepsItsLeavingTime() = runTest {
        planned(talk).reschedule()
        assertEquals(at("13:50"), alarms.updateAt)

        position.expire()
        moveTo("13:50")
        reminders().onAlarm(null)
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)

        moveTo("13:55")
        reminders().onAlarm(alarms.reminders.single())
        assertEquals(at("14:10"), notifications["talk"]?.leaveAt)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    /** The room was chosen at 12:00, so it counts until 15:00, and its ways for the reminders up to 16:00. */
    @Test
    fun reminder_longAfterThePositionExpired_isBackToTenMinutesBefore() = runTest {
        val inTime = session("in time", "16:25")
        val tooLate = session("too late", "16:26")
        schedule(inTime, tooLate, late)
        planned(inTime, tooLate, late).reschedule()
        assertEquals(mapOf("in time" to at("16:00"), "too late" to at("16:01"), "late" to at("17:35")), alarms.times)

        position.expire()
        reminders().reschedule()

        assertEquals(mapOf("in time" to at("16:00"), "too late" to at("16:16"), "late" to at("17:50")), alarms.times)
    }

    @Test
    fun reminder_positionFromTheFuture_isBackToTenMinutesBefore() = runTest {
        planned(talk).reschedule()
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)

        position.expire()
        moveTo("11:00")
        reminders().reschedule()

        assertEquals(mapOf("talk" to at("14:10")), alarms.times)
    }

    /** Chosen at 4:00, so that only the new day at 6:00 makes a difference and not the time that has passed. */
    @Test
    fun reminder_nextCongressDay_isBackToTenMinutesBefore() = runTest {
        clock.advanceBy(at("04:00") + 1.days - clock.now())
        val morning = session("morning", "07:00").let { it.copy(start = it.start + 1.days, end = it.end + 1.days) }
        schedule(morning)
        planned(morning).reschedule()
        assertEquals(mapOf("morning" to morning.start - 25.minutes), alarms.times)

        position.expire()
        reminders().reschedule()

        assertEquals(mapOf("morning" to morning.start - 10.minutes), alarms.times)
    }

    @Test
    fun reminder_sessionInAnotherRoomHasBegun_leavesFromThere() = runTest {
        memory.offset = 2.minutes
        val first = session("first", "13:00", here)
        schedule(first, talk)
        val reminders = planned(first, talk, from = null)
        reminders.reschedule()
        assertEquals(mapOf("first" to at("12:50"), "talk" to at("14:10")), alarms.times)

        moveTo("12:58")
        reminders.reschedule()
        assertEquals(at("13:02"), alarms.updateAt)
        moveTo("13:02")
        reminders.onAlarm(null)

        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        assertEquals(at("14:10") to true, alarms.reminders.single().let { it.leaveAt to it.isEstimate })
    }

    @Test
    fun reminder_sessionHasBegunAndThePositionExpires_forgetsTheLeavingTime() = runTest {
        val first = session("first", "13:00", modify)
        schedule(first, talk)
        val reminders = planned(first, talk)
        reminders.reschedule()
        assertEquals(at("13:55"), alarms.times["talk"])

        moveTo("13:10")
        position.expire()
        reminders.reschedule()

        assertEquals(at("14:10"), alarms.times["talk"])
    }

    /** Nobody chose a room. The first session ends at 11:00, so its room counts until 14:00, and the ways from it until 15:00. */
    @Test
    fun reminder_assumedPlaceExpiresWhileShown_keepsItsLeavingTime() = runTest {
        val reminders = afterTheFirstSession(talk)
        moveTo("13:55")
        reminders.reschedule()
        assertEquals(listOf("talk"), notifications.ids)

        moveTo("14:10")
        reminders.onAlarm(null)

        assertEquals(at("14:10") to true, notifications["talk"]?.let { it.leaveAt to it.isEstimate })
        assertEquals(Phase.LeaveNow, notifications["talk"]?.phaseAt(clock.now()))
    }

    @Test
    fun reminder_assumedPlaceExpiresBeforeTheAlarm_keepsItsLeavingTime() = runTest {
        val soon = session("soon", "14:30")
        val reminders = afterTheFirstSession(soon)
        assertEquals(mapOf("soon" to at("14:05")), alarms.times)

        moveTo("14:01")
        reminders.reschedule()

        assertEquals(mapOf("soon" to at("14:05")), alarms.times)
    }

    @Test
    fun reminder_assumedPlaceExpiresAfterARoomSetBefore_keepsTheWaysFromTheAssumedOne() = runTest {
        val inTime = session("in time", "15:25")
        val tooLate = session("too late", "15:26")
        moveTo("09:30")
        val reminders = afterTheFirstSession(inTime, tooLate, from = modify.id)
        assertEquals(mapOf("in time" to at("15:00"), "too late" to at("15:01")), alarms.times)

        position.expire()
        moveTo("14:01")
        reminders.reschedule()

        assertEquals(mapOf("in time" to at("15:00"), "too late" to at("15:16")), alarms.times)
    }

    /** What the system does once there is a network again: it loads the schedule, then calls [LeaveReminders.reschedule]. */
    @Test
    fun reminder_systemLoadsANewRoom_leavesFromTheAssumedPlace() = runTest {
        val reminders = afterTheFirstSession(talk)
        schedule.syncError = SyncError.Offline
        moveTo("13:55")
        reminders.onAlarm(null)
        assertEquals(1, requestedSyncs.size)
        assertEquals(at("14:10") to true, notifications["talk"]?.let { it.leaveAt to it.isEstimate })

        schedule.syncError = null
        schedule.serve(listOf(session("first", "10:00", here).copy(end = at("11:00")), session("talk", "14:20", modify)))
        schedule.sync()
        reminders.reschedule()

        val shown = checkNotNull(notifications["talk"])
        assertEquals("modify", shown.place)
        val fromThere = checkNotNull(measured.among(rooms.values).between(here.id, modify.id)).minutes.minutes
        assertEquals(talk.start - fromThere to true, shown.leaveAt to shown.isEstimate)
    }

    /** The visitor was at a session from 10:00 to 11:00, and now it is 12:00. */
    private suspend fun TestScope.afterTheFirstSession(vararg sessions: Session, from: RoomId? = null): LeaveReminders {
        val first = session("first", "10:00", here).copy(end = at("11:00"))
        schedule(first, *sessions)
        val reminders = planned(first, *sessions, from = from)
        moveTo("12:00")
        reminders.reschedule()
        return reminders
    }

    @Test
    fun reminder_visitorSomewhereElse_forgetsTheLeavingTime() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()

        position.setRoom(modify.id)
        reminders.reschedule()
        assertEquals(mapOf("talk" to at("14:10")), alarms.times)

        position.expire()
        reminders.reschedule()
        assertEquals(mapOf("talk" to at("14:10")), alarms.times)
    }

    @Test
    fun reminder_roomChangesWithoutPosition_forgetsTheLeavingTime() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()

        position.expire()
        schedule.serve(listOf(session("talk", "14:20", modify), late))
        schedule.sync()
        reminders.reschedule()

        assertEquals(mapOf("talk" to at("14:10")), alarms.times)
    }

    @Test
    fun reminder_clockSetBackWhileShown_staysAndSoundsAgainOnlyIfItWentAway() = runTest {
        val reminders = shown(talk)

        moveTo("13:00")
        reminders.reschedule()
        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(listOf("talk"), notifications.alerts)
        assertEquals(at("14:05"), alarms.updateAt)

        moveTo("15:00")
        reminders.reschedule()
        assertEquals(emptyList<String>(), notifications.ids)

        moveTo("13:00")
        reminders.reschedule()
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        moveTo("13:55")
        reminders.onAlarm(alarms.reminders.single())
        assertEquals(listOf("talk", "talk"), notifications.alerts)
    }

    @Test
    fun reminder_twoInTheSameMinute_showsBothAndSoundsOnceForEach() = runTest {
        val other = session("other", "14:20")
        schedule(talk, other)
        val reminders = planned(talk, other)
        reminders.reschedule()
        val both = alarms.reminders
        assertEquals(mapOf("talk" to at("13:55"), "other" to at("13:55")), alarms.times)

        moveTo("13:55")
        both.map { launch { reminders.onAlarm(it) } }.joinAll()

        assertEquals(setOf("talk", "other"), notifications.ids.toSet())
        assertEquals(listOf("other", "talk"), notifications.alerts.sorted())
    }

    @Test
    fun reminder_twoInTheSameMinuteWithUnreadablePlan_showsBoth() = runTest {
        val other = session("other", "14:20")
        schedule(talk, other)
        val reminders = planned(talk, other)
        reminders.reschedule()
        plan.unreadable = true

        moveTo("13:55")
        alarms.reminders.map { launch { reminders.onAlarm(it) } }.joinAll()

        assertEquals(setOf("talk", "other"), notifications.ids.toSet())
        assertEquals(listOf("other", "talk"), notifications.alerts.sorted())
    }

    @Test
    fun reminder_visitorComesNearer_staysWithTheNewLeavingTime() = runTest {
        val reminders = shown(talk)

        position.setRoom(fork.id)
        reminders.reschedule()

        assertEquals(at("14:20"), notifications["talk"]?.leaveAt)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun skip_shownReminder_removesNotificationAndPick() = runTest {
        val reminders = shown(talk, late)

        reminders.skip(talk.id)

        assertEquals(setOf(late.id), plan.plan.first().picks.keys)
        assertEquals(emptyList<String>(), notifications.ids)
        assertEquals(mapOf("late" to at("17:35")), alarms.times)
    }

    @Test
    fun skip_planCannotBeStoredAndOldSchedule_stillSaysFromWhen() = runTest {
        schedule.syncError = SyncError.Offline
        val reminders = planned(talk)
        moveTo("14:10")
        reminders.onAlarm(null)
        plan.failing = true

        reminders.skip(talk.id)

        assertEquals(setOf("talk"), notifications.notSkipped)
        assertEquals(at("12:00"), notifications.schedulesFrom["talk"])
    }

    @Test
    fun skip_planCannotBeStored_keepsBothAndSaysSo() = runTest {
        val reminders = shown(talk)
        plan.failing = true

        reminders.skip(talk.id)

        assertEquals(setOf(talk.id), plan.plan.first().picks.keys)
        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(setOf("talk"), notifications.notSkipped)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    @Test
    fun start_changesOfPlanScheduleAndPosition_moveTheAlarms() = runTest {
        val reminders = planned()
        reminders.start()
        runCurrent()
        assertEquals(emptyMap<String, Instant>(), alarms.times)

        plan.setPick(talk.id, PickState.Going)
        runCurrent()
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)

        position.setRoom(modify.id)
        runCurrent()
        assertEquals(mapOf("talk" to at("14:10")), alarms.times)

        schedule.serve(listOf(session("talk", "15:00"), late))
        schedule.sync()
        runCurrent()
        assertEquals(mapOf("talk" to at("14:50")), alarms.times)

        settings.update { it.copy(reminders = false) }
        runCurrent()
        assertEquals(emptyMap<String, Instant>(), alarms.times)
    }

    @Test
    fun reminder_roomOnTheMap_hasItsWayEvenIfTheVisitorSeemsToBeThere() = runTest {
        val known = fork.copy(slug = "fork")
        schedule = FakeScheduleRepository(listOf(talk, late), rooms + (fork.id to known), clock)
        plan = FakePlanRepository(schedule)
        val reminders = planned(talk)
        reminders.reschedule()
        assertEquals("fork", alarms.reminders.single().wayTarget)

        position.setRoom(fork.id)
        reminders.reschedule()
        assertEquals("fork", alarms.reminders.single().wayTarget)
    }

    /** Congress Navi has seen the visitor in another place than the one they had chosen. */
    @Test
    fun alarm_naviKnowsThePlace_hasTheWayFromThere() = runTest {
        val reminders = planned(talk, from = modify.id)
        reminders.reschedule()
        assertEquals(mapOf("talk" to at("14:10")), alarms.times)
        moveTo("14:05")
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)

        reminders.onAlarm(null)

        assertEquals(at("14:10"), notifications["talk"]?.leaveAt)
        assertEquals(listOf("talk"), notifications.alerts)
    }

    /** The place itself is in no file, so after a restart only what followed from it is left. */
    @Test
    fun alarm_naviPlaceExpired_keepsTheLeavingTime() = runTest {
        moveTo("13:00")
        val reminders = planned(talk, from = null)
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)
        position.refresh()
        reminders.reschedule()
        val alarm = alarms.reminders.single()
        assertEquals(mapOf("talk" to at("13:55")), alarms.times)
        position.navi = null
        position.expire()

        moveTo("13:55")
        reminders().onAlarm(alarm)

        assertEquals(at("14:10"), notifications["talk"]?.leaveAt)
    }

    /** Measured at 12:00, so it counts until 12:15, and its ways for the reminders up to 13:15. */
    @Test
    fun reminder_longAfterTheNaviPlaceExpired_isBackToTenMinutesBefore() = runTest {
        val inTime = session("in time", "13:40")
        val tooLate = session("too late", "13:41")
        schedule(inTime, tooLate)
        val reminders = planned(inTime, tooLate, from = null)
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)
        position.refresh()
        reminders.reschedule()
        assertEquals(mapOf("in time" to at("13:15"), "too late" to at("13:16")), alarms.times)

        position.expire()
        reminders().reschedule()

        assertEquals(mapOf("in time" to at("13:15"), "too late" to at("13:31")), alarms.times)
    }

    /** The room was chosen at 12:00, so it outlasts what Congress Navi said at 14:50, and its ways count up to 16:00. */
    @Test
    fun reminder_naviMeasuredAfterTheRoomWasChosen_keepsTheWaysAsLongAsTheLatestOfBoth() = runTest {
        val inTime = session("in time", "16:25")
        val tooLate = session("too late", "16:36")
        schedule(inTime, tooLate)
        val reminders = planned(inTime, tooLate)
        moveTo("14:50")
        position.navi = Position(here.id, PositionSource.Navi, precisionMeters = 5.0)
        position.refresh()
        reminders.reschedule()
        assertEquals(mapOf("in time" to at("16:00"), "too late" to at("16:11")), alarms.times)

        position.expire()
        moveTo("15:06")
        reminders().reschedule()

        assertEquals(mapOf("in time" to at("16:00"), "too late" to at("16:26")), alarms.times)
    }

    @Test
    fun alarm_naviHangs_remindsAllTheSame() = runTest {
        val reminders = planned(talk)
        reminders.reschedule()
        position.onRefresh = { awaitCancellation() }
        moveTo("13:55")

        val before = currentTime
        reminders.onAlarm(null)

        assertEquals(listOf("talk"), notifications.ids)
        assertEquals(1_000L, currentTime - before)
    }

    private fun schedule(vararg sessions: Session) {
        schedule = FakeScheduleRepository(sessions.toList(), rooms, clock)
        plan = FakePlanRepository(schedule)
    }

    /** Reminders for a visitor who is [from] somewhere, or nowhere known. */
    private suspend fun TestScope.planned(
        vararg sessions: Session,
        state: PickState = PickState.Going,
        from: RoomId? = here.id,
    ): LeaveReminders {
        sessions.forEach { plan.setPick(it.id, state) }
        if (from != null) position.setRoom(from)
        return reminders()
    }

    /** The same at the time when the reminder of the talk is on screen. */
    private suspend fun TestScope.shown(vararg sessions: Session): LeaveReminders {
        val reminders = planned(*sessions)
        moveTo("13:55")
        reminders.reschedule()
        return reminders
    }

    private fun TestScope.reminders(schedule: FakeScheduleRepository = this@LeaveRemindersTest.schedule) = LeaveReminders(
        planRepository = plan,
        whatsNext = WhatsNext(plan, schedule, position, clock, StandardTestDispatcher(testScheduler)) { measured },
        scheduleRepository = schedule,
        scheduleSync = ScheduleSync(schedule, backgroundScope, clock),
        settingsRepository = settings,
        alarms = alarms,
        notifications = notifications,
        memory = memory,
        clock = clock,
        scope = backgroundScope,
        requestSync = requestedSyncs::add,
        refreshPosition = position::refresh,
    )

    private fun moveTo(time: String) = clock.advanceBy(at(time) - clock.now())
}
