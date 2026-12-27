package app.taktfahrplan.core.model

import kotlin.math.ceil

/** An estimate gets this on top of the longest time between the two halls, because the room can be further away. */
private const val MARGIN = 2

/** The least that an estimate assumes, because a hall is large. */
private const val SHORTEST_ESTIMATE = 3

/** How long a walk takes. */
public data class WalkingTime(
    val minutes: Int,
    /** Whether only the halls are known, not the rooms. Then it is rather too long than too short. */
    val isEstimate: Boolean,
)

/** Walking times between the rooms of a schedule, see [MeasuredWalks.among]. */
public class WalkingTimes internal constructor(
    private val minutes: Map<RoomId, Map<RoomId, Int>>,
    private val halls: Map<RoomId, Hall>,
    private val longestBetweenHalls: Lazy<Map<Pair<Hall, Hall>, Int>>,
    private val speed: Double?,
) {
    /** The time from one room to another, 0 within the same room, or `null` if unknown. */
    public fun between(from: RoomId?, to: RoomId?): WalkingTime? {
        if (from == null || to == null) return null
        if (from == to) return WalkingTime(0, isEstimate = false)
        minutes[from]?.get(to)?.let { return WalkingTime(atPace(it), isEstimate = false) }
        return estimate(halls[from] ?: return null, halls[to] ?: return null)?.let { WalkingTime(atPace(it), isEstimate = true) }
    }

    /**
     * Full minutes are rounded up, so the way takes half a minute less on average. Else a pace that is hardly any slower
     * would add a minute to most ways.
     */
    private fun atPace(minutes: Int): Int =
        if (speed == null || minutes == 0) minutes else ceil((minutes - 0.5) * MeasuredWalks.SPEED / speed).toInt()

    /** The minutes of [between]. */
    public fun minutes(from: RoomId?, to: RoomId?): Int? = between(from, to)?.minutes

    private fun estimate(from: Hall, to: Hall): Int? {
        val longest = longestBetweenHalls.value[from to to] ?: if (from == to) 0 else return null
        return maxOf(longest + MARGIN, SHORTEST_ESTIMATE)
    }
}

/**
 * The walking times that were known when the app was built. They do not know the rooms that were added since, so they only
 * give an answer [among] the rooms of the current schedule.
 *
 * @param halls where the measured rooms are, as far as it is known
 */
public class MeasuredWalks(
    private val minutes: Map<RoomId, Map<RoomId, Int>>,
    private val halls: Map<RoomId, Hall> = emptyMap(),
) {
    private val longestBetweenHalls = lazy { longestBetweenHalls() }

    /**
     * These times, and estimates by the halls for those of the [rooms] that were not measured.
     *
     * @param speed how fast the visitor walks in metres per second, or `null` for [SPEED]
     */
    public fun among(rooms: Collection<Room>, speed: Double? = null): WalkingTimes =
        WalkingTimes(minutes, (rooms.associate { it.id to it.hall } + halls).filterValues { it != Hall.Unknown }, longestBetweenHalls, speed)

    private fun longestBetweenHalls(): Map<Pair<Hall, Hall>, Int> {
        val longest = HashMap<Pair<Hall, Hall>, Int>()
        for ((from, times) in minutes) {
            val fromHall = halls[from] ?: continue
            for ((to, time) in times) {
                val toHall = halls[to] ?: continue
                if (from != to) longest[fromHall to toHall] = maxOf(time, longest[fromHall to toHall] ?: 0)
            }
        }
        return longest
    }

    public companion object {
        /** The pace in metres per second that the times were worked out with, in `tools/make_room_places.py`. */
        public const val SPEED: Double = 1.05
    }
}
