package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.RoomPlaces
import app.taktfahrplan.core.data.network.dto.EventDto
import app.taktfahrplan.core.data.network.dto.RoomDto
import app.taktfahrplan.core.data.network.dto.RoomReferenceDto
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.repeatKeyOf

private val mainStages = setOf("access", "distribute", "fork", "inspect", "modify")

private val tracksBySlug = mapOf(
    "security-hacking" to Track.Security,
    "hardware" to Track.Hardware,
    "science" to Track.Science,
    "ethics-society-politics" to Track.Society,
    "chaos-community-creations" to Track.Community,
    "art-culture-beauty" to Track.Art,
    "entertainment" to Track.Entertainment,
)

/** "TBA", "tbd" or "t.b.c.", which say no more than a missing place. */
private val placeholder = Regex("""t\.?b\.?[acd]\.?""", RegexOption.IGNORE_CASE)

/** The schedule in the types of the app, in feed order. */
internal data class Programme(val sessions: List<Session>, val rooms: Map<RoomId, Room>)

/** Translates the feed. Rooms that only an event names are listed too, so that every room of a session has a name. */
internal fun ParsedSchedule.toProgramme(places: RoomPlaces): Programme {
    val recordedRooms = rooms.filter { it.features?.recording == "RECORD_BY_DEFAULT" }.map { it.guid }.toSet()
    val roomNames = rooms.associate { it.guid to it.name }
    val namedByEvents = events.mapNotNull { it.room?.toNamedRoom() }.filter { (guid, _) -> guid !in roomNames }
    val rooms = (roomNames + namedByEvents).entries.associate { (guid, name) ->
        val id = RoomId(guid)
        id to Room(id, name, places.hallOf(id), places.pointOf(id))
    }
    return Programme(sessions = events.map { it.toSession(rooms, recordedRooms) }, rooms = rooms)
}

private fun RoomReferenceDto.toNamedRoom(): Pair<String, String>? =
    if (guid != null && name != null) guid to name else null

private fun EventDto.toSession(rooms: Map<RoomId, Room>, recordedRooms: Set<String>): Session {
    val id = SessionId(guid)
    val kind = kind()
    return Session(
        id = id,
        title = title,
        speakers = participants.orEmpty().mapNotNull { it.name },
        start = start,
        end = end,
        roomId = room?.guid?.let(::RoomId)?.takeIf { it in rooms },
        locationText = location?.name?.takeUnless { it.isBlank() || placeholder.matches(it.trim()) },
        kind = kind,
        track = tracksBySlug[track?.slug],
        languages = languages.orEmpty(),
        interpretation = interpretationLanguages(),
        abstract = abstractInItsLanguage(),
        description = LocalizedText(de = description?.de, en = description?.en),
        recordingPlanned = room?.guid in recordedRooms && "DO_NOT_RECORD" !in flags.orEmpty(),
        hubUrl = url,
        repeatKey = repeatKeyOf(id, kind, title),
        cancelled = false,
    )
}

/** The first rule that matches wins. */
private fun EventDto.kind(): SessionKind = when {
    meta?.kind == "official" && (track != null || room?.name in mainStages) -> SessionKind.MainStage
    meta?.assembly == "hackertours" -> SessionKind.Tour
    meta?.kind == "sos" -> SessionKind.SelfOrganized
    type == "WORKSHOP" -> SessionKind.Workshop
    else -> SessionKind.Community
}

private fun EventDto.interpretationLanguages(): List<String> {
    val linked = links.orEmpty().filter { it.type == "INTERPRETATION" }.flatMap { it.languages.orEmpty() }
    return (interpretations.orEmpty() + linked).distinct()
}

/** The feed does not say which language the abstract is in. The first language of the event is the best guess. */
private fun EventDto.abstractInItsLanguage(): LocalizedText {
    val text = abstract?.ifBlank { null }
    val german = languages?.firstOrNull()?.substringBefore('-') == "de"
    return if (german) LocalizedText(de = text, en = null) else LocalizedText(de = null, en = text)
}
