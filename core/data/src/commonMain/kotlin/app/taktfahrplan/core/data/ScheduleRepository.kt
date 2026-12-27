package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.model.SyncState
import kotlinx.coroutines.flow.Flow

/**
 * The schedule as last loaded. The server decides what is in it, reading works without a network.
 *
 * The flows never fail: while the device cannot read the schedule they stay as they were, or are empty at the start.
 */
public interface ScheduleRepository {
    /**
     * All sessions of the schedule, and the planned ones that are no longer in it.
     *
     * Those are cancelled and have the last known data. Without any schedule on the device, planned sessions are listed
     * with what the plan remembers and are not cancelled.
     */
    public val sessions: Flow<List<Session>>

    /** The rooms of the schedule. */
    public val rooms: Flow<Map<RoomId, Room>>

    /** How current the schedule is. The first success shows up only once [sessions] has its schedule. */
    public val syncState: Flow<SyncState>

    /**
     * The sessions that joined the schedule on this device within the last 24 hours and that the visitor has not opened
     * yet. The first schedule on a device has nothing new.
     */
    public val newSessions: Flow<Set<SessionId>>

    /** The session with this [id] out of [sessions], or `null` while there is none. */
    public fun session(id: SessionId): Flow<Session?>

    /** Takes the session with this [id] out of [newSessions]. If the device cannot store that, it stays there. */
    public suspend fun markOpened(id: SessionId)

    /**
     * The session with this [id] as those who read [sessions] see it right now, without waiting for anything.
     * It is `null` while nobody reads them, so it only bridges the moment until [session] has it.
     */
    public fun knownSession(id: SessionId): SessionWithRoom?

    /**
     * Loads the current schedule. When it returns, [sessions] and [rooms] show the result.
     *
     * Without a network, with a broken schedule or a full device the last one stays, and the result says why. Only one
     * update runs at a time: a call during another one waits for it and returns its result.
     */
    public suspend fun sync(): SyncResult
}

/** A [session] with the [room] it is in, if that is known. */
public data class SessionWithRoom(val session: Session, val room: Room?)
