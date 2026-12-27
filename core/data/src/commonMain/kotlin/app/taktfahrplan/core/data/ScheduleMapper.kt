package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.data.db.SessionCopy
import app.taktfahrplan.core.data.db.SessionEntity
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.repeatKeyOf

internal fun Session.toEntity(position: Int): SessionEntity = SessionEntity(
    id = id.value,
    position = position,
    title = title,
    speakers = speakers,
    startTime = start,
    endTime = end,
    roomId = roomId?.value,
    locationText = locationText,
    kind = kind,
    track = track,
    languages = languages,
    interpretation = interpretation,
    abstractDe = abstract.de,
    abstractEn = abstract.en,
    descriptionDe = description.de,
    descriptionEn = description.en,
    recordingPlanned = recordingPlanned,
    hubUrl = hubUrl,
    repeatKey = repeatKey,
    cancelled = cancelled,
)

internal fun SessionEntity.toSession(): Session = Session(
    id = SessionId(id),
    title = title,
    speakers = speakers,
    start = startTime,
    end = endTime,
    roomId = roomId?.let(::RoomId),
    locationText = locationText,
    kind = kind,
    track = track,
    languages = languages,
    interpretation = interpretation,
    abstract = LocalizedText(de = abstractDe, en = abstractEn),
    description = LocalizedText(de = descriptionDe, en = descriptionEn),
    recordingPlanned = recordingPlanned,
    hubUrl = hubUrl,
    repeatKey = repeatKey,
    cancelled = cancelled,
)

/** The place comes from the app, because the feed does not know it. */
internal fun roomOf(id: RoomId, name: String) =
    Room(id, name, RoomPlaces.bundled.hallOf(id), RoomPlaces.bundled.pointOf(id))

internal fun roomsOf(rows: ScheduleRows): Map<RoomId, Room> = rows.rooms.associate { RoomId(it.id) to roomOf(RoomId(it.id), it.name) }

/** The session as far as the plan remembers it. */
internal fun PickEntity.toSession(cancelled: Boolean): Session {
    val sessionId = SessionId(id)
    // The kind that promises nothing. The plan does not know the real one.
    val kind = SessionKind.Community
    return Session(
        id = sessionId,
        title = title,
        speakers = emptyList(),
        start = startTime,
        end = endTime,
        roomId = null,
        locationText = place,
        kind = kind,
        track = null,
        languages = emptyList(),
        interpretation = emptyList(),
        abstract = LocalizedText(de = null, en = null),
        description = LocalizedText(de = null, en = null),
        recordingPlanned = false,
        hubUrl = "",
        repeatKey = repeatKeyOf(sessionId, kind, title),
        cancelled = cancelled,
    )
}

internal val PickEntity.copy: SessionCopy
    get() = SessionCopy(id, title, startTime, endTime, place)
