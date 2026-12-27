package app.taktfahrplan.feature.now

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.Departure
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.ui.R as UiR
import kotlin.time.Duration
import kotlin.time.Instant

/** Such as `45 min`, `2 h` or `1 h 20 min`. */
@Composable
internal fun durationText(duration: Duration): String = duration.toComponents { hours, minutes, _, _ ->
    when {
        hours == 0L -> stringResource(R.string.now_minutes, minutes)
        minutes == 0 -> stringResource(R.string.now_hours, hours)
        else -> stringResource(R.string.now_hours_minutes, hours, minutes)
    }
}

/** In full words for the screen reader, such as `1 hour, 20 minutes`. */
@Composable
private fun spokenDuration(duration: Duration): String {
    val format = MeasureFormat.getInstance(LocalLocale.current.platformLocale, MeasureFormat.FormatWidth.WIDE)
    return duration.toComponents { hours, minutes, _, _ ->
        val parts = listOf(Measure(hours, MeasureUnit.HOUR), Measure(minutes, MeasureUnit.MINUTE)).filter { it.number.toInt() > 0 }
        format.formatMeasures(*parts.toTypedArray())
    }
}

/** The lines of the countdown badge. */
internal class BadgeText(val before: String?, val value: String, val after: String?, val spoken: String)

@Composable
internal fun badgeText(departure: Departure, isWalkEstimate: Boolean): BadgeText = when (departure) {
    is Departure.LeaveIn -> countdown(
        time = departure.time,
        before = if (isWalkEstimate) R.string.badge_leave_about_before else R.string.badge_leave_before,
        after = R.string.badge_leave_after,
        spoken = R.string.spoken_leave_in,
        isEstimate = isWalkEstimate,
    )
    Departure.LeaveNow -> single(R.string.badge_leave_now, R.string.spoken_leave_now)
    is Departure.StartsIn ->
        countdown(departure.time, R.string.badge_start_before, R.string.badge_start_after, R.string.spoken_starts_in)
    is Departure.Running -> if (departure.since == Duration.ZERO) {
        single(R.string.badge_start_now, R.string.spoken_starts_now)
    } else {
        countdown(departure.since, R.string.badge_running_before, R.string.badge_running_after, R.string.spoken_running)
    }
}

@Composable
private fun countdown(
    time: Duration,
    @StringRes before: Int,
    @StringRes after: Int,
    @StringRes spoken: Int,
    isEstimate: Boolean = false,
) = BadgeText(
    before = stringResource(before),
    value = time.toComponents { hours, minutes, _, _ ->
        if (hours == 0L) minutes.toString() else stringResource(R.string.badge_hours_minutes, hours, minutes)
    },
    after = stringResource(after),
    spoken = stringResource(spoken, aboutIf(isEstimate, spokenDuration(time))),
)

@Composable
private fun single(@StringRes text: Int, @StringRes spoken: Int) =
    BadgeText(before = null, stringResource(text), after = null, stringResource(spoken))

/** When to leave for a session that is yet to start, or when it starts if the way does not matter or is not known. */
@Composable
internal fun leaveText(row: NowRow, now: Instant): String {
    val walk = row.walk ?: Duration.ZERO
    val leaveIn = row.start - walk - now
    val lead = when {
        walk == Duration.ZERO -> stringResource(R.string.row_starts_in, durationText(row.start - now))
        leaveIn <= Duration.ZERO -> stringResource(R.string.row_leave_now)
        else -> stringResource(R.string.row_leave_in, walkText(leaveIn, row.isWalkEstimate))
    }
    return withWalk(lead, row)
}

/** How much is left of a session that is running. */
@Composable
internal fun leftText(row: NowRow, now: Instant): String =
    withWalk(stringResource(R.string.row_left, durationText(row.end - now)), row)

@Composable
private fun withWalk(lead: String, row: NowRow): String = if (row.walk == null || row.walk == Duration.ZERO) {
    lead
} else {
    stringResource(R.string.row_with_walk, lead, walkText(row.walk, row.isWalkEstimate))
}

/** How long a walk takes, or the time until leaving for it. */
@Composable
internal fun walkText(duration: Duration, isEstimate: Boolean): String = aboutIf(isEstimate, durationText(duration))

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

@get:StringRes
internal val SyncError.text: Int
    get() = when (this) {
        SyncError.Offline -> R.string.now_failed_offline
        SyncError.Server -> R.string.now_failed_server
        SyncError.Format -> R.string.now_failed_format
        SyncError.Storage -> R.string.now_failed_storage
    }
