package app.taktfahrplan.core.testing

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.repeatKeyOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** The 1135 sessions of the schedule as of 26 December 2026, in feed order. */
public fun congressSessions(): List<Session> = sessions

/** The 55 rooms of the schedule as of 26 December 2026. */
public fun congressRooms(): Map<RoomId, Room> = rooms

private const val PATH = "app/taktfahrplan/core/testing/sessions-2026-12-26.json"

private val fixture: FixtureJson by lazy { Json.decodeFromString(readFixture(PATH)) }

private val sessions: List<Session> by lazy { fixture.sessions.map { it.toSession() } }

private val rooms: Map<RoomId, Room> by lazy { fixture.rooms.map { it.toRoom() }.associateBy { it.id } }

/** Reads a text file from the class path. */
internal expect fun readFixture(path: String): String

@Serializable
private class FixtureJson(val rooms: List<RoomJson>, val sessions: List<SessionJson>)

@Serializable
private class RoomJson(val id: String, val name: String, val hall: Hall, val point: List<Double>?, val slug: String?) {
    fun toRoom() = Room(
        id = RoomId(id),
        name = name,
        hall = hall,
        point = point?.let { (level, x, y) -> MapPoint(level.toInt(), x, y) },
        slug = slug,
    )
}

@Serializable
private class TextJson(val de: String? = null, val en: String? = null) {
    fun toText() = LocalizedText(de, en)
}

@Serializable
private class SessionJson(
    val id: String,
    val title: String,
    val speakers: List<String>,
    val start: Instant,
    val end: Instant,
    val roomId: String?,
    val locationText: String?,
    val mapSlug: String?,
    val kind: SessionKind,
    val track: Track?,
    val languages: List<String>,
    val interpretation: List<String>,
    val abstract: TextJson,
    val description: TextJson,
    val recordingPlanned: Boolean,
    val hubUrl: String,
) {
    fun toSession() = Session(
        id = SessionId(id),
        title = title,
        speakers = speakers,
        start = start,
        end = end,
        roomId = roomId?.let(::RoomId),
        locationText = locationText,
        kind = kind,
        track = track,
        languages = languages,
        interpretation = interpretation,
        abstract = abstract.toText(),
        description = description.toText(),
        recordingPlanned = recordingPlanned,
        hubUrl = hubUrl,
        repeatKey = repeatKeyOf(SessionId(id), kind, title),
        cancelled = false,
        mapSlug = mapSlug,
    )
}
