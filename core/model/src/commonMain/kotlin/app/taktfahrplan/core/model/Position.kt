package app.taktfahrplan.core.model

import kotlin.time.Instant

/** How a position was determined. */
public enum class PositionSource {
    /** The visitor chose the room. */
    Manual,

    /** Congress Navi, the navigation app, knows the place, and the room is the one next to it. */
    Navi,
}

/** Where the visitor is. */
public data class Position(
    val roomId: RoomId,
    val source: PositionSource,
    /** Radius of uncertainty, or `null` if unknown. */
    val precisionMeters: Double?,
    /** Whether the visitor can just as well be in another room, because the position is not precise enough to tell. */
    val isEstimate: Boolean = false,
)

/** What Congress Navi says about the visitor. */
public data class NaviPosition(
    val point: MapPoint,
    val accuracyMeters: Double,
    val measuredAt: Instant,
    /** How fast the visitor walks in metres per second, or `null` if Congress Navi does not say. */
    val walkingSpeed: Double?,
)

/** The one of the [rooms] that this position is next to, or `null` if there is none nearby. */
public fun NaviPosition.toPosition(rooms: Collection<Room>): Position? {
    val nearest = nearestRoom(point, rooms) ?: return null
    return Position(
        roomId = nearest.id,
        source = PositionSource.Navi,
        precisionMeters = accuracyMeters,
        isEstimate = nearest.metersToSecond != null && accuracyMeters > nearest.metersToSecond,
    )
}
