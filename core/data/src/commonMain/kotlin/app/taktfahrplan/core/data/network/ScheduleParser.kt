package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.network.dto.EventDto
import app.taktfahrplan.core.data.network.dto.RoomDto
import app.taktfahrplan.core.data.network.dto.ScheduleDocumentDto
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal val feedJson = Json { ignoreUnknownKeys = true }

/** The rooms and events of a feed, without the malformed ones. */
internal class ParsedSchedule(
    val rooms: List<RoomDto>,
    /** One per GUID. */
    val events: List<EventDto>,
    /** The GUIDs of the malformed events, as far as they have one. */
    val skippedEvents: Set<String>,
)

/**
 * Reads the schedule from [json].
 *
 * @throws SerializationException if it is not a schedule or has no usable event.
 */
internal fun parseSchedule(json: String): ParsedSchedule {
    val schedule = feedJson.decodeFromString<ScheduleDocumentDto>(json).schedule
    val events = schedule.events.mapNotNull { it.decodeOrNull(EventDto.serializer()) }.distinctBy { it.guid }
    if (events.isEmpty()) throw SerializationException("The schedule has no usable event")
    return ParsedSchedule(
        rooms = schedule.conference?.rooms.orEmpty().mapNotNull { it.decodeOrNull(RoomDto.serializer()) },
        events = events,
        skippedEvents = schedule.events.mapNotNull { it.string("guid") }.toSet() - events.map { it.guid }.toSet(),
    )
}

internal fun <T : Any> JsonElement.decodeOrNull(serializer: KSerializer<T>): T? = try {
    feedJson.decodeFromJsonElement(serializer, this)
} catch (_: IllegalArgumentException) {
    // A missing field, a wrong type or an invalid time. One bad entry must not cost the whole schedule.
    null
}

/** The text of the field [name], or `null` if there is none. */
internal fun JsonElement?.string(name: String): String? =
    ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
