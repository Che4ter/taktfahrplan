package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncError
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.ui.share.SessionToShare
import app.taktfahrplan.feature.schedule.calendar.CalendarDay
import kotlin.time.Instant

internal sealed interface ScheduleUiState {
    data object Loading : ScheduleUiState

    /** There has never been a schedule on this device, and loading it failed. */
    data class Offline(val error: SyncError, val retrying: Boolean) : ScheduleUiState

    data class Content(
        val day: CongressDay,
        /** `null` outside the congress. */
        val today: CongressDay?,
        /** The days with picks or own entries. */
        val plannedDays: Set<CongressDay>,
        /** The sessions of [day], or of all days while searching. */
        val listGroups: List<SessionGroup>,
        /** What is over on [today], or `null` if there is nothing. */
        val earlier: Earlier?,
        /** The group to show for the current time, or `null` if [day] is another day. */
        val nowGroupId: String?,
        /** Among the results of a search, the first group with something that is not over, or `null` if there is none. */
        val firstResultAheadId: String?,
        val counts: ScheduleCounts,
        val filter: ScheduleFilter,
        /** The filter preset for the next two hours, or `null` if [day] is another day. */
        val nextTwoHours: StartWindow?,
        /** Whether [nextTwoHours] is in [filter], which then changes with the time. */
        val followsNow: Boolean,
        /** The main stages to filter by. */
        val stages: List<Room>,
        /** The other rooms to filter by, those with the most sessions first. */
        val otherRooms: List<Room>,
        /** The halls to filter the other rooms by. */
        val halls: List<Hall>,
        val colorMode: ColorMode,
        val lastUpdate: LastUpdate?,
        /** `null` for the list. */
        val calendar: CalendarDay?,
        /** The current time in the minutes of [calendar], or the closest one that it shows. `null` if [day] is another day. */
        val closestToNow: Float?,
        val refreshing: Boolean = false,
        val lastChange: PickChange? = null,
        /** What the visitor has not been shown yet, or `null` if there is nothing. */
        val hint: PickHint? = null,
    ) : ScheduleUiState {
        val searching: Boolean
            get() = filter.query.isNotBlank()

        /** The list from top to bottom. Kept, because scrolling looks into it for every row. */
        val listItems: List<ListItem> by lazy { listItemsOf(this) }
    }
}

/** What one cannot see: how to pick a session by swiping it in the list, or by a long press in the calendar. */
internal enum class PickHint { Swipe, LongPress }

/** Sessions with the same start, or all that are running. */
internal data class SessionGroup(
    val id: String,
    val day: CongressDay,
    /** `null` for the running sessions. */
    val start: Instant?,
    /** All sessions of the group, also those that are not in [rows]. */
    val count: Int,
    val rows: List<ScheduleRow>,
) {
    val hiddenCount: Int
        get() = count - rows.size
}

/** One session in the list, as data that the screen puts into words. */
internal data class ScheduleRow(
    val id: SessionId,
    val title: String,
    val speakers: String?,
    val start: Instant,
    val end: Instant,
    val room: Room?,
    val locationText: String?,
    val languages: List<String>,
    val kind: SessionKind,
    val track: Track?,
    val pick: PickState?,
    val recordingPlanned: Boolean,
    /** The next start of a repetition. */
    val nextRepeat: Instant?,
    val cancelled: Boolean,
    /** Whether it joined the schedule lately and the visitor has not opened it. */
    val isNew: Boolean,
    /** Whether the visitor turned it down and did not pick it. The filter and the search can show it all the same. */
    val turnedDown: Boolean,
    val change: UnseenChange?,
    val hubUrl: String,
    val way: Way? = null,
)

/** What others get to know about it. */
internal fun ScheduleRow.toShare() =
    SessionToShare(title, speakers, start, end, room, locationText, languages, kind, track, cancelled, hubUrl)

internal data class Earlier(val count: Int, val shown: Boolean)

/** Numbers for the list as it is, thus for one day or, while searching, for all. */
internal data class ScheduleCounts(
    val hits: Int,
    val hitsPerDay: Map<CongressDay, Int>,
    /** How many sessions each kind has under the rest of the filter. */
    val kinds: Map<SessionKind, Int>,
    val tracks: Map<Track, Int>,
    /** Sessions that the visitor turned down. */
    val dismissed: Int,
    /** The new sessions under the rest of the filter. */
    val new: Int,
    /** Whether any day has something with sign language. */
    val anySigned: Boolean = false,
)

/** How old the schedule is. */
internal data class LastUpdate(
    val time: Instant,
    /** Whether [time] is today, so that the hour alone is clear. */
    val isToday: Boolean,
    /** Why there is no newer schedule, or `null` if the last try succeeded. */
    val error: SyncError?,
)
