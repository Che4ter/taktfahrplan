package app.taktfahrplan.core.model

import kotlinx.datetime.LocalTime
import kotlinx.datetime.toLocalDateTime
import kotlin.concurrent.Volatile
import kotlin.time.Instant

/** What the schedule list shows. The default of every property leaves it off. */
public data class ScheduleFilter(
    /** Forms one group with [tracks]: a session passes with either, but a chosen track narrows the main stage. */
    val kinds: Set<SessionKind> = emptySet(),
    val tracks: Set<Track> = emptySet(),
    /** Sessions without any language pass too. */
    val languages: Set<String> = emptySet(),
    /** Names of main stages. Forms one group with [otherRooms] and [halls]: a session passes with any of them. */
    val stages: Set<String> = emptySet(),
    /** Names of rooms that are no main stage. */
    val otherRooms: Set<String> = emptySet(),
    /** Stands for the rooms in these halls that are no main stage. */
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
    /** Keeps only what joined the schedule lately. */
    val onlyNew: Boolean = false,
    /** Keeps only what is interpreted into German Sign Language, see [isSigned]. */
    val onlySigned: Boolean = false,
    /** Words that all have to occur, ignoring case and diacritics. */
    val query: String = "",
)

/** The number of filter groups in use, not counting the query. */
public val ScheduleFilter.activeCount: Int
    get() = listOf(
        kinds.isNotEmpty() || tracks.isNotEmpty(),
        languages.isNotEmpty(),
        stages.isNotEmpty() || otherRooms.isNotEmpty() || halls.isNotEmpty(),
        hasTimeWindow,
        onlyWithoutRecording,
        onlyFittingPlan,
        showDismissed,
        onlyNew,
        onlySigned,
    ).count { it }

/**
 * The sessions that pass [filter], in the same order. Picked sessions are never hidden by [plan] itself.
 * Call it on the whole schedule: [ScheduleFilter.onlyFittingPlan] reads the current times of the picks from it, and a
 * pick it no longer lists blocks nothing.
 *
 * @param new the sessions that [ScheduleFilter.onlyNew] keeps
 */
public fun List<Session>.filteredBy(
    filter: ScheduleFilter,
    plan: Plan,
    rooms: Map<RoomId, Room>,
    new: Set<SessionId> = emptySet(),
): List<Session> {
    val words = filter.query.folded().split(whitespace).filter { it.isNotEmpty() }
    val showDismissed = filter.showDismissed || filter.query.isNotBlank()
    val startsInWindow = if (filter.hasTimeWindow) startWindow(filter.startFrom, filter.startUntil) else null
    val taken = if (filter.onlyFittingPlan) takenTimes(plan) else emptyList()

    val search = TextSearch(words, searchTexts)

    val result = filter { session ->
        val picked = session.id in plan.picks
        (showDismissed || picked || session.repeatKey !in plan.dismissed) &&
            (!filter.onlyNew || session.id in new) &&
            (!filter.onlySigned || session.isSigned) &&
            filter.matchesTopic(session) &&
            (filter.languages.isEmpty() || session.languages.isEmpty() ||
                session.languages.any { it in filter.languages }) &&
            filter.matchesPlace(rooms[session.roomId]) &&
            (!filter.onlyWithoutRecording || session.canOnlyBeSeenLive) &&
            (startsInWindow == null || startsInWindow(session.start)) &&
            (picked || taken.none { (start, end) -> session.start < end && start < session.end }) &&
            (words.isEmpty() || search.matches(session, rooms[session.roomId]))
    }
    search.remember()
    return result
}

/**
 * Reads all texts of the sessions once, so that already the first letter of a query is found fast. Slow, so call it off the
 * main thread. Without it the first query does the same.
 */
public fun List<Session>.prepareSearch(rooms: Map<RoomId, Room>) {
    val search = TextSearch(words = emptyList(), searchTexts)
    forEach { val _ = search.textOf(it, rooms[it.roomId]) }
    search.remember()
}

private val ScheduleFilter.hasTimeWindow: Boolean
    get() = (startFrom != null || startUntil != null) && startFrom != startUntil

private fun ScheduleFilter.matchesTopic(session: Session): Boolean {
    if (kinds.isEmpty() && tracks.isEmpty()) return true
    if (session.track in tracks) return true
    return session.kind in kinds && (tracks.isEmpty() || session.kind != SessionKind.MainStage)
}

private fun ScheduleFilter.matchesPlace(room: Room?): Boolean = when {
    stages.isEmpty() && otherRooms.isEmpty() && halls.isEmpty() -> true
    room?.isMainStage == true -> room.name in stages
    else -> room != null && room.name in otherRooms || (room?.hall ?: Hall.Unknown) in halls
}

private const val SECONDS_PER_DAY = 24 * 60 * 60

/** An open side reaches to the boundary of the congress day, not to midnight. */
private fun startWindow(from: LocalTime?, until: LocalTime?): (Instant) -> Boolean {
    val dayStart = LocalTime(DAY_STARTS_AT_HOUR, 0).toSecondOfDay()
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

/** When [plan] is busy. A pick counts with the time of its listed session, so moves and cancellations apply. */
private fun List<Session>.takenTimes(plan: Plan): List<Pair<Instant, Instant>> =
    filter { !it.cancelled && plan.picks[it.id]?.state == PickState.Going }.map { it.start to it.end } +
        plan.own.map { it.start to it.end }

/** The folded texts of one session, valid as long as the session and its room name stay equal. */
internal class SearchText(val session: Session, val roomName: String?, val text: String)

/**
 * Folding every text on each keystroke is too slow, so it is kept between calls.
 * The map is replaced, never changed: concurrent calls can at worst fold a text twice.
 */
@Volatile
internal var searchTexts: Map<SessionId, SearchText> = emptyMap()
    private set

private class TextSearch(private val words: List<String>, private val known: Map<SessionId, SearchText>) {
    private val added = HashMap<SessionId, SearchText>()

    fun matches(session: Session, room: Room?): Boolean = textOf(session, room).let { text -> words.all { it in text } }

    fun textOf(session: Session, room: Room?): String {
        val cached = known[session.id]?.takeIf { it.roomName == room?.name && it.session == session }
        val text = cached?.text ?: session.searchText(room?.name)
        // Also for an equal but new instance, so that later calls compare by identity again.
        if (cached?.session !== session) added[session.id] = SearchText(session, room?.name, text)
        return text
    }

    fun remember() {
        if (added.isNotEmpty()) searchTexts = known + added
    }
}

private fun Session.searchText(roomName: String?): String =
    // Words contain no whitespace, so the line breaks keep them from matching across two texts.
    buildList {
        add(title)
        addAll(speakers)
        add(abstract.de)
        add(abstract.en)
        add(description.de)
        add(description.en)
        add(roomName)
        // What people call the main stages.
        if (roomName in mainStageNames) add("Saal Hall $roomName")
        add(locationText)
    }.filterNotNull().joinToString("\n").folded()

/**
 * What to search for to find the events at [place], which is a name or what c3nav calls it. Without such a place it is
 * [place] itself.
 */
public fun searchForPlace(place: String, rooms: Collection<Room>, sessions: List<Session>): String {
    val room = rooms.find { it.slug.equals(place, ignoreCase = true) } ?: rooms.find { it.name.equals(place, ignoreCase = true) }
    return when {
        // Their names alone are common words.
        room?.isMainStage == true -> "Saal ${room.name}"
        room != null -> room.name
        else -> sessions.firstOrNull { it.mapSlug.equals(place, ignoreCase = true) }?.locationText?.takeIf(String::isNotBlank) ?: place
    }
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
 * Lower case without diacritics and with ß, æ and œ spelled out, for precomposed and decomposed input alike.
 * A table, because common code has no Unicode normalisation.
 */
private fun String.folded(): String {
    val result = StringBuilder(length)
    for (char in this) {
        if (char in combiningMarks) continue
        val lower = char.lowercaseChar()
        when {
            lower < '\u0080' -> result.append(lower)
            lower == 'ß' -> result.append("ss")
            lower == 'æ' -> result.append("ae")
            lower == 'œ' -> result.append("oe")
            else -> result.append(diacritics[lower] ?: lower)
        }
    }
    return result.toString()
}
