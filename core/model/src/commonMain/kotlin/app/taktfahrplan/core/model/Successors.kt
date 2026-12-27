package app.taktfahrplan.core.model

/**
 * Which of the [added] sessions took the place of which of those that are [gone], because the host deleted a session and
 * entered it again. The schedule itself does not connect the two.
 *
 * They have the same title, apart from case and the spaces around it, and the same start. If that fits more than one
 * session on either side, nobody knows which one is meant, and none is in the result.
 */
public fun successorsOf(gone: List<Session>, added: List<Session>): Map<SessionId, SessionId> {
    if (gone.isEmpty()) return emptyMap()
    val candidates = added.groupBy { it.titleAndStart }
    return gone.groupBy { it.titleAndStart }.mapNotNull { (key, sessions) ->
        val old = sessions.singleOrNull() ?: return@mapNotNull null
        val new = candidates[key]?.singleOrNull() ?: return@mapNotNull null
        old.id to new.id
    }.toMap()
}

private val Session.titleAndStart
    get() = title.trim().lowercase() to start
