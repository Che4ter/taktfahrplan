package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.repeatKeyOf
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal val noon: Instant = Instant.parse("2026-12-27T12:00:00+01:00")

internal val fork = Room(RoomId("room-fork"), "fork", Hall.Unknown, point = null, slug = "fork")

/** A session at noon in [fork] with a value in every field. */
internal fun session(id: String, title: String = "Title of $id", start: Instant = noon): Session = Session(
    id = SessionId(id),
    title = title,
    speakers = listOf("Ada", "Grace \"Amazing\" Hopper"),
    start = start,
    end = start + 40.minutes,
    roomId = fork.id,
    locationText = null,
    kind = SessionKind.Workshop,
    track = Track.Science,
    languages = listOf("de"),
    interpretation = listOf("en", "fr"),
    abstract = LocalizedText(de = "Kurz", en = null),
    description = LocalizedText(de = "Lang", en = "Long"),
    recordingPlanned = true,
    hubUrl = "https://example.org/$id",
    repeatKey = repeatKeyOf(SessionId(id), SessionKind.Workshop, title),
    cancelled = false,
)
