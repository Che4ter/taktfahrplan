package app.taktfahrplan.core.data.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// Only what the app reads. Lists stay undecoded, so that a malformed entry can be left out. The rest follows the rules of
// the schedule.

/** One entry of https://streaming.media.ccc.de/streams/v2.json. There can be several at the same time. */
@Serializable
internal data class StreamConferenceDto(val isCurrentlyStreaming: Boolean? = null, val groups: List<JsonElement>? = null)

@Serializable
internal data class StreamGroupDto(val rooms: List<JsonElement>? = null)

@Serializable
internal data class StreamRoomDto(
    /** The same as in the schedule. Rooms that are not in it can have none. */
    val guid: String,
    /** The page that plays the stream. */
    val link: String,
    val talks: StreamTalksDto? = null,
)

@Serializable
internal data class StreamTalksDto(val current: StreamTalkDto? = null)

@Serializable
internal data class StreamTalkDto(
    /** Missing for a break. */
    val guid: String? = null,
    /** Set for a break. */
    val special: String? = null,
    /** Must not be recorded. */
    val optout: Boolean? = null,
)

/** The answer of https://api.media.ccc.de/public/conferences/40c3. */
@Serializable
internal data class RecordingsDto(
    /** Can be missing as long as there are none. */
    val events: List<JsonElement>? = null,
)

@Serializable
internal data class RecordingDto(
    /** The same as in the schedule. */
    val guid: String,
    /** The page that plays the recording. */
    @SerialName("frontend_link") val frontendLink: String,
)
