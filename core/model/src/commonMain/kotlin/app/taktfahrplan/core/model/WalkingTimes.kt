package app.taktfahrplan.core.model

/** Walking times between rooms. */
public class WalkingTimes(private val minutes: Map<RoomId, Map<RoomId, Int>>) {
    /** Minutes from one room to another, 0 within the same room, or `null` if unknown. */
    public fun minutes(from: RoomId?, to: RoomId?): Int? {
        if (from == null || to == null) return null
        if (from == to) return 0
        return minutes[from]?.get(to)
    }
}
