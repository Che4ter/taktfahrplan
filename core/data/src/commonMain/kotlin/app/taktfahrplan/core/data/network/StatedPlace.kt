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

/** Only at the start, because further on it is prose, such as "paper in A4". */
private val leadingHall = Regex("""^(?:(?:Hall|Halle)\s+)?([AB]\d)\b(.*)""")

private val groundFloor = Regex("""\bEG\b|\bErdgeschoss\b|\bground floor\b""", RegexOption.IGNORE_CASE)
private val numberedFloor = Regex("""\b(\d)(?:\.\s*(?:OG|Obergeschoss|Stock)|(?:st|nd|rd|th) floor)\b""", RegexOption.IGNORE_CASE)
private val upperFloor = Regex("""\bOG\b|\bObergeschoss\b|\bupper floor\b""", RegexOption.IGNORE_CASE)

/** The place from the description, else from the building, or `null` if neither names one. */
internal fun RoomDto.statedPlace(): StatedPlace? {
    val described = listOfNotNull(description.string("en"), description.string("de")).mapNotNull(::placeIn)
    return described.firstOrNull { it.floor != null }
        ?: described.firstOrNull()
        ?: hallsByName[meta.string("building")?.trim()?.uppercase()]?.let { StatedPlace(it, floor = null) }
}

private fun placeIn(description: String): StatedPlace? {
    val (name, rest) = leadingHall.find(description.trim().lineSequence().first())?.destructured ?: return null
    val hall = hallsByName[name] ?: return null
    val floor = when {
        groundFloor in rest -> 0
        numberedFloor in rest -> numberedFloor.find(rest)?.groupValues?.get(1)?.toInt()
        upperFloor in rest && hall in hallsWithOneUpperFloor -> 1
        else -> null
    }
    // The conference rooms are above the hall.
    return StatedPlace(if (hall == Hall.A4 && floor != null && floor > 0) Hall.A4Upper else hall, floor)
}
