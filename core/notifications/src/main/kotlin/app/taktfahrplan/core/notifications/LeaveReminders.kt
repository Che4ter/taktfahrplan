package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.data.ChangeToTell
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScheduleSync
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.data.positionCountsFor
import app.taktfahrplan.core.data.removePick
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.congressDayOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * How long before a reminder, before it is time to leave and before a start without a way the schedule is loaded again, so
 * that it is right at that moment. Each device adds its [ReminderMemory.refreshOffset].
 */
private val refreshBefore = 5.minutes

/** Longer than [refreshBefore] with any offset, so that the reminder itself needs no second look at the server. */
private val scheduleCurrentFor = 10.minutes

/** From this age on a reminder says from when the schedule is, because time and room may have changed since. */
private val scheduleOldAfter = 2.hours

/** An alarm can come a moment before its time, because the system counts from the start of the device. */
private val tolerance = 1.seconds

// Together these stay below the ten seconds after which the system may end a receiver.
private val positionLimit = 1.seconds
private val alarmReadingLimit = 1.seconds
private val refreshLimit = 5.seconds
private val readingLimit = 3.seconds

/** After a restart nothing else looks at the plan soon, so this takes nearly all the time a receiver has. */
private val restoringLimit = 8.seconds

/** How long after the end of a position the leaving times that followed from it still count. */
private val waysOutlastPosition = 1.hours

/** How long before its start a visitor may already be on the way to a session. */
private val mayBeOnTheWay = 60.minutes

/** How long after a restart to look again, if the plan could not be read until then. */
private val retryAfter = 3.minutes

/**
 * Reminds the visitor to leave for the Going picks. What is due follows from the plan and the time alone, so it does not
 * matter which alarm or change of data was the reason to look, or whether one was missed.
 *
 * [scope] has to live as long as the process.
 */
internal class LeaveReminders(
    private val planRepository: PlanRepository,
    whatsNext: WhatsNext,
    /** Only for the age of the schedule, all else comes from [WhatsNext]. */
    private val scheduleRepository: ScheduleRepository,
    private val scheduleSync: ScheduleSync,
    settingsRepository: SettingsRepository,
    private val alarms: ReminderAlarms,
    private val notifications: ReminderNotifications,
    private val memory: ReminderMemory,
    private val clock: Clock,
    private val scope: CoroutineScope,
    /** Hears which sessions have a reminder on screen, each time that they were worked out. */
    private val onShown: (Set<SessionId>) -> Unit = {},
    /**
     * Has the system load a schedule that is older than this, also if the process ends before that or the network only comes
     * back later. Afterwards somebody has to call [reschedule].
     */
    private val requestSync: (currentFor: Duration) -> Unit = {},
    /** Finds out where the visitor is now, as far as another app knows it. */
    private val refreshPosition: suspend () -> Unit = {},
) : ReminderScheduler {
    private val oneAtATime = Mutex()

    /** The [Reminder.appointment] of each reminder that has made its sound. The system lists a new one only later. */
    private val alerted = mutableSetOf<String>()

    /** The sessions with a reminder on screen, which the system lists only later, or `null` before the first look. */
    private var onScreen: Set<SessionId>? = null

    /**
     * The old start of the sessions that were cancelled or moved with their reminder on screen, so that it is gone, until
     * [takeUrgent] has seen them.
     */
    private val lostOnScreen = mutableMapOf<SessionId, Instant>()

    /** Whether the visitor wants reminders. As long as nobody knows, too much is better than too late. */
    private var remindersOn = true

    /** When the schedule was loaded, if the reminders on screen say so because it is old. */
    private var scheduleFrom: Instant? = null

    /** The last moment that a load now is for, or `null` if none comes so soon. */
    private var refreshedFor: Instant? = null

    private val readings = AtomicLong()
    private var appliedReading = 0L

    private val scheduleLoadedAt: Flow<Instant?>
        get() = scheduleRepository.syncState.map { it.lastSuccess }.distinctUntilChanged()

    /** What the reminders follow from, as soon as all of it could be read. */
    private val sources: Flow<Sources> = combine(
        whatsNext.outlook,
        scheduleLoadedAt,
        settingsRepository.settings.map { it.reminders }.distinctUntilChanged(),
    ) { outlook, loadedAt, enabled ->
        when {
            !enabled -> Sources.Off
            !outlook.isPlanRead || !outlook.sessions.haveAllPicksOf(outlook.plan) -> null
            else -> Sources.On(outlook, loadedAt)
        }
    }.filterNotNull()

    /** Follows every change of the data as long as the process lives. */
    fun start() {
        scope.launch { sources.conflate().collect { reschedule() } }
    }

    override suspend fun reschedule() {
        update(readingLimit)
    }

    /** Sets the alarms after the system has forgotten them. If the plan cannot be read, one more alarm calls [retry]. */
    suspend fun restore() {
        if (!update(restoringLimit)) alarms.retry(clock.now() + retryAfter)
    }

    /** The second attempt of [restore], and the last one. */
    suspend fun retry() {
        update(restoringLimit)
    }

    /**
     * Asks where the visitor is and shows what is due, then loads the schedule, unless that was just done, and corrects what
     * has changed. The network never delays a reminder.
     *
     * @param reminder what the alarm was set for, in case the plan cannot be read now
     */
    suspend fun onAlarm(reminder: Reminder?) {
        withTimeoutOrNull(positionLimit) { refreshPosition() }
        val updated = update(alarmReadingLimit)
        if (!updated && reminder != null) showUnchecked(reminder)

        // An older one would be out of date at the moment itself, and then all phones would ask the server at once.
        val untilNeeded = refreshedFor?.takeIf { updated }?.let { it - clock.now() } ?: Duration.ZERO
        // It goes on after the limit, as long as the system keeps the process.
        val refresh = scope.launch {
            val currentFor = scheduleCurrentFor - untilNeeded
            val age = scheduleLoadedAt.first()?.let { clock.now() - it }
            if (age == null || age !in Duration.ZERO..currentFor) requestSync(currentFor)
            scheduleSync.syncIfOutdated(currentFor)
        }
        withTimeoutOrNull(refreshLimit) { refresh.join() }
        update(alarmReadingLimit)
    }

    /** Calls [block] with the sessions that have a reminder on screen. None comes or goes in the meantime. */
    suspend fun withShown(block: (Set<SessionId>) -> Unit) = oneAtATime.withLock {
        block(shownIds())
    }

    /**
     * Returns the sessions of the [news] that must not go unnoticed, because the visitor may be on the way already: they
     * are Going to it, and it was cancelled or moved shortly before its old start or while its reminder was on screen.
     * One that has a reminder on screen for its new time is not among them, because that made a sound of its own.
     */
    suspend fun takeUrgent(news: List<ChangeToTell>): Set<SessionId> = oneAtATime.withLock {
        val now = clock.now()
        val cancelled = news.filter { it.unseen.change is PlanChange.Cancelled }.mapTo(HashSet()) { it.id }
        // Usually these are gone already, unless the plan could not be read since.
        notifications.shown().filter { it.sessionId in cancelled }.associateTo(lostOnScreen) { it.sessionId to it.start }
        val shown = shownIds()
        (shown intersect cancelled).forEach(notifications::cancel)
        val stillShown = shown - cancelled
        onScreen = stillShown

        val lost = lostOnScreen.filterValues { it > now }.keys.toSet()
        lostOnScreen -= news.map { it.id }
        news.filter { it.isNew && it.pick == PickState.Going && it.id !in stillShown && (it.id in lost || it.callsBackAt(now)) }
            .takeIf { remindersOn }.orEmpty()
            .mapTo(HashSet()) { it.id }
    }

    private fun shownIds(): Set<SessionId> = onScreen ?: notifications.shown().mapTo(HashSet()) { it.sessionId }

    private fun remember(shown: Set<SessionId>) {
        onScreen = shown
        onShown(shown)
    }

    /** Removes the session with this [id] from the plan, and its reminder. If that cannot be stored, it says so. */
    suspend fun skip(id: SessionId) {
        try {
            planRepository.removePick(id)
        } catch (_: StorageException) {
            oneAtATime.withLock {
                val stays = notifications.shown().find { it.sessionId == id } ?: return
                notifications.show(stays, clock.now() + tolerance, alert = false, skipFailed = true, scheduleFrom = scheduleFrom)
            }
            return
        }
        oneAtATime.withLock { notifications.cancel(id) }
        reschedule()
    }

    /** Remembers that the visitor does not want to see [reminder] any more. */
    suspend fun onDismissed(reminder: Reminder) {
        oneAtATime.withLock { memory.dismiss(reminder, clock.now()) }
        reschedule()
    }

    /** Says `false` if the data could not be read within [limit], and leaves everything as it was. */
    private suspend fun update(limit: Duration): Boolean {
        // Read before it is this one's turn, because an alarm must not wait for others that cannot read the data.
        val reading = readings.incrementAndGet()
        val sources = withTimeoutOrNull(limit) { sources.first() } ?: return false
        oneAtATime.withLock {
            // An earlier reading can be done later, and then it knows less.
            if (reading > appliedReading) {
                appliedReading = reading
                apply(sources, clock.now() + tolerance)
            }
        }
        return true
    }

    private suspend fun apply(sources: Sources, now: Instant) {
        val shown = notifications.shown().associateBy { it.sessionId }
        val previousIds = sources.previousIds()
        fun Reminder.previous() = previousIds[sessionId]?.let { copy(sessionId = it) }
        fun Reminder.before() = shown[sessionId] ?: shown[previousIds[sessionId]]
        val reminders = when (sources) {
            Sources.Off -> emptyList()
            is Sources.On -> sources.reminders(now).withKnownWays(sources, now) { previous() }
        }
        // What is shown stays until the start, also if the visitor has come nearer since.
        val (due, later) = reminders.partition { it.showFrom <= now || it.before()?.start == it.start }
        val dismissed = memory.dismissed()
        val wanted = due.filter { it.appointment !in dismissed && it.previous()?.appointment !in dismissed }
        val wantedIds = wanted.mapTo(HashSet()) { it.sessionId }
        val goingWithoutReminder = sources.going().filter { it.id !in wantedIds }.associateBy { it.id }
        lostOnScreen.keys.retainAll(goingWithoutReminder.keys)
        shown.values.filter { old -> goingWithoutReminder[old.sessionId]?.let { it.cancelled || it.start != old.start } == true }
            .associateTo(lostOnScreen) { it.sessionId to it.start }
        remindersOn = sources is Sources.On

        (shown.keys - wantedIds).forEach(notifications::cancel)
        scheduleFrom = (sources as? Sources.On)?.loadedAt?.takeIf { now - it > scheduleOldAfter }
        remember(wanted.filter { show(it, now, before = it.before(), previous = it.previous()) }.mapTo(HashSet()) { it.sessionId })
        // One that comes back later, for example because the clock was wrong, is news again.
        alerted.retainAll(wanted.mapTo(HashSet()) { it.appointment })
        val leaving = wanted.filter { it.phaseAt(now) == Phase.LeaveLater }.mapNotNull { it.leaveAt }
        val starting = wanted.filter { it.phaseAt(now) == Phase.StartsSoon }.map { it.start }
        val offset = memory.refreshOffset()
        val lead = refreshBefore + offset
        val refreshes = (leaving + starting + later.map { it.showFrom }).associateWith { it - lead }
        refreshedFor = refreshes.filter { (moment, refresh) -> refresh <= now && moment > now }.keys.maxOrNull()
        // Then the ways to the later ones are others. With the offset, because the alarm can ask the server.
        val moved = (sources as? Sources.On)?.outlook?.nextPlaceAfter(now - offset)
            ?.takeIf { moment -> reminders.any { it.start > moment } }?.plus(offset)
        val updates = leaving + refreshes.values + listOfNotNull(moved)
        alarms.set(later.sortedBy { it.showFrom }, updateAt = updates.filter { it > now }.minOrNull())
        memory.rememberWays(reminders.knownWays())
    }

    /**
     * Says `false` if the visitor does not allow it.
     *
     * @param before what is on screen for the session
     * @param previous the same reminder for the session that the host has entered again as this one
     */
    private fun show(reminder: Reminder, now: Instant, before: Reminder?, previous: Reminder? = null): Boolean {
        val isNews = listOfNotNull(reminder, previous).none { it.appointment == before?.appointment || it.appointment in alerted }
        val isShown = notifications.show(reminder, now, alert = isNews, scheduleFrom = scheduleFrom)
        if (isShown) alerted += reminder.appointment
        return isShown
    }

    /** Shows what an alarm was set for without the plan. Too much is better here than too late. */
    private suspend fun showUnchecked(reminder: Reminder) = oneAtATime.withLock {
        val now = clock.now() + tolerance
        if (reminder.start > now && reminder.appointment !in memory.dismissed()) {
            val shown = notifications.shown()
            if (show(reminder, now, before = shown.find { it.sessionId == reminder.sessionId })) {
                remember(shown.mapTo(HashSet()) { it.sessionId } + reminder.sessionId)
            }
        }
    }

    private fun Sources.On.reminders(now: Instant): List<Reminder> =
        outlook.plannedAhead(now)
            .mapNotNull { it.toReminder(outlook.rooms) }
            .filter { it.start > now }

    /**
     * A place counts only for some time, whether it was chosen or follows from the plan. Without a new one, reminders that
     * come soon after keep the leaving times they had with it. Later ones do not, because by then the visitor is probably
     * elsewhere.
     */
    private suspend fun List<Reminder>.withKnownWays(
        sources: Sources.On,
        now: Instant,
        previous: Reminder.() -> Reminder?,
    ): List<Reminder> {
        val isPlaceKnown = sources.outlook.position != null || sources.outlook.placeAt(now) != null
        val lastStay = sources.outlook.lastStayAt(now)
        if (isPlaceKnown || lastStay == null) return this
        val ways = memory.knownWays()
        val lastDue = lastStay.endInclusive + positionCountsFor + waysOutlastPosition
        return map { reminder ->
            (ways[reminder.appointment] ?: ways[reminder.previous()?.appointment])
                ?.let { reminder.copy(leaveAt = it.leaveAt, isEstimate = it.isEstimate) }
                ?.takeIf { it.showFrom <= lastDue && congressDayOf(it.start) == congressDayOf(lastStay.start) }
                ?: reminder
        }
    }
}

private fun List<Reminder>.knownWays(): Map<String, KnownWay> = buildMap {
    for (reminder in this@knownWays) {
        reminder.leaveAt?.let { put(reminder.appointment, KnownWay(it, reminder.isEstimate)) }
    }
}

/** A schedule without a pick could not be read, or not yet: it lists every pick, also those that were cancelled. */
private fun List<Session>.haveAllPicksOf(plan: Plan): Boolean {
    val going = plan.picks.values.filter { it.state == PickState.Going }
    if (going.isEmpty()) return true
    val listed = mapTo(HashSet()) { it.id }
    return going.all { it.id in listed }
}

/** The sessions that the visitor goes to, also those that are cancelled. */
private fun Sources.going(): List<Session> = when (this) {
    Sources.Off -> emptyList()
    is Sources.On -> outlook.sessions.filter { outlook.plan.picks[it.id]?.state == PickState.Going }
}

/** Whether this says that a session does not begin when the visitor expects it, which is soon. */
private fun ChangeToTell.callsBackAt(now: Instant): Boolean {
    val change = unseen.change
    val isOff = change is PlanChange.Cancelled || change is PlanChange.Moved && change.newStart != expectedStart
    return isOff && expectedStart > now && expectedStart - now < mayBeOnTheWay
}

/** The IDs of the picks before the host entered them again. What the visitor knows about those holds for the new ones. */
private fun Sources.previousIds(): Map<SessionId, SessionId> = when (this) {
    Sources.Off -> emptyMap()
    is Sources.On -> outlook.plan.picks.values.mapNotNull { pick -> pick.previousId?.let { pick.id to it } }.toMap()
}

private sealed interface Sources {
    /** The visitor wants no reminders. */
    data object Off : Sources

    class On(val outlook: Outlook, val loadedAt: Instant?) : Sources
}
