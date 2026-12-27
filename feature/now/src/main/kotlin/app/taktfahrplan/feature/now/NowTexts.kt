package app.taktfahrplan.feature.now

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.ui.R as UiR
import app.taktfahrplan.core.ui.spokenDuration
import kotlin.time.Duration
import kotlin.time.Instant

/** Such as `45 min`, `2 h` or `1 h 20 min`, or in full words if it [isSpoken]. */
@Composable
internal fun durationText(duration: Duration, isSpoken: Boolean = false): String = if (isSpoken) spokenDuration(duration) else duration.toComponents { hours, minutes, _, _ ->
    when {
        hours == 0L -> stringResource(R.string.now_minutes, minutes)
        minutes == 0 -> stringResource(R.string.now_hours, hours)
        else -> stringResource(R.string.now_hours_minutes, hours, minutes)
    }
}

/** When to leave for a session that is yet to start, or when it starts if the way does not matter or is not known. */
@Composable
internal fun leaveText(row: NowRow, now: Instant, isSpoken: Boolean = false): String {
    val walk = row.walk ?: Duration.ZERO
    val leaveIn = row.start - walk - now
    val lead = when {
        walk == Duration.ZERO -> stringResource(UiR.string.starts_in, durationText(row.start - now, isSpoken))
        leaveIn <= Duration.ZERO -> stringResource(UiR.string.leave_now)
        else -> stringResource(UiR.string.leave_in, walkText(leaveIn, row.isWalkEstimate, isSpoken))
    }
    return withWalk(lead, row, isSpoken)
}

/** How much is left of a session that is running. */
@Composable
internal fun leftText(row: NowRow, now: Instant, isSpoken: Boolean = false): String =
    withWalk(stringResource(R.string.row_left, durationText(row.end - now, isSpoken)), row, isSpoken)

@Composable
private fun withWalk(lead: String, row: NowRow, isSpoken: Boolean): String = if (row.walk == null || row.walk == Duration.ZERO) {
    lead
} else {
    stringResource(R.string.row_with_walk, lead, walkText(row.walk, row.isWalkEstimate, isSpoken))
}

/** How long a walk takes, or the time until leaving for it. */
@Composable
internal fun walkText(duration: Duration, isEstimate: Boolean, isSpoken: Boolean = false): String =
    aboutIf(isEstimate, durationText(duration, isSpoken))

@Composable
private fun aboutIf(isEstimate: Boolean, time: String): String = if (isEstimate) stringResource(UiR.string.about, time) else time

@get:StringRes
internal val FreeTime.label: Int
    get() = when (this) {
        FreeTime.HalfHour -> R.string.free_half_hour
        FreeTime.Hour -> R.string.free_hour
        FreeTime.TwoHours -> R.string.free_two_hours
        FreeTime.UntilNext -> R.string.free_until_next
    }
