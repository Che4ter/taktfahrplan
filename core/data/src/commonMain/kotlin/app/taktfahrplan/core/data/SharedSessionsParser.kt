package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSession
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.core.model.hubEventSlug
import app.taktfahrplan.core.model.parseSharedText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val MAX_TEXT_LENGTH = 1_000_000

private val exportJson = Json { ignoreUnknownKeys = true }

/**
 * The sessions in a [text] that the Fahrplan app shared, as text or as JSON. Anything else gives none, and more than a
 * million characters are [SharedSessions.TooLong].
 */
public fun parseSharedSessions(text: String): SharedSessions = when {
    text.length > MAX_TEXT_LENGTH -> SharedSessions.TooLong
    text.trimStart().startsWith('{') -> parseExport(text) ?: parseSharedText(text)
    else -> parseSharedText(text)
}

private fun parseExport(json: String): SharedSessions? = try {
    SharedSessions.of(exportJson.decodeFromString<FavouritesExportDto>(json).lectures.map { it.toSharedSession() })
} catch (_: SerializationException) {
    null
}

@Serializable
private class FavouritesExportDto(val lectures: List<LectureDto>)

@Serializable
private class LectureDto(
    @SerialName("lecture_id") val id: String? = null,
    val title: String? = null,
    val url: String? = null,
) {
    fun toSharedSession() = SharedSession(slug = url?.let(::hubEventSlug), id = id?.let(::SessionId), title = title)
}
