package app.taktfahrplan.feature.plan

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.TimelineEntry
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.buildTimeline
import app.taktfahrplan.core.model.canOnlyBeSeenLive
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.end
import app.taktfahrplan.core.model.hasPlace
import app.taktfahrplan.core.model.nearestCongressDay
import app.taktfahrplan.core.model.roomId
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.stateOf
import app.taktfahrplan.core.model.suggest
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val bySchedule: Comparator<Session> = compareBy({ it.start }, { it.end }, { it.id.value })

/**
 * What has no place comes last, because nobody can go there. Of the others the main stage comes first, and there what is
 * never recorded.
 */
private val bestForAGap: Comparator<Session> =
    compareBy({ !it.hasPlace }, { it.kind != SessionKind.MainStage }, { !it.canOnlyBeSeenLive })

/** The timeline of [day] at the time [now]. */
internal fun rowsOf(
    day: CongressDay,
    sessions: List<Session>,
    rooms: Map<RoomId, Room>,
    plan: Plan,
    measured: MeasuredWalks,
    now: Instant,
    changes: Map<SessionId, UnseenChange> = emptyMap(),
): List<PlanRow> {
    val ofDay = sessions.filter { nearestCongressDay(it.start) == day }
    val picked = ofDay.mapNotNull { session -> plan.picks[session.id]?.let { PlanItem.Picked(session, it.state) } }
        .filter { it.state != PickState.WatchLater }
    val items = picked + plan.own.filter { nearestCongressDay(it.start) == day }
    val candidates = ofDay.filter { it.id !in plan.picks && it.repeatKey !in plan.dismissed && !it.cancelled }
    return RowBuilder(sessions, rooms, isToday = congressDayOf(now) == day, now, items, changes)
        .rowsOf(buildTimeline(items, candidates, measured.among(rooms.values), now))
}

private class RowBuilder(
    private val sessions: List<Session>,
    private val rooms: Map<RoomId, Room>,
    private val isToday: Boolean,
    private val now: Instant,
    items: List<PlanItem>,
    private val changes: Map<SessionId, UnseenChange>,
) {
    private val byId: Map<SessionId, Session> by lazy { sessions.associateBy { it.id } }

    private val next: PlanItem? = items
        .filter { it.start > now && !it.isCancelled && (it as? PlanItem.Picked)?.state != PickState.Maybe }
        .minByOrNull { it.start }
        .takeIf { isToday }

    fun rowsOf(timeline: List<TimelineEntry>): List<PlanRow> {
        val rows = timeline.mapIndexed { index, entry ->
            when (entry) {
                is TimelineEntry.Single -> PlanRow.Entry(entryOf(entry.item))
                is TimelineEntry.Conflict -> PlanRow.Conflict(entry.items.map(::entryOf), resolutionOf(entry.items))
                is TimelineEntry.Walk -> walkOf(entry, timeline, index)
                is TimelineEntry.Gap -> gapOf(entry)
            }
        }
        if (!isToday || rows.isEmpty()) return rows
        val nowIndex = nowIndexIn(timeline)
        return rows.take(nowIndex) + PlanRow.Now(now) + rows.drop(nowIndex)
    }

    /** The place before the first item ahead, and also before the way that leads to it. */
    private fun nowIndexIn(timeline: List<TimelineEntry>): Int {
        val ahead = timeline.indexOfFirst { entry -> entry.items.any() && entry.items.first().start > now }
        if (ahead < 0) return timeline.size
        return (ahead downTo 1).firstOrNull { timeline[it - 1].items.any() } ?: 0
    }

    private fun entryOf(item: PlanItem) =
        PlanEntry(
            item = item,
            room = rooms[item.roomId],
            isOver = item.end <= now,
            isNext = item == next,
            change = (item as? PlanItem.Picked)?.let { changes[it.session.id] },
        )

    private fun walkOf(walk: TimelineEntry.Walk, timeline: List<TimelineEntry>, index: Int): PlanRow.Walk {
        val from = timeline.take(index).flatMap { it.items }.filter { !it.isCancelled }.maxBy { it.end }
        val to = timeline[index + 1].items.first()
        val room = rooms[to.roomId]?.takeIf { it.hall != Hall.Unknown && it.hall != rooms[from.roomId]?.hall }
        return PlanRow.Walk(
            minutes = walk.minutes,
            isEstimate = walk.isEstimate,
            available = if (walk.tooShort) (to.start - from.end).inWholeMinutes.toInt() else null,
            to = room,
            isOver = to.start <= now,
            key = "walk to ${entryOf(to).key}",
        )
    }

    private fun gapOf(gap: TimelineEntry.Gap): PlanRow.Gap {
        val events = gap.fitting.map { id ->
            val session = byId.getValue(id)
            PlannedEvent(session, rooms[session.roomId], pick = null)
        }
        return PlanRow.Gap(gap.from, gap.until, events.sortedWith(compareBy(bestForAGap) { it.session }))
    }

    private fun resolutionOf(items: List<PlanItem>): Resolution? {
        val ahead = items.filter { it.end > now }
        if (!ahead.overlap()) return null
        val suggestion = suggest(ahead) { it.nextRepeat() != null }
        if (suggestion.watchLater.isEmpty() && suggestion.drop.isEmpty()) return Resolution.MoveOwn
        val picked = ahead.filterIsInstance<PlanItem.Picked>().map { it.session }
        return Resolution.Suggested(
            suggestion = suggestion,
            keep = ahead.filter { it is PlanItem.Own || it is PlanItem.Picked && it.session.id in suggestion.keep }.map { it.title },
            watchLater = picked.filter { it.id in suggestion.watchLater }.map { it.title },
            drop = picked.filter { it.id in suggestion.drop }.map { it.title },
            repeats = picked.filter { it.id !in suggestion.keep }
                .mapNotNull { session -> session.nextRepeat()?.let { LaterRepeat(session.title, it.start) } },
        )
    }

    private fun Session.nextRepeat(): Session? = sessions
        .filter { it.repeatKey == repeatKey && it.start > maxOf(start, now) && !it.cancelled }
        .minByOrNull { it.start }
}

/** Whether any of these items, ordered by start, overlap. */
private fun List<PlanItem>.overlap(): Boolean {
    var latestEnd = Instant.DISTANT_PAST
    return any { item -> (item.start < latestEnd).also { latestEnd = maxOf(latestEnd, item.end) } }
}

private val TimelineEntry.items: List<PlanItem>
    get() = when (this) {
        is TimelineEntry.Single -> listOf(item)
        is TimelineEntry.Conflict -> items
        is TimelineEntry.Walk, is TimelineEntry.Gap -> emptyList()
    }

private val PlanItem.isCancelled: Boolean
    get() = this is PlanItem.Picked && session.cancelled

internal val PlanItem.title: String
    get() = when (this) {
        is PlanItem.Picked -> session.title
        is PlanItem.Own -> title
    }

/** A session to decide about, or one that is decided. */
internal data class ShortlistItem(val session: Session, val isOpen: Boolean)

/**
 * What can still be attended on [day], ordered by start and each title once. It is decided if the visitor dismissed it
 * or picked one of its repetitions, on whatever day. The session with the ID [shown] stands for its repetitions, all others
 * are represented by the first one.
 */
internal fun shortlistOf(
    day: CongressDay,
    sessions: List<Session>,
    plan: Plan,
    now: Instant,
    shown: SessionId? = null,
): List<ShortlistItem> {
    val available = sessions.filter { !it.cancelled }
    val picked = available.filter { it.id in plan.picks }.mapTo(HashSet()) { it.repeatKey }
    val ahead = available.filter { it.start > now && nearestCongressDay(it.start) == day }
    val shownKey = ahead.find { it.id == shown }?.repeatKey
    return ahead
        .filter { it.repeatKey != shownKey || it.id == shown }
        .sortedWith(bySchedule)
        .distinctBy { it.repeatKey }
        .map { ShortlistItem(it, isOpen = it.repeatKey !in plan.dismissed && it.repeatKey !in picked) }
}

/** What the visitor wants to watch later, and everything else they planned that has a recording by now, from all days. */
internal fun watchLaterOf(
    sessions: List<Session>,
    rooms: Map<RoomId, Room>,
    plan: Plan,
    media: Media,
    now: Instant,
    changes: Map<SessionId, UnseenChange> = emptyMap(),
): List<WatchLaterEvent> = sessions
    .filter { it.id in plan.picks }
    .sortedWith(bySchedule)
    .map {
        val event = PlannedEvent(it, rooms[it.roomId], plan.picks[it.id]?.state, changes[it.id])
        WatchLaterEvent(event, media.stateOf(it, now))
    }
    .filter { it.event.pick == PickState.WatchLater || it.media is MediaState.Recorded }

private val HALF_HOUR = 30.minutes
private val EVENING = 12.hours

/** The next half hour, or six in the evening on another day. */
internal fun newEntryStart(day: CongressDay, now: Instant): Instant {
    if (congressDayOf(now) != day) return day.start + EVENING
    val halfHours = ((now - day.start).inWholeSeconds + HALF_HOUR.inWholeSeconds - 1) / HALF_HOUR.inWholeSeconds
    return minOf(day.start + HALF_HOUR * halfHours.toInt(), day.end - HALF_HOUR)
}
