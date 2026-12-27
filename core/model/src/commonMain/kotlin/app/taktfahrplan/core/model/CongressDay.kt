package app.taktfahrplan.core.model

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal val berlin = TimeZoneContext.System.get("Europe/Berlin")

internal const val DAY_STARTS_AT_HOUR = 6

/** The date in Berlin. */
public fun Instant.berlinDate(): LocalDate = toLocalDateTime(berlin).date

/** A day of the congress. It runs from 06:00 to 06:00 Berlin time, so the night belongs to the day before. */
public enum class CongressDay(date: LocalDate) {
    Day1(LocalDate(2026, 12, 27)),
    Day2(LocalDate(2026, 12, 28)),
    Day3(LocalDate(2026, 12, 29)),
    Day4(LocalDate(2026, 12, 30)),
    ;

    /** The first instant of the day. */
    public val start: Instant = date.atTime(DAY_STARTS_AT_HOUR, 0).toInstant(berlin, TransitionHandler.REJECT_TRANSITIONS)

    /** The first instant after the day. */
    public val end: Instant =
        date.plus(1, DateTimeUnit.DAY).atTime(DAY_STARTS_AT_HOUR, 0).toInstant(berlin, TransitionHandler.REJECT_TRANSITIONS)
}

/** The congress day [instant] falls on, or `null` outside the congress. */
public fun congressDayOf(instant: Instant): CongressDay? =
    CongressDay.entries.firstOrNull { instant >= it.start && instant < it.end }

/** The congress day of [instant]. What lies outside the congress belongs to its first or last day. */
public fun nearestCongressDay(instant: Instant): CongressDay =
    congressDayOf(instant) ?: if (instant < CongressDay.Day1.start) CongressDay.Day1 else CongressDay.entries.last()
