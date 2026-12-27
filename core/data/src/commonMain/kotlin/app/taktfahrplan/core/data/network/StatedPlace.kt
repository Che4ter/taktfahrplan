package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.network.dto.RoomDto
import app.taktfahrplan.core.model.Hall

/** Where a room is by what the feed says, for rooms that the app does not know. */
internal data class StatedPlace(
    val hall: Hall,
    /** The floor above the ground, thus 0 for the ground floor, or `null` if the feed does not tell. */
    val floor: Int?,
)

private val hallsByName = listOf(Hall.A1, Hall.A2, Hall.A4, Hall.B1, Hall.B2, Hall.B3, Hall.B4, Hall.B7).associateBy { it.name }

/** They have a ground and one upper floor. Elsewhere "upper floor" can be any. */
private val hallsWithOneUpperFloor = setOf(Hall.B1, Hall.B2, Hall.B3, Hall.B4)

/** Only at the start, because further on it can be about something else, such as "opposite of B2". */
private val leadingHall = Regex("""^(?:(?:Hall|Halle)\s+)?([AB]\d)\b(.*)""")

/** The conference rooms have letters and are above hall A4. */
private val leadingConference = Regex("""^Conference\s+(?:[Rr]oom\s+)?[A-Z]\b(.*)""")

private val groundFloor = Regex("""\bEG\b|\b(?i:Erdgeschoss|ground floor)\b""")
private val numberedFloor = Regex(
    """\b(?:(\d)(?:\.\s*(?:OG|Obergeschoss|Stock|Etage)|(?:st|nd|rd|th) floor)|(?:level|Ebene)\s+(\d))\b""",
    RegexOption.IGNORE_CASE,
)
private val spelledFloor = Regex("""\b(first|second|third|fourth) floor\b""", RegexOption.IGNORE_CASE)
private val spelledNumbers = listOf("first", "second", "third", "fourth")
private val upperFloor = Regex("""\bOG\b|\b(?i:Obergeschoss|upper floor|upstairs)\b""")

/** Anything that sounds like a hall or a floor. */
private val anyPlace = Regex(
    """\b(?:[AB]\d|[EOU]G|Conference\s+(?:[Rr]oom\s+)?[A-Z\d])\b""" +
        """|(?i)\b(?:(?:hall|halle|saal|level|ebene)\s+\w?\d|upstairs|foyer|entrance|eingang|basement|keller|etage|\d\.\s*stock)\b""" +
        """|geschoss\b|\b(?:ground|lower|upper|top|first|second|third|fourth|\d(?:st|nd|rd|th))\s+floor\b""",
)

/**
 * The place from the description, else from the building, or `null` if neither names one. The building is not always the
 * right one, so it does not count either if the description names a place that this function does not understand.
 */
internal fun RoomDto.statedPlace(): StatedPlace? {
    val descriptions = listOfNotNull(description.string("en"), description.string("de"))
    val described = descriptions.mapNotNull(::placeIn)
    return when {
        described.isNotEmpty() -> described.firstOrNull { it.floor != null } ?: described.first()
        descriptions.any { anyPlace in it } -> null
        else -> hallsByName[meta.string("building")?.trim()?.uppercase()]?.let { StatedPlace(it, floor = null) }
    }
}

private fun placeIn(description: String): StatedPlace? {
    val text = description.trim().lineSequence().first()
    leadingConference.find(text)?.let { return StatedPlace(Hall.A4Upper, floorIn(it.groupValues[1], Hall.A4Upper)) }

    val (name, rest) = leadingHall.find(text)?.destructured ?: return null
    val hall = hallsByName[name] ?: return null
    val floor = floorIn(rest, hall)
    val isAbove = if (floor == null) upperFloor in rest else floor > 0
    return StatedPlace(if (hall == Hall.A4 && isAbove) Hall.A4Upper else hall, floor)
}

private fun floorIn(text: String, hall: Hall): Int? {
    if (groundFloor in text) return 0
    numberedFloor.find(text)?.let { return it.groupValues.drop(1).first(String::isNotEmpty).toInt() }
    spelledFloor.find(text)?.let { return spelledNumbers.indexOf(it.groupValues[1].lowercase()) + 1 }
    return if (upperFloor in text && hall in hallsWithOneUpperFloor) 1 else null
}
