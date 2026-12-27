package app.taktfahrplan.core.model

import kotlin.math.hypot

/**
 * The room stands for the visitor's place when walking times are looked up. 50 metres are a walk of less than a minute,
 * and the walking times are in whole minutes. From further away they would be wrong, and so would the room as a place.
 */
private const val MAX_METERS = 50.0

/** The room next to a point, see [nearestRoom]. */
internal data class NearestRoom(
    val id: RoomId,
    /** How far the point is from the second nearest room on the level, or `null` if there is only one. */
    val metersToSecond: Double?,
)

/** The room closest to [point] on the same level, or `null` if none is near. Rooms without a known place do not count. */
internal fun nearestRoom(point: MapPoint, rooms: Collection<Room>): NearestRoom? {
    val byDistance = rooms
        .mapNotNull { room -> room.point?.takeIf { it.level == point.level }?.let { room.id to it.metersTo(point) } }
        .sortedBy { (_, meters) -> meters }
    val (id, meters) = byDistance.firstOrNull() ?: return null
    return if (meters <= MAX_METERS) NearestRoom(id, metersToSecond = byDistance.getOrNull(1)?.second) else null
}

/** The coordinates of the map are metres. */
private fun MapPoint.metersTo(other: MapPoint): Double = hypot(x - other.x, y - other.y)
