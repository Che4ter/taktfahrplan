package app.taktfahrplan.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val shortestGap = 40.minutes

/** One row in the timeline of a day. */
public sealed interface TimelineEntry {
    /** A planned item that overlaps no other, or a cancelled session. */
    public data class Single(val item: PlanItem) : TimelineEntry

    /** Planned items that form a chain of overlaps, ordered by start. */
    public data class Conflict(val items: List<PlanItem>) : TimelineEntry

    /** The way from the previous planned item to the next one. */
    public data class Walk(
        /** Walking time in minutes. */
        val minutes: Int,
        /** Whether the time between the two items is shorter than the walk. */
        val tooShort: Boolean,
        /** Whether [minutes] is an estimate, see [WalkingTime.isEstimate]. */
        val isEstimate: Boolean = false,
    ) : TimelineEntry

    /** At least 40 minutes without a planned item. */
    public data class Gap(
        val from: Instant,
        val until: Instant,
        /** Candidates that can be attended from start to end, walking included, ordered by start. */
        val fitting: List<SessionId>,
    ) : TimelineEntry
}

/**
 * The timeline of one day, ordered by time. A gap comes before the walk that ends it.
 *
 * Sessions to be watched later are left out. Cancelled sessions are shown, but take no time.
 *
 * @param items the planned items of the day, in any order
 * @param candidates sessions that may fill gaps, in any order, without planned, dismissed and cancelled ones
 * @param now cuts off the part of the gaps that is over, or `null` to keep them whole
 */
public fun buildTimeline(
    items: List<PlanItem>,
    candidates: List<Session>,
    walking: WalkingTimes,
    now: Instant?,
): List<TimelineEntry> {
    val ordered = items.sortedWith(itemOrder)
    val blocks = overlapChains(ordered.filter { it.takesTime })
    val gapFiller = GapFiller(candidates, walking)

    val rows = mutableListOf<Pair<Instant, TimelineEntry>>()
    blocks.forEachIndexed { index, block ->
        val next = block.first()
        if (index > 0) {
            val previous = blocks[index - 1].maxBy { it.end }
            gapFiller.gapBetween(previous, next, now)?.let { rows += it.from to it }
            walkBetween(previous, next, walking)?.let { rows += next.start to it }
        }
        rows += next.start to (block.singleOrNull()?.let(TimelineEntry::Single) ?: TimelineEntry.Conflict(block))
    }
    ordered.filter { it.isCancelled && !it.isForLater }.mapTo(rows) { it.start to TimelineEntry.Single(it) }

    // The sort is stable, so a walk stays right before its destination.
    return rows.sortedBy { (time, _) -> time }.map { (_, entry) -> entry }
}

/** Splits [items], sorted by [itemOrder], into transitive chains of overlaps. */
private fun overlapChains(items: List<PlanItem>): List<List<PlanItem>> {
    val chains = mutableListOf<MutableList<PlanItem>>()
    var chainEnd = Instant.DISTANT_PAST
    for (item in items) {
        if (chains.isNotEmpty() && item.start < chainEnd) {
            chains.last() += item
            chainEnd = maxOf(chainEnd, item.end)
        } else {
            chains += mutableListOf(item)
            chainEnd = item.end
        }
    }
    return chains
}

private fun walkBetween(previous: PlanItem, next: PlanItem, walking: WalkingTimes): TimelineEntry.Walk? {
    if (previous.roomId == next.roomId) return null
    val walk = walking.between(previous.roomId, next.roomId) ?: return null
    return TimelineEntry.Walk(walk.minutes, tooShort = next.start - previous.end < walk.minutes.minutes, walk.isEstimate)
}

/** Finds the candidates for one gap after the other. The gaps must be asked for in order of time. */
private class GapFiller(candidates: List<Session>, private val walking: WalkingTimes) {
    private val candidates = candidates.sortedWith(sessionOrder)

    /** The first candidate that starts late enough for the current gap. */
    private var position = 0

    fun gapBetween(previous: PlanItem, next: PlanItem, now: Instant?): TimelineEntry.Gap? {
        val from = if (now == null) previous.end else maxOf(previous.end, now)
        val until = next.start
        if (until - from < shortestGap) return null

        while (position < candidates.size && candidates[position].start < from) position++
        val fitting = mutableListOf<SessionId>()
        while (position < candidates.size && candidates[position].start < until) {
            val session = candidates[position++]
            val arrival = from + walkingTime(previous.roomId, session.roomId)
            val departure = until - walkingTime(session.roomId, next.roomId)
            if (session.start >= arrival && session.end <= departure) fitting += session.id
        }
        return TimelineEntry.Gap(from, until, fitting)
    }

    private fun walkingTime(from: RoomId?, to: RoomId?): Duration =
        if (from == to) Duration.ZERO else (walking.minutes(from, to) ?: 0).minutes
}

/** Order by start. The ID makes it independent of the order in which sessions arrive. */
internal val sessionOrder: Comparator<Session> = compareBy({ it.start }, { it.end }, { it.id.value })

/** Order by start and end. At equal times sessions come before own entries, each by ID, whatever the input order. */
internal val itemOrder: Comparator<PlanItem> = compareBy(
    { it.start },
    { it.end },
    { (it as? PlanItem.Own)?.id },
    { (it as? PlanItem.Picked)?.session?.id?.value },
)

/** What this item is called. */
public val PlanItem.title: String
    get() = when (this) {
        is PlanItem.Picked -> session.title
        is PlanItem.Own -> title
    }

/** When this item begins. */
public val PlanItem.start: Instant
    get() = when (this) {
        is PlanItem.Picked -> session.start
        is PlanItem.Own -> start
    }

/** When this item is over. */
public val PlanItem.end: Instant
    get() = when (this) {
        is PlanItem.Picked -> session.end
        is PlanItem.Own -> end
    }

/** Whether the visitor cannot be elsewhere during this item. */
internal val PlanItem.takesTime: Boolean
    get() = !isCancelled && !isForLater

private val PlanItem.isCancelled: Boolean
    get() = this is PlanItem.Picked && session.cancelled

private val PlanItem.isForLater: Boolean
    get() = this is PlanItem.Picked && state == PickState.WatchLater

/** The room of this item, or `null` if it has none. */
public val PlanItem.roomId: RoomId?
    get() = when (this) {
        is PlanItem.Picked -> session.roomId
        is PlanItem.Own -> roomId
    }
