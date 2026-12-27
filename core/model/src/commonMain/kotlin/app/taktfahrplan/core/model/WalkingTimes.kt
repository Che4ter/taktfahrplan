package app.taktfahrplan.core.model

/** How long a walk takes. */
public data class WalkingTime(
    val minutes: Int,
    /** Whether only the halls are known, not the rooms. Then it is rather too long than too short. */
    val isEstimate: Boolean,
)

/**
 * Walking times between rooms.
 *
 * A room without [minutes] gets an estimate if its hall is known: the longest time between the listed rooms of the two
 * halls. Pass the rooms of the current schedule to [including] first, so that it works for those too that were added later.
 */
public class WalkingTimes private constructor(
    private val minutes: Map<RoomId, Map<RoomId, Int>>,
    private val halls: Map<RoomId, Hall>,
    private val betweenHalls: Lazy<Map<Pair<Hall, Hall>, Int>>,
) {
    /** @param halls where the rooms are, as far as it is known */
    public constructor(minutes: Map<RoomId, Map<RoomId, Int>>, halls: Map<RoomId, Hall> = emptyMap()) :
        this(minutes, halls, lazy { longestBetweenHalls(minutes, halls) })

    /** The time from one room to another, 0 within the same room, or `null` if unknown. */
    public fun between(from: RoomId?, to: RoomId?): WalkingTime? {
        if (from == null || to == null) return null
        if (from == to) return WalkingTime(0, isEstimate = false)
        minutes[from]?.get(to)?.let { return WalkingTime(it, isEstimate = false) }
        val fromHall = halls[from] ?: return null
        val toHall = halls[to] ?: return null
        return betweenHalls.value[fromHall to toHall]?.let { WalkingTime(it, isEstimate = true) }
    }

    /** The minutes of [between]. */
    public fun minutes(from: RoomId?, to: RoomId?): Int? = between(from, to)?.minutes

    /** The same times, and estimates for [rooms] that are not listed yet. */
    public fun including(rooms: Collection<Room>): WalkingTimes =
        WalkingTimes(minutes, rooms.associate { it.id to it.hall } + halls, betweenHalls)
}

private fun longestBetweenHalls(minutes: Map<RoomId, Map<RoomId, Int>>, halls: Map<RoomId, Hall>): Map<Pair<Hall, Hall>, Int> {
    val longest = HashMap<Pair<Hall, Hall>, Int>()
    for ((from, times) in minutes) {
        val fromHall = halls[from] ?: continue
        for ((to, time) in times) {
            val toHall = halls[to] ?: continue
            if (from == to || fromHall == Hall.Unknown || toHall == Hall.Unknown) continue
            longest[fromHall to toHall] = maxOf(time, longest[fromHall to toHall] ?: 0)
        }
    }
    return longest
}
