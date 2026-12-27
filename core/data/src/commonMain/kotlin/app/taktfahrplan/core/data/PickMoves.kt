package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.PickEntity
import app.taktfahrplan.core.data.db.ScheduleRows
import app.taktfahrplan.core.model.SessionId

/** Which sessions took over the picks of others, always from the old to the new ID. */
internal class PickMoves(
    /** For everything about a session, also if its pick made no difference. */
    val all: Map<String, String> = emptyMap(),
    /** To sessions that the visitor had not picked. */
    val enteredAgain: Map<String, String> = emptyMap(),
    /** To sessions that they had picked too, but not more firmly. So they go by the old one. */
    val joined: Map<String, String> = emptyMap(),
)

/**
 * What has become of the picks [before] when the [successors] took over, which left them as they are [after]. A move that
 * an earlier update has made without storing its schedule counts too: then [old] knows only the previous session.
 */
internal fun PickMoves(
    before: List<PickEntity>,
    after: List<PickEntity>,
    successors: Map<SessionId, SessionId>,
    old: ScheduleRows,
): PickMoves {
    val states = before.associate { it.id to it.state }
    val moved = successors.values.mapTo(HashSet()) { it.value }
    val (twins, others) = after.filter { it.id in moved && it.previousId != null }.partition { it.id in states }
    val rows = old.sessions.associateBy { it.id }
    val waiting = after.filter { it.id !in moved && it.id !in rows && rows[it.previousId]?.cancelled == false }
    val enteredAgain = (others + waiting).byPreviousId()
    return PickMoves(
        all = successors.entries.associate { (old, new) -> old.value to new.value } + enteredAgain,
        enteredAgain = enteredAgain,
        joined = twins.filter { twin -> states[twin.previousId]?.let { it <= states.getValue(twin.id) } == true }.byPreviousId(),
    )
}

private fun List<PickEntity>.byPreviousId(): Map<String, String> = associate { checkNotNull(it.previousId) to it.id }
