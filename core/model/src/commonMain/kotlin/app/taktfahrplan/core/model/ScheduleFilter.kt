package app.taktfahrplan.core.model

import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** What the schedule list shows. The default of every property leaves it off. */
public data class ScheduleFilter(
    /** Forms one group with [tracks]: a session passes with either, but a chosen track narrows the main stage. */
    val kinds: Set<SessionKind> = emptySet(),
    val tracks: Set<Track> = emptySet(),
    /** Sessions without any language pass too. */
    val languages: Set<String> = emptySet(),
    val halls: Set<Hall> = emptySet(),
    /** Earliest start in Berlin time, inclusive. Later than [startUntil] means across midnight, equal to it means off. */
    val startFrom: LocalTime? = null,
    /** Latest start in Berlin time, exclusive. */
    val startUntil: LocalTime? = null,
    /** Keeps only main stage sessions that will not be recorded. */
    val onlyWithoutRecording: Boolean = false,
    /** Hides what overlaps a Going pick or an own entry. */
    val onlyFittingPlan: Boolean = false,
    val showDismissed: Boolean = false,
    /** Words that all have to occur, ignoring case and diacritics. */
    val query: String = "",
)

/** The number of filter groups in use, not counting the query. */
public val ScheduleFilter.activeCount: Int
    get() = listOf(
        kinds.isNotEmpty() || tracks.isNotEmpty(),
        languages.isNotEmpty(),
        halls.isNotEmpty(),
        hasTimeWindow,
        onlyWithoutRecording,
        onlyFittingPlan,
        showDismissed,
    ).count { it }

/** The sessions that pass [filter], in the same order. Picked sessions are never hidden by [plan] itself. */
public fun List<Session>.filteredBy(filter: ScheduleFilter, plan: Plan, rooms: Map<RoomId, Room>): List<Session> {
    val words = filter.query.folded().split(whitespace).filter { it.isNotEmpty() }
    val showDismissed = filter.showDismissed || filter.query.isNotBlank()
    val startsInWindow = if (filter.hasTimeWindow) startWindow(filter.startFrom, filter.startUntil) else null
    val taken = if (filter.onlyFittingPlan) plan.takenTimes() else emptyList()

    return filter { session ->
        val picked = session.id in plan.picks
        (showDismissed || picked || session.repeatKey !in plan.dismissed) &&
            filter.matchesTopic(session) &&
            (filter.languages.isEmpty() || session.languages.isEmpty() ||
                session.languages.any { it in filter.languages }) &&
            (filter.halls.isEmpty() || (rooms[session.roomId]?.hall ?: Hall.Unknown) in filter.halls) &&
            (!filter.onlyWithoutRecording || session.kind == SessionKind.MainStage && !session.recordingPlanned) &&
            (startsInWindow == null || startsInWindow(session.start)) &&
            (picked || taken.none { (start, end) -> session.start < end && start < session.end }) &&
            (words.isEmpty() || session.containsAll(words, rooms[session.roomId]))
    }
}

private val ScheduleFilter.hasTimeWindow: Boolean
    get() = (startFrom != null || startUntil != null) && startFrom != startUntil

private fun ScheduleFilter.matchesTopic(session: Session): Boolean {
    if (kinds.isEmpty() && tracks.isEmpty()) return true
    if (session.track in tracks) return true
    return session.kind in kinds && (tracks.isEmpty() || session.kind != SessionKind.MainStage)
}

private val berlin = TimeZoneContext.System.get("Europe/Berlin")

private const val SECONDS_PER_DAY = 24 * 60 * 60

/** An open side reaches to the boundary of the congress day, not to midnight. */
private fun startWindow(from: LocalTime?, until: LocalTime?): (Instant) -> Boolean {
    val dayStart = CongressDay.Day1.start.toLocalDateTime(berlin).time.toSecondOfDay()
    fun sinceDayStart(time: LocalTime) = (time.toSecondOfDay() - dayStart).mod(SECONDS_PER_DAY)
    val begin = from?.let(::sinceDayStart) ?: 0
    // Until the start of the day means until its end.
    val end = until?.let(::sinceDayStart)?.takeIf { it > 0 } ?: SECONDS_PER_DAY

    return { start ->
        val time = start.toLocalDateTime(berlin).time
        when {
            from == null || until == null -> sinceDayStart(time) in begin..<end
            from < until -> time >= from && time < until
            else -> time >= from || time < until
        }
    }
}

private fun Plan.takenTimes(): List<Pair<Instant, Instant>> =
    picks.values.filter { it.state == PickState.Going }.map { it.start to it.end } +
        own.map { it.start to it.end }

private fun Session.containsAll(words: List<String>, room: Room?): Boolean {
    // Words contain no whitespace, so the line breaks keep them from matching across two texts.
    val text = buildList {
        add(title)
        addAll(speakers)
        add(abstract.de)
        add(abstract.en)
        add(description.de)
        add(description.en)
        add(room?.name)
        add(locationText)
    }.filterNotNull().joinToString("\n").folded()
    return words.all { it in text }
}

private val whitespace = Regex("""\s+""")

private val diacritics = mapOf(
    'a' to "àáâãäåāăą",
    'c' to "çćĉċč",
    'd' to "ďđ",
    'e' to "èéêëēĕėęě",
    'g' to "ĝğġģ",
    'h' to "ĥħ",
    'i' to "ìíîïĩīĭįı",
    'j' to "ĵ",
    'k' to "ķ",
    'l' to "ĺļľŀł",
    'n' to "ñńņň",
    'o' to "òóôõöøōŏő",
    'r' to "ŕŗř",
    's' to "śŝşšș",
    't' to "ţťŧț",
    'u' to "ùúûüũūŭůűų",
    'w' to "ŵ",
    'y' to "ýÿŷ",
    'z' to "źżž",
).flatMap { (plain, marked) -> marked.map { it to plain } }.toMap()

private val combiningMarks = '\u0300'..'\u036F'

/**
 * Lower case without diacritics, for precomposed and decomposed input alike.
 * A table, because common code has no Unicode normalisation.
 */
private fun String.folded(): String {
    val result = StringBuilder(length)
    for (char in this) {
        if (char in combiningMarks) continue
        val lower = char.lowercaseChar()
        result.append(if (lower < '\u0080') lower else diacritics[lower] ?: lower)
    }
    return result.toString()
}
