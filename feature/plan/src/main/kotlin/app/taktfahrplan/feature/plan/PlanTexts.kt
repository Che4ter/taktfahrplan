package app.taktfahrplan.feature.plan

import android.icu.text.ListFormatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.weekdayText
import kotlin.time.Duration
import kotlin.time.Instant

/** Titles in quotes, joined as the language does, such as `“A”, “B” and “C”`. */
@Composable
internal fun quotedTitles(titles: List<String>): String =
    ListFormatter.getInstance(LocalLocale.current.platformLocale).format(titles.map { stringResource(R.string.plan_quoted, it) })

/** A weekday and a time, such as `Mon 10:00`. */
@Composable
internal fun weekdayTimeText(instant: Instant): String =
    stringResource(R.string.plan_when, weekdayText(instant), formatTime(instant))

/** Such as `45 min`, `2 h` or `1 h 20 min`. */
@Composable
internal fun durationText(duration: Duration): String {
    val hours = duration.inWholeHours.toInt()
    val minutes = (duration.inWholeMinutes % MINUTES_PER_HOUR).toInt()
    return when {
        hours == 0 -> stringResource(R.string.plan_minutes, minutes)
        minutes == 0 -> stringResource(R.string.plan_hours, hours)
        else -> stringResource(R.string.plan_hours_minutes, hours, minutes)
    }
}

private const val MINUTES_PER_HOUR = 60

/** How wide the widest of [texts] is on one line. */
@Composable
internal fun widthOf(texts: List<String>, style: TextStyle = MaterialTheme.typography.labelLarge): Dp {
    val measurer = rememberTextMeasurer()
    val widest = texts.maxOf { measurer.measure(it, style).size.width }
    return with(LocalDensity.current) { widest.toDp() }
}
