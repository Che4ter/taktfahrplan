package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.ScheduleFilter
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** When sessions start, in Berlin time. An open side reaches to the start or the end of the congress day. */
internal data class StartWindow(val from: LocalTime?, val until: LocalTime?) {
    companion object {
        val Any = StartWindow(null, null)
        val Afternoon = StartWindow(LocalTime(12, 0), LocalTime(18, 0))
        val Evening = StartWindow(LocalTime(18, 0), LocalTime(22, 0))
        val Night = StartWindow(LocalTime(22, 0), null)
    }
}

internal val ScheduleFilter.startWindow: StartWindow
    get() = StartWindow(startFrom, startUntil)

internal fun ScheduleFilter.with(window: StartWindow): ScheduleFilter =
    copy(startFrom = window.from, startUntil = window.until)

private const val FIRST_HOUR = 6f
private const val LAST_HOUR = 30f
private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR

/** The congress day in hours since midnight, so that the night follows as 24 to 30. */
internal val DayHours: ClosedFloatingPointRange<Float> = FIRST_HOUR..LAST_HOUR

internal const val HOURS_PER_STEP = 0.5f

internal fun StartWindow.toHours(): ClosedFloatingPointRange<Float> =
    (from?.hourOfDay() ?: FIRST_HOUR)..(until?.hourOfDay()?.takeIf { it > FIRST_HOUR } ?: LAST_HOUR)

private fun LocalTime.hourOfDay(): Float {
    val hours = toSecondOfDay() / SECONDS_PER_HOUR.toFloat()
    return if (hours < FIRST_HOUR) hours + LAST_HOUR - FIRST_HOUR else hours
}

internal fun startWindowOf(hours: ClosedFloatingPointRange<Float>) = StartWindow(
    from = hours.start.takeIf { it > FIRST_HOUR }?.toTime(),
    until = hours.endInclusive.takeIf { it < LAST_HOUR }?.toTime(),
)

private fun Float.toTime() = LocalTime.fromSecondOfDay((this * SECONDS_PER_HOUR).roundToInt() % SECONDS_PER_DAY)

/** From [now] for two hours, but not beyond the end of [day]. */
internal fun nextTwoHours(now: Instant, day: CongressDay): StartWindow {
    val until = now + 2.hours
    return StartWindow(from = now.berlinMinute(), until = if (until < day.end) until.berlinMinute() else null)
}

private val berlin = TimeZoneContext.System.get("Europe/Berlin")

private fun Instant.berlinMinute(): LocalTime = toLocalDateTime(berlin).let { LocalTime(it.hour, it.minute) }

internal fun Instant.berlinDate(): LocalDate = toLocalDateTime(berlin).date
