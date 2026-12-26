package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.RoomId
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal const val MAX_TITLE_LENGTH = 80
internal val validMinutes = 5..720

/** What the visitor has typed for an own entry, complete or not. */
internal data class OwnEntryDraft(val title: String, val start: Instant, val minutes: String, val roomId: RoomId?) {
    val isTitleValid: Boolean
        get() = title.isNotBlank() && title.trim().length <= MAX_TITLE_LENGTH

    val areMinutesValid: Boolean
        get() = minutes.toIntOrNull() in validMinutes

    /** The entry with this [id] on [day], or `null` if something is missing or wrong. */
    fun toItem(id: Long, day: CongressDay): PlanItem.Own? {
        if (!isTitleValid || !areMinutesValid || start < day.start || start >= day.end) return null
        return PlanItem.Own(id, title.trim(), start, start + minutes.toInt().minutes, roomId)
    }
}

/** When the clock shows [hour] and [minute] during this congress day. Before six that is the next date. */
internal fun CongressDay.at(hour: Int, minute: Int): Instant =
    start + ((hour + HOURS_PER_DAY - FIRST_HOUR) % HOURS_PER_DAY).hours + minute.minutes

private const val FIRST_HOUR = 6
private const val HOURS_PER_DAY = 24
