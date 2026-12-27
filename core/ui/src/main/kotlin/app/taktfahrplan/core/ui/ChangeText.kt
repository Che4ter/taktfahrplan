package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.oldPlace
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * What changed, with the old time, place or title, such as `Moved, was 14:20 to 15:00`. It is meant to stand beside the
 * new ones. A change that was taken back says only that, such as `Back to 14:20`. Every screen says on its own that a
 * session is cancelled, and only the list of changes that it was entered again, so there it is `null`.
 */
@Composable
public fun changeText(unseen: UnseenChange): String? = when (val change = unseen.change) {
    is PlanChange.Moved -> if (unseen.isTakenBack) {
        val isOnlyEnd = change.oldStart == change.newStart
        if (isOnlyEnd) {
            stringResource(R.string.change_end_back, formatTime(change.newEnd))
        } else {
            stringResource(R.string.change_moved_back, formatTime(change.newStart))
        }
    } else {
        val time = timeRangeText(change.oldStart, change.oldEnd)
        val isSameDay = change.oldStart.berlinDate() == change.newStart.berlinDate()
        val old = if (isSameDay) time else stringResource(R.string.weekday_time, weekdayText(change.oldStart), time)
        val place = oldPlaceText(unseen)
        if (place == null) stringResource(R.string.change_moved, old) else stringResource(R.string.change_moved_place, old, place)
    }
    is PlanChange.RoomChanged -> if (unseen.isTakenBack) {
        stringResource(R.string.change_place_back)
    } else {
        val place = oldPlaceText(unseen)
        if (place == null) stringResource(R.string.change_place) else stringResource(R.string.change_place_from, place)
    }
    is PlanChange.Reinstated -> stringResource(R.string.change_reinstated)
    is PlanChange.Renamed -> unseen.oldTitle?.let { stringResource(R.string.change_renamed, it) }
    is PlanChange.Cancelled, is PlanChange.EnteredAgain -> null
}

/** `null` if the place did not change, or if there is no name for it. */
@Composable
private fun oldPlaceText(unseen: UnseenChange): String? {
    val place = unseen.change.oldPlace ?: return null
    val hasName = unseen.oldRoom != null || !place.locationText.isNullOrBlank()
    return if (hasName) placeText(unseen.oldRoom, place.locationText) else null
}

private fun Instant.berlinDate() = toJavaInstant().atZone(berlin).toLocalDate()
