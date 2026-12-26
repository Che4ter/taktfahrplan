package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.network.dto.EventDto
import app.taktfahrplan.core.data.network.dto.RoomDto
import app.taktfahrplan.core.data.network.dto.ScheduleDocumentDto
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

private val feedJson = Json { ignoreUnknownKeys = true }

/** The rooms and events of a feed, without the malformed ones. */
internal class ParsedSchedule(val rooms: List<RoomDto>, val events: List<EventDto>)

/**
 * Reads the schedule from [json].
 *
 * @throws SerializationException if it is not a schedule or has no usable event.
 */
internal fun parseSchedule(json: String): ParsedSchedule {
    val schedule = feedJson.decodeFromString<ScheduleDocumentDto>(json).schedule
    val events = schedule.events.decodeWellFormed(EventDto.serializer())
    if (events.isEmpty()) throw SerializationException("The schedule has no usable event")
    return ParsedSchedule(rooms = schedule.conference?.rooms.orEmpty().decodeWellFormed(RoomDto.serializer()), events = events)
}

private fun <T : Any> List<JsonElement>.decodeWellFormed(serializer: KSerializer<T>): List<T> = mapNotNull { element ->
    try {
        feedJson.decodeFromJsonElement(serializer, element)
    } catch (_: IllegalArgumentException) {
        // A missing field, a wrong type or an invalid time. One bad entry must not cost the whole schedule.
        null
    }
}
