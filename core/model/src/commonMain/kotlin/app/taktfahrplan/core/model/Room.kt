package app.taktfahrplan.core.model

import kotlin.jvm.JvmInline

/** The room GUID of the schedule feed. */
@JvmInline
public value class RoomId(public val value: String)

/**
 * The buildings of the congress venue. [A4Upper] are the conference rooms above hall A4, [Entrance] is the central one.
 * [B1] to [B4] have a ground and an upper floor.
 */
public enum class Hall { A1, A2, A4, A4Upper, B1, B2, B3, B4, B7, FoyerEast, Entrance, Unknown }

/** A room and, if known, where it is. */
public data class Room(val id: RoomId, val name: String, val hall: Hall, val point: MapPoint?)

/** The levels of the indoor navigation, by their floor above the ground. */
private val floorsOfLevels = mapOf(2 to 0, 214 to 1, 215 to 2, 216 to 3)

/** Rooms such as `B4/1_Workshop Space 1` are named after their building and their floor. */
private val floorInName = Regex("""^[AB]\d/(\d)_""")

/** The floor above the ground, thus 0 for the ground floor, or `null` if neither the map nor the name tells it. */
public val Room.floor: Int?
    get() = floorsOfLevels[point?.level] ?: floorInName.find(name)?.run { groupValues[1].toInt() }

/** The names of the main stages, in the order in which they are shown. */
public val mainStageNames: List<String> = listOf("access", "distribute", "fork", "inspect", "modify")

/** Whether this is one of the five main stages, whatever takes place in it. */
public val Room.isMainStage: Boolean
    get() = name in mainStageNames

/** A position on the venue map, in the coordinates of the indoor navigation. */
public data class MapPoint(val level: Int, val x: Double, val y: Double)
