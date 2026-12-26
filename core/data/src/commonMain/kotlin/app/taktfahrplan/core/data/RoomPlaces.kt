package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.WalkingTimes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where the rooms are and how long it takes to walk between them. The feed knows neither. */
internal class RoomPlaces private constructor(
    private val places: Map<RoomId, Place>,
    val walkingTimes: WalkingTimes,
) {
    fun hallOf(id: RoomId): Hall = places[id]?.hall ?: Hall.Unknown

    fun pointOf(id: RoomId): MapPoint? = places[id]?.point

    private class Place(val hall: Hall, val point: MapPoint?)

    companion object {
        /** The places made by `tools/make_room_places.py`. The first access reads a file. */
        val bundled: RoomPlaces by lazy {
            fromJson(readResource("app/taktfahrplan/core/data/room-places.json"))
        }

        private fun fromJson(json: String): RoomPlaces {
            val rooms = Json.decodeFromString<List<RoomPlaceJson>>(json)
            val ids = rooms.map { RoomId(it.id) }
            return RoomPlaces(
                places = ids.zip(rooms) { id, room -> id to Place(room.hall, room.mapPoint()) }.toMap(),
                walkingTimes = WalkingTimes(ids.zip(rooms) { id, room -> id to room.minutesTo(ids) }.toMap()),
            )
        }
    }
}

/** One room of the file. [minutes] has one entry per room, in the order of the file, `null` if unknown. */
@Serializable
private class RoomPlaceJson(
    val id: String,
    val name: String,
    val hall: Hall,
    /** Level, x and y. */
    val point: List<Double>?,
    val minutes: List<Int?>,
) {
    fun mapPoint(): MapPoint? = point?.let { (level, x, y) -> MapPoint(level.toInt(), x, y) }

    fun minutesTo(ids: List<RoomId>): Map<RoomId, Int> =
        ids.zip(minutes).mapNotNull { (id, minutes) -> minutes?.let { id to it } }.toMap()
}
