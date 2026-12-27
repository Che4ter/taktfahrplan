package app.taktfahrplan.core.model

import kotlin.time.Instant

/** How current the schedule is. */
public data class SyncState(val lastSuccess: Instant?, val running: Boolean, val error: SyncError?)

/** Why the schedule could not be updated. */
public enum class SyncError {
    /** There is no connection to the server, or it broke. */
    Offline,

    /** There is a connection, but nothing came for too long. */
    Slow,
    Server,
    Format,

    /** The device could not read or store the schedule, for example because it is full. */
    Storage,
}

/** The outcome of one schedule update. */
public sealed interface SyncResult {
    /** The schedule changed. */
    public data object Updated : SyncResult

    /** The schedule was already current. */
    public data object Unchanged : SyncResult

    /** The last schedule stays. */
    public data class Failed(val error: SyncError) : SyncResult
}
