package app.taktfahrplan.feature.widget

import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import kotlin.time.Instant

private val somewhere = MapPoint(level = 0, x = 0.0, y = 0.0)

internal val access = Room(RoomId("access"), "access", Hall.A4, somewhere)
internal val fork = Room(RoomId("fork"), "fork", Hall.B7, somewhere)
internal val rooms = listOf(fork, access).associateBy { it.id }

/** 9 minutes between the two rooms. */
internal val walking = MeasuredWalks(
    mapOf(access.id to mapOf(fork.id to 9), fork.id to mapOf(access.id to 9)),
    halls = mapOf(access.id to access.hall, fork.id to fork.hall),
)

/** [time] is in Berlin, such as `27T14:00` in December 2026. */
internal fun at(time: String) = Instant.parse("2026-12-$time:00+01:00")

/** What is known by a visitor who said at [setAt] to be in this [room] or was seen there by Congress Navi at [measuredAt]. */
internal fun outlookOf(
    sessions: List<Session>,
    plan: Plan,
    room: Room? = null,
    setAt: String? = "27T12:00",
    measuredAt: String? = null,
    isPlanRead: Boolean = true,
) = Outlook(
    plan = plan,
    sessions = sessions,
    rooms = rooms,
    position = room?.let {
        Position(it.id, if (measuredAt == null) PositionSource.Manual else PositionSource.Navi, precisionMeters = null)
    },
    positionSetAt = setAt?.takeIf { room != null }?.let(::at),
    measuredWalks = walking,
    isPlanRead = isPlanRead,
    positionMeasuredAt = measuredAt?.let(::at),
)

internal fun Outlook.stateAt(time: String): NextUpWidgetState = nextUpWidgetState(Moment(at(time), this))

internal fun session(
    id: String,
    start: String,
    end: String,
    room: Room? = fork,
    title: String = "Session $id",
    cancelled: Boolean = false,
) = Session(
    id = SessionId(id),
    title = title,
    speakers = emptyList(),
    start = at(start),
    end = at(end),
    roomId = room?.id,
    locationText = null,
    kind = SessionKind.Workshop,
    track = null,
    languages = listOf("en"),
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = true,
    hubUrl = "",
    repeatKey = id,
    cancelled = cancelled,
)

internal fun own(title: String, start: String, end: String, room: Room? = null) =
    PlanItem.Own(id = 0, title, at(start), at(end), room?.id)

internal fun planOf(
    vararg going: Session,
    maybe: List<Session> = emptyList(),
    own: List<PlanItem.Own> = emptyList(),
): Plan {
    fun picks(sessions: List<Session>, state: PickState) =
        sessions.associate { it.id to PlannedSession(it.id, state, it.title, it.start, it.end, place = null) }
    return Plan(picks(going.toList(), PickState.Going) + picks(maybe, PickState.Maybe), own, dismissed = emptySet())
}
