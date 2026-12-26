package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.repeatKeyOf
import kotlin.time.Instant

internal val fork = Room(RoomId("fork"), "fork", Hall.B7, point = null)
internal val lab = Room(RoomId("lab"), "Quantum Lab", Hall.B1, point = null)

/** [start] and [end] are local times such as `27T14:20`. */
internal fun session(
    id: String,
    start: String = "27T14:20",
    end: String = "27T15:00",
    kind: SessionKind = SessionKind.Workshop,
    title: String = "Session $id",
) = Session(
    id = SessionId(id),
    title = title,
    speakers = emptyList(),
    start = berlin(start),
    end = berlin(end),
    roomId = fork.id,
    locationText = null,
    kind = kind,
    track = null,
    languages = listOf("en"),
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = false,
    hubUrl = "",
    repeatKey = repeatKeyOf(SessionId(id), kind, title),
    cancelled = false,
)

internal fun berlin(time: String) = Instant.parse("2026-12-$time:00+01:00")
