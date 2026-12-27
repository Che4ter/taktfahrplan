package app.taktfahrplan.core.model

import kotlin.time.Instant

/** A day that the visitor looks at instead of the current one. That counts [until] the current one is over. */
public data class ChosenDay(val day: CongressDay, val until: Instant)

/** What a tap on this day at [now] chooses. `null` for the current day, which goes on with the date. */
public fun CongressDay.chosenAt(now: Instant): ChosenDay? =
    if (this == nearestCongressDay(now)) null else ChosenDay(this, until = nextDayChange(now))

/** The day to show at [now], which is the current one without a choice that still counts. */
public fun ChosenDay?.dayAt(now: Instant): CongressDay = this?.takeIf { now < it.until }?.day ?: nearestCongressDay(now)

/** When the first congress day begins or the current one ends. After the last one that is never. */
public fun nextDayChange(now: Instant): Instant =
    if (now < CongressDay.Day1.start) CongressDay.Day1.start else congressDayOf(now)?.end ?: Instant.DISTANT_FUTURE
