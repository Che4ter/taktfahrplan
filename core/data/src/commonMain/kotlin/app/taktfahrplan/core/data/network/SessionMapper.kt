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
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.repeatKeyOf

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
internal data class Programme(
    val sessions: List<Session>,
    val rooms: Map<RoomId, Room>,
    /** Events that are in the feed, but malformed. */
    val skipped: Set<SessionId>,
    /** Rooms that only an event names, so that the feed does not say where they are. */
    val unlistedRooms: Set<RoomId>,
)

/**
 * Translates the feed. Rooms that only an event names are listed too, so that every room of a session has a name.
 *
 * A change of these rules reaches everyone, because an updated app loads the whole feed once.
 */
internal fun ParsedSchedule.toProgramme(places: RoomPlaces): Programme {
    val recordedRooms = rooms.filter { it.features?.recording == "RECORD_BY_DEFAULT" }.map { it.guid }.toSet()
    val listed = rooms.map { places.room(RoomId(it.guid), it.name.cleanLine(), it.statedPlace()) }
    val namedByEvents = events.mapNotNull { event -> event.room?.toNamedRoom() }
        .map { (guid, name) -> places.room(RoomId(guid), name, stated = null) }
    // The later ones win.
    val rooms = (namedByEvents + listed).associateBy { it.id }
    return Programme(
        sessions = events.map { it.toSession(rooms, recordedRooms, places) },
        rooms = rooms,
        skipped = skippedEvents.map(::SessionId).toSet(),
        unlistedRooms = rooms.keys - listed.map { it.id }.toSet(),
    )
}

private fun RoomReferenceDto.toNamedRoom(): Pair<String, String>? =
    if (guid != null && name != null) guid to name.cleanLine() else null

private fun EventDto.toSession(rooms: Map<RoomId, Room>, recordedRooms: Set<String>, places: RoomPlaces): Session {
    val id = SessionId(guid)
    val room = room?.guid?.let { rooms[RoomId(it)] }
    val track = tracksBySlug[track?.slug]
    val kind = kind(track, room)
    val title = title.cleanLine()
    val locationText = location?.name?.cleanLine()?.takeUnless { it.isBlank() || placeholder.matches(it.trim()) }
    return Session(
        id = id,
        title = title,
        speakers = participants.orEmpty().mapNotNull { it.name?.cleanLine() }.filter { it.isNotBlank() },
        start = start,
        end = end,
        roomId = room?.id,
        locationText = locationText,
        kind = kind,
        track = track,
        languages = languages.orEmpty().plainLanguages(),
        interpretation = interpretationLanguages(),
        abstract = abstractInItsLanguage(),
        description = LocalizedText(de = description?.de?.cleanText(), en = description?.en?.cleanText()),
        recordingPlanned = room?.id?.value in recordedRooms && "DO_NOT_RECORD" !in flags.orEmpty(),
        hubUrl = url,
        repeatKey = repeatKeyOf(id, kind, title),
        cancelled = false,
        // An assembly only counts if the event states no place, because that can be somewhere else.
        mapSlug = if (room == null) (locationText ?: meta?.assembly)?.let(places::slugOf) else null,
    )
}

/** The first rule that matches wins. An unknown [track] is `null` and says nothing about the kind. */
private fun EventDto.kind(track: Track?, room: Room?): SessionKind = when {
    meta?.kind == "official" && (track != null || room?.isMainStage == true) -> SessionKind.MainStage
    meta?.assembly == "hackertours" -> SessionKind.Tour
    meta?.kind == "sos" -> SessionKind.SelfOrganized
    type == "WORKSHOP" -> SessionKind.Workshop
    else -> SessionKind.Community
}

private fun EventDto.interpretationLanguages(): List<String> {
    val linked = links.orEmpty().filter { it.type == "INTERPRETATION" }.flatMap { it.languages.orEmpty() }
    return (interpretations.orEmpty() + linked).plainLanguages()
}

/** `de` for `de-DE`, so that a language has only one code. */
private fun List<String>.plainLanguages(): List<String> =
    map { it.substringBefore('-').trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

/** The feed does not say which language the abstract is in. The first language of the event is the best guess. */
private fun EventDto.abstractInItsLanguage(): LocalizedText {
    val text = abstract?.cleanText()?.ifBlank { null }
    val german = languages.orEmpty().plainLanguages().firstOrNull() == "de"
    return if (german) LocalizedText(de = text, en = null) else LocalizedText(de = null, en = text)
}
