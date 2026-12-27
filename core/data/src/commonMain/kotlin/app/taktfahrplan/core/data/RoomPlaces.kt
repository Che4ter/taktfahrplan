package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.network.StatedPlace
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Where the rooms are that were known when the app was built, and how long it takes to walk between them. The feed tells
 * the hall of only a few, and not always the right one.
 */
internal class RoomPlaces private constructor(
    private val places: Map<RoomId, Place>,
    val measuredWalks: MeasuredWalks,
    private val slugs: Map<String, String>,
) {
    fun hallOf(id: RoomId): Hall = places[id]?.hall ?: Hall.Unknown

    fun pointOf(id: RoomId): MapPoint? = places[id]?.point

    /** What the map of the venue calls the place with this [name], or `null` if it has none, or more than one. */
    fun slugOf(name: String): String? = slugs[keyOf(name)]

    /** The room with its place from here, else with the [stated] one. */
    fun room(id: RoomId, name: String, stated: StatedPlace?): Room {
        val hall = hallOf(id)
        // Others get what they are called there, because nobody has looked for them yet.
        val slug = if (id in places) places.getValue(id).slug else slugOf(name)
        return if (hall == Hall.Unknown && stated != null) {
            val room = Room(id, name, stated.hall, pointOf(id), slug = slug)
            if (stated.floor == null) room else room.copy(floor = stated.floor)
        } else {
            Room(id, name, hall, pointOf(id), slug = slug)
        }
    }

    private class Place(val hall: Hall, val point: MapPoint?, val slug: String?)

    companion object {
        /** The places made by `tools/make_room_places.py`. The first access reads two files. */
        val bundled: RoomPlaces by lazy {
            fromJson(
                rooms = readResource("app/taktfahrplan/core/data/room-places.json"),
                slugs = readResource("app/taktfahrplan/core/data/map-places.json"),
            )
        }

        private fun fromJson(rooms: String, slugs: String): RoomPlaces {
            val rooms = Json.decodeFromString<List<RoomPlaceJson>>(rooms)
            val ids = rooms.map { RoomId(it.id) }
            return RoomPlaces(
                places = ids.zip(rooms) { id, room -> id to Place(room.hall, room.mapPoint(), room.slug) }.toMap(),
                measuredWalks = MeasuredWalks(
                    minutes = ids.zip(rooms) { id, room -> id to room.minutesTo(ids) }.toMap(),
                    halls = ids.zip(rooms) { id, room -> id to room.hall }.filter { (_, hall) -> hall != Hall.Unknown }.toMap(),
                ),
                slugs = Json.decodeFromString(slugs),
            )
        }
    }
}

/** What is left of a [name] to compare it, the same as in `tools/make_room_places.py`. */
private fun keyOf(name: String): String = name.lowercase().replace("assembly", "").filter(Char::isLetterOrDigit)

/** One room of the file. [minutes] has one entry per room, in the order of the file, `null` if unknown. */
@Serializable
private class RoomPlaceJson(
    val id: String,
    val name: String,
    val hall: Hall,
    /** Level, x and y. */
    val point: List<Double>?,
    val slug: String?,
    val minutes: List<Int?>,
) {
    fun mapPoint(): MapPoint? = point?.let { (level, x, y) -> MapPoint(level.toInt(), x, y) }

    fun minutesTo(ids: List<RoomId>): Map<RoomId, Int> =
        ids.zip(minutes).mapNotNull { (id, minutes) -> minutes?.let { id to it } }.toMap()
}
