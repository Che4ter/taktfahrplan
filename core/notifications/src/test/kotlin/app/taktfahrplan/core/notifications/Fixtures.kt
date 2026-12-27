package app.taktfahrplan.core.notifications

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal val here = Room(RoomId("room-here"), "here", Hall.B1, point = null)
internal val fork = Room(RoomId("room-fork"), "fork", Hall.B7, point = null)
internal val modify = Room(RoomId("room-modify"), "modify", Hall.A1, point = null)
internal val rooms = listOf(here, fork, modify).associateBy { it.id }

/** 10 minutes from here to fork and 4 to modify. */
internal val measured = MeasuredWalks(
    minutes = mapOf(here.id to mapOf(fork.id to 10, modify.id to 4)),
    halls = listOf(here, fork, modify).associate { it.id to it.hall },
)

/** A Berlin time of the first congress day, such as `14:20`. */
internal fun at(time: String): Instant = Instant.parse("2026-12-27T$time:00+01:00")

internal fun session(id: String, start: String, room: Room? = fork, cancelled: Boolean = false) = Session(
    id = SessionId(id),
    title = "Title of $id",
    speakers = emptyList(),
    start = at(start),
    end = at(start) + 40.minutes,
    roomId = room?.id,
    locationText = null,
    kind = SessionKind.MainStage,
    track = null,
    languages = emptyList(),
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = true,
    hubUrl = "",
    repeatKey = id,
    cancelled = cancelled,
)

/** The alarms as the system would keep them. */
internal class FakeReminderAlarms : ReminderAlarms {
    var reminders: List<Reminder> = emptyList()
        private set
    var updateAt: Instant? = null
        private set

    /** When to try again what did not work. */
    var retryAt: Instant? = null
        private set

    /** When which session is due. */
    val times: Map<String, Instant>
        get() = reminders.associate { it.sessionId.value to it.showFrom }

    override fun set(reminders: List<Reminder>, updateAt: Instant?) {
        this.reminders = reminders
        this.updateAt = updateAt
        retryAt = null
    }

    override fun retry(at: Instant) {
        retryAt = at
    }
}

/** The notifications as the system would show them. */
internal class FakeReminderNotifications : ReminderNotifications {
    private val visible = LinkedHashMap<SessionId, Reminder>()

    /** Whether the visitor allows notifications. */
    var allowed = true

    /** The sessions of the notifications that made a sound, in order. */
    val alerts = mutableListOf<String>()

    /** The sessions whose notifications say that they could not be skipped. */
    val notSkipped = mutableSetOf<String>()

    /** From when the schedule is that the last notification of each session names, if it names one. */
    val schedulesFrom = mutableMapOf<String, Instant?>()

    val ids: List<String>
        get() = visible.keys.map { it.value }

    operator fun get(id: String): Reminder? = visible[SessionId(id)]

    /** What the visitor does with a swipe. */
    fun swipeAway(id: String): Reminder = checkNotNull(visible.remove(SessionId(id))) { "$id is not shown" }

    override fun shown(): List<Reminder> = visible.values.toList()

    override fun show(reminder: Reminder, now: Instant, alert: Boolean, skipFailed: Boolean, scheduleFrom: Instant?): Boolean {
        if (!allowed) return false
        visible[reminder.sessionId] = reminder
        schedulesFrom[reminder.sessionId.value] = scheduleFrom
        if (alert) alerts += reminder.sessionId.value
        if (skipFailed) notSkipped += reminder.sessionId.value else notSkipped -= reminder.sessionId.value
        return true
    }

    override fun cancel(id: SessionId) {
        visible -= id
    }
}

internal class FakeReminderMemory : ReminderMemory {
    private val dismissed = mutableSetOf<String>()
    private var ways = emptyMap<String, KnownWay>()

    override suspend fun dismissed(): Set<String> = dismissed.toSet()

    override suspend fun dismiss(reminder: Reminder, now: Instant) {
        dismissed += reminder.appointment
    }

    override suspend fun knownWays(): Map<String, KnownWay> = ways

    var offset: Duration = Duration.ZERO

    override suspend fun refreshOffset(): Duration = offset

    override suspend fun rememberWays(ways: Map<String, KnownWay>) {
        this.ways = ways
    }
}
