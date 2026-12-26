package app.taktfahrplan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toJavaInstant

internal val berlin: ZoneId = ZoneId.of("Europe/Berlin")

// Always 24 hours, whatever the phone says, like every sign and schedule at the venue.
private val berlinTime = DateTimeFormatter.ofPattern("HH:mm").withZone(berlin)

/** The time of day in Berlin, such as `14:20`. */
public fun formatTime(instant: Instant): String = berlinTime.format(instant.toJavaInstant())

/** From [start] to [end], such as `14:20 to 15:00`. */
@Composable
@ReadOnlyComposable
public fun timeRangeText(start: Instant, end: Instant): String =
    stringResource(R.string.time_range, formatTime(start), formatTime(end))

/** For lists that already show the start, such as `until 15:00`. */
@Composable
@ReadOnlyComposable
public fun untilText(end: Instant): String = stringResource(R.string.time_until, formatTime(end))
