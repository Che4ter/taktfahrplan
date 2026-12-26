package app.taktfahrplan.feature.schedule

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.ui.formatTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private val berlin = ZoneId.of("Europe/Berlin")

/** The weekday, such as `Sun`. */
internal fun CongressDay.weekday(locale: Locale): String = start.weekday(locale)

/** The day of the month, such as `27`. */
internal fun CongressDay.dayOfMonth(): String = start.inBerlin().dayOfMonth.toString()

/** The whole date for screen readers, such as `Sunday, December 27`. */
internal fun CongressDay.spokenDate(locale: Locale): String =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(start.inBerlin())

/** Weekday and time, such as `Mon 13:00`. */
@Composable
@ReadOnlyComposable
internal fun weekdayTimeText(instant: Instant): String =
    stringResource(R.string.weekday_time, instant.weekday(currentLocale()), formatTime(instant))

@Composable
@ReadOnlyComposable
internal fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

private fun Instant.weekday(locale: Locale) = inBerlin().dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale)

private fun Instant.inBerlin(): ZonedDateTime = toJavaInstant().atZone(berlin)
