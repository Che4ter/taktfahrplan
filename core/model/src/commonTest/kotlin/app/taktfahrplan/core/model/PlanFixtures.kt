package app.taktfahrplan.core.model

import kotlin.time.Instant

/** Builds plan items of 27 December from Berlin wall clock times such as `15:40`. */
internal object PlanFixtures {
    fun at(time: String): Instant = Instant.parse("2026-12-27T$time:00+01:00")

    fun session(
        id: String,
        start: String,
        end: String,
        room: String? = null,
        recorded: Boolean = true,
        cancelled: Boolean = false,
    ): Session = session(id, at(start), at(end), room, recorded, cancelled)

    fun session(
        id: String,
        start: Instant,
        end: Instant,
        room: String? = null,
        recorded: Boolean = true,
        cancelled: Boolean = false,
    ): Session = Session(
        id = SessionId(id),
        title = id,
        speakers = emptyList(),
        start = start,
        end = end,
        roomId = room?.let(::RoomId),
        locationText = null,
        kind = SessionKind.MainStage,
        track = null,
        languages = emptyList(),
        interpretation = emptyList(),
        abstract = LocalizedText(null, null),
        description = LocalizedText(null, null),
        recordingPlanned = recorded,
        hubUrl = "",
        repeatKey = id,
        cancelled = cancelled,
    )

    fun going(session: Session): PlanItem.Picked = PlanItem.Picked(session, PickState.Going)

    fun maybe(session: Session): PlanItem.Picked = PlanItem.Picked(session, PickState.Maybe)

    fun own(id: Long, start: String, end: String, room: String? = null): PlanItem.Own =
        PlanItem.Own(id, "own $id", at(start), at(end), room?.let(::RoomId))

    fun planned(session: Session, state: PickState = PickState.Going): PlannedSession =
        PlannedSession(session.id, state, session.title, session.start, session.end, session.locationText)

    fun ids(vararg ids: String): Set<SessionId> = ids.map(::SessionId).toSet()
}
