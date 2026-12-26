package app.taktfahrplan.core.model

/** How a position was determined. */
public enum class PositionSource { Manual, Wifi }

/** Where the visitor is. */
public data class Position(
    /** `null` if the place is not a known room. */
    val roomId: RoomId?,
    val source: PositionSource,
    /** Radius of uncertainty, or `null` if unknown. */
    val precisionMeters: Double?,
)

/** The outcome of trying to locate the visitor. */
public sealed interface LocateResult {
    /** A position was determined. */
    public data class Found(val position: Position) : LocateResult

    /** The location service does not know this place. */
    public data object NotFound : LocateResult

    /** The location service could not be asked. */
    public data object Unavailable : LocateResult

    /** The app may not access the location. */
    public data object PermissionMissing : LocateResult

    /** The app may only access the approximate location. */
    public data object ApproximateOnly : LocateResult

    /** Location is turned off on the device. */
    public data object LocationOff : LocateResult

    /** The visitor has turned locating off in the app. */
    public data object Disabled : LocateResult
}
