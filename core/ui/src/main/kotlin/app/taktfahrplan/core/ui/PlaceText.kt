package app.taktfahrplan.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room

internal const val SEPARATOR = " · "

/** Room and building, else the [locationText] of the schedule, else that the place is not set yet. */
@Composable
@ReadOnlyComposable
public fun placeText(room: Room?, locationText: String?): String = when {
    room != null -> listOfNotNull(room.name, buildingText(room)).joinToString(SEPARATOR)
    !locationText.isNullOrBlank() -> locationText
    else -> stringResource(R.string.place_not_set)
}

/**
 * The building of [room] in short, such as `B7`, or `null` if it is unknown.
 * With the floor where there are several, as far as the map tells it.
 */
@Composable
@ReadOnlyComposable
public fun buildingText(room: Room): String? = buildingName(room.hall)?.let { withFloor(it, room, floorText(room.floor)) }

/** Like [buildingText], but as short as a narrow column needs it. The conference rooms are then upper floors of A4. */
@Composable
@ReadOnlyComposable
public fun shortBuildingText(room: Room): String? {
    val building = if (room.hall == Hall.A4Upper) Hall.A4.name else buildingName(room.hall)
    return building?.let { withFloor(it, room, floorText(room.floor)) }
}

@Composable
@ReadOnlyComposable
private fun buildingName(hall: Hall): String? = when (hall) {
    Hall.A4Upper, Hall.FoyerEast, Hall.Entrance, Hall.Unknown -> hallName(hall)?.let { stringResource(it) }
    else -> hall.name
}

private fun withFloor(building: String, room: Room, floor: String?): String = when (room.hall) {
    Hall.A1, Hall.A2, Hall.A4, Hall.B7, Hall.Unknown -> building
    else -> listOfNotNull(building, floor).joinToString(" ")
}

@Composable
@ReadOnlyComposable
private fun floorText(floor: Int?): String? = when (floor) {
    null -> null
    0 -> stringResource(R.string.floor_ground)
    1 -> stringResource(R.string.floor_upper)
    else -> stringResource(R.string.floor_number, floor)
}

/**
 * Stresses the room in [text], which ends with [place] as [placeText] returns it, so that the building stays quiet.
 * A place without a building has nothing to set apart.
 */
public fun withStrongPlace(text: String, place: String): AnnotatedString {
    if (SEPARATOR !in place) return AnnotatedString(text)
    val start = text.length - place.length
    val name = SpanStyle(fontWeight = FontWeight.SemiBold)
    return AnnotatedString(text, listOf(AnnotatedString.Range(name, start, start + place.substringBefore(SEPARATOR).length)))
}

/** A [text] with a place from [placeText] for screen readers, which would read out the dot in between. */
public fun spokenPlace(text: String): String = text.replace(SEPARATOR, ", ")

/** For a [text] on the screen that is to be read out as [spokenPlace]. */
public fun Modifier.speaksPlace(text: String): Modifier = semantics { contentDescription = spokenPlace(text) }

/** The name of a [hall] that stands alone, or `null` if it is unknown. */
@StringRes
public fun hallName(hall: Hall): Int? = when (hall) {
    Hall.A1 -> R.string.hall_a1
    Hall.A2 -> R.string.hall_a2
    Hall.A4 -> R.string.hall_a4
    Hall.A4Upper -> R.string.hall_a4_upper
    Hall.B1 -> R.string.hall_b1
    Hall.B2 -> R.string.hall_b2
    Hall.B3 -> R.string.hall_b3
    Hall.B4 -> R.string.hall_b4
    Hall.B7 -> R.string.hall_b7
    Hall.FoyerEast -> R.string.hall_foyer_east
    Hall.Entrance -> R.string.hall_entrance
    Hall.Unknown -> null
}
