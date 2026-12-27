package app.taktfahrplan.core.data.network.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlin.time.Instant

// Only what the app reads of https://c3voc.de/schedule/schema2.json. A field without a default is required.
// The others are nullable, because the feed writes both a missing field and an explicit null. The same goes for the
// fields of optional parts, so that an incomplete part does not cost the event.

@Serializable
internal data class ScheduleDocumentDto(val schedule: ScheduleDto)

/** Rooms and events stay undecoded here, so that a malformed one can be left out. */
@Serializable
internal data class ScheduleDto(val conference: ConferenceDto? = null, val events: List<JsonElement>)

@Serializable
internal data class ConferenceDto(val rooms: List<JsonElement>? = null)

@Serializable
internal data class RoomDto(
    val guid: String,
    val name: String,
    val features: RoomFeaturesDto? = null,
    // Undecoded, so that a change of their form costs the place and not the room.
    val description: JsonElement? = null,
    val meta: JsonElement? = null,
)

@Serializable
internal data class RoomFeaturesDto(val recording: String? = null)

@Serializable
internal data class EventDto(
    val guid: String,
    val title: String,
    val start: Instant,
    val end: Instant,
    val url: String,
    val type: String? = null,
    val languages: List<String>? = null,
    val abstract: String? = null,
    val description: TranslationsDto? = null,
    val participants: List<ParticipantDto>? = null,
    val room: RoomReferenceDto? = null,
    val location: LocationDto? = null,
    val track: TrackDto? = null,
    val interpretations: List<String>? = null,
    val links: List<LinkDto>? = null,
    val flags: List<String>? = null,
    val meta: EventMetaDto? = null,
)

@Serializable
internal data class TranslationsDto(val de: String? = null, val en: String? = null)

@Serializable
internal data class ParticipantDto(val name: String? = null)

@Serializable
internal data class RoomReferenceDto(val guid: String? = null, val name: String? = null)

@Serializable
internal data class LocationDto(val name: String? = null)

@Serializable
internal data class TrackDto(val slug: String? = null)

@Serializable
internal data class LinkDto(val type: String? = null, val languages: List<String>? = null)

@Serializable
internal data class EventMetaDto(val kind: String? = null, val assembly: String? = null)
