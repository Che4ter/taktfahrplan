package app.taktfahrplan.feature.now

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
import app.taktfahrplan.core.testing.FakeClock
import kotlin.time.Instant

private val somewhere = MapPoint(level = 0, x = 0.0, y = 0.0)

internal val access = Room(RoomId("access"), "access", Hall.A4, somewhere)
internal val fork = Room(RoomId("fork"), "fork", Hall.B7, somewhere)
internal val lounge = Room(RoomId("lounge"), "Lounge", Hall.A4, somewhere)
internal val stage = Room(RoomId("stage"), "Art Stage", Hall.Unknown, point = null)

/** Was added after the walking times were measured. */
internal val dome = Room(RoomId("dome"), "Dome", Hall.B7, point = null)
internal val rooms = listOf(stage, lounge, fork, access).associateBy { it.id }

/** 10 minutes between access and fork, and one between access and the lounge. */
internal val walking = MeasuredWalks(
    mapOf(
        access.id to mapOf(fork.id to 10, lounge.id to 1),
        fork.id to mapOf(access.id to 10, lounge.id to 9),
        lounge.id to mapOf(access.id to 1, fork.id to 9),
    ),
    halls = mapOf(access.id to access.hall, fork.id to fork.hall, lounge.id to lounge.hall),
)

/** [time] is in Berlin, such as `27T14:00` in December 2026. */
internal fun at(time: String) = Instant.parse("2026-12-$time:00+01:00")

/** The moment for a visitor who has just said to be in this [room], or nothing. */
internal fun momentOf(
    now: Instant,
    sessions: List<Session>,
    plan: Plan,
    room: Room? = null,
    allRooms: Map<RoomId, Room> = rooms,
    walks: MeasuredWalks = walking,
) = Moment(
    now = now,
    outlook = Outlook(
        plan = plan,
        sessions = sessions,
        rooms = allRooms,
        position = room?.let { Position(it.id, PositionSource.Manual, precisionMeters = null) },
        positionSetAt = room?.let { now },
        measuredWalks = walks,
    ),
)

internal fun clockAt(time: String) = FakeClock(at(time))

internal fun session(
    id: String,
    start: String,
    end: String,
    room: Room? = null,
    title: String = "Session $id",
    kind: SessionKind = SessionKind.Workshop,
    repeatKey: String = id,
    cancelled: Boolean = false,
) = Session(
    id = SessionId(id),
    title = title,
    speakers = emptyList(),
    start = at(start),
    end = at(end),
    roomId = room?.id,
    locationText = null,
    kind = kind,
    track = null,
    languages = listOf("en"),
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = true,
    hubUrl = "",
    repeatKey = repeatKey,
    cancelled = cancelled,
)

internal fun own(title: String, start: String, end: String, room: Room? = null) =
    PlanItem.Own(id = 0, title, at(start), at(end), room?.id)

internal fun planOf(vararg picks: Session, own: List<PlanItem.Own> = emptyList(), state: PickState = PickState.Going) = Plan(
    picks = picks.associate { it.id to PlannedSession(it.id, state, it.title, it.start, it.end, place = null) },
    own = own,
    dismissed = emptySet(),
)
