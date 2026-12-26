package app.taktfahrplan.core.model

/** Walking times between rooms. */
public class WalkingTimes(private val minutes: Map<RoomId, Map<RoomId, Int>>) {
    /** Minutes from one room to another, or `null` if unknown. */
    public fun minutes(from: RoomId?, to: RoomId?): Int? {
        if (from == null || to == null) return null
        return minutes[from]?.get(to)
    }
}
