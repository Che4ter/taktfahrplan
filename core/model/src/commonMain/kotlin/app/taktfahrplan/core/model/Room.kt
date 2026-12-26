package app.taktfahrplan.core.model

import kotlin.jvm.JvmInline

/** The room GUID of the schedule feed. */
@JvmInline
public value class RoomId(public val value: String)

/** The halls of the congress venue. */
public enum class Hall { A1, A4, A4Upper, B1, B2, B3, B4, B7, FoyerEast, Entrance, Unknown }

/** A room and, if known, where it is. */
public data class Room(val id: RoomId, val name: String, val hall: Hall, val point: MapPoint?)

/** A position on the venue map, in the coordinates of the indoor navigation. */
public data class MapPoint(val level: Int, val x: Double, val y: Double)
