package app.taktfahrplan.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room

internal const val SEPARATOR = " · "

/** Room and hall, else the [locationText] of the schedule, else that the place is not set yet. */
@Composable
@ReadOnlyComposable
public fun placeText(room: Room?, locationText: String?): String = when {
    room != null -> listOfNotNull(room.name, hallName(room.hall)?.let { stringResource(it) }).joinToString(SEPARATOR)
    !locationText.isNullOrBlank() -> locationText
    else -> stringResource(R.string.place_not_set)
}

/** The name of a [hall], or `null` if it is unknown. */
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
