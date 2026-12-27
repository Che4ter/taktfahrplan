package app.taktfahrplan.core.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** The date in Berlin with its weekday, such as `Sunday, December 27`. */
@Composable
public fun dayText(instant: Instant): String {
    val locale = LocalLocale.current.platformLocale
    return remember(instant, locale) { dayText(instant, locale) }
}

/** Like the other [dayText], for texts outside of a screen. */
public fun dayText(instant: Instant, locale: Locale): String =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
        .withZone(berlin)
        .format(instant.toJavaInstant())

/** The short weekday in Berlin, such as `Sun`. */
@Composable
public fun weekdayText(instant: Instant): String {
    val locale = LocalLocale.current.platformLocale
    return remember(instant, locale) { weekdayText(instant, locale) }
}

/** Like the other [weekdayText], for texts outside of a screen. */
public fun weekdayText(instant: Instant, locale: Locale): String =
    // The form for use on its own, which has no full stop in German.
    DateTimeFormatter.ofPattern("ccc", locale).withZone(berlin).format(instant.toJavaInstant())

/** The day of the month in Berlin, such as `27`. */
public fun dayOfMonth(instant: Instant): String = instant.toJavaInstant().atZone(berlin).dayOfMonth.toString()

/** When something is, such as `Sunday, December 27, 14:20 to 15:00`. */
@Composable
public fun whenText(start: Instant, end: Instant): String =
    stringResource(R.string.day_and_time, dayText(start), timeRangeText(start, end))

/** Weekday and time, such as `Mon 13:00`. */
@Composable
public fun weekdayTimeText(instant: Instant): String =
    stringResource(R.string.weekday_time, weekdayText(instant), formatTime(instant))
