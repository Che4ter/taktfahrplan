package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.weekdayText
import java.time.ZoneId
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private val berlin = ZoneId.of("Europe/Berlin")

/** The day of the month in Berlin, such as `27`. */
internal fun Instant.dayOfMonth(): String = toJavaInstant().atZone(berlin).dayOfMonth.toString()

/** Weekday and time, such as `Mon 13:00`. */
@Composable
internal fun weekdayTimeText(instant: Instant): String =
    stringResource(R.string.weekday_time, weekdayText(instant), formatTime(instant))
