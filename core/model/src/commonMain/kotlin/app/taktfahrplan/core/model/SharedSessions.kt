package app.taktfahrplan.core.model

/** How many sessions of one shared text are used. The rest is counted, see [SharedSessions.omitted]. */
internal const val MAX_SHARED_SESSIONS: Int = 500

/** In characters of all sessions together. They go into the saved state of a screen, and the system limits its size. */
private const val MAX_SHARED_LENGTH = 100_000

private const val MAX_TITLE_LENGTH = 200
private const val MAX_IDENTIFIER_LENGTH = 200
private const val DIVIDER = "---"

private val hubEvent = Regex("""https?://events\.ccc\.de/congress/2026/hub/(?:[a-z]{2}/)?event/([^/?#\s]+)/?(?:[?#]\S*)?""")

/** A session as another app names it. At least one value is there, and none is blank. */
public data class SharedSession(
    /** The last part of its address in the hub, see [hubEventSlug]. */
    val slug: String?,
    val id: SessionId?,
    val title: String?,
)

/** The sessions that another app shared, in its order and without duplicates. */
public data class SharedSessions(
    val sessions: List<SharedSession>,
    /** How many there were beyond [MAX_SHARED_SESSIONS], or beyond what fits into the saved state. */
    val omitted: Int = 0,
) {
    public companion object {
        public val None: SharedSessions = SharedSessions(emptyList())

        /** For a text so long that nobody looked for sessions in it. */
        public val TooLong: SharedSessions = SharedSessions(emptyList(), omitted = 1)

        /** Cleans up what an app shared: short enough to be saved, without empty entries and duplicates. */
        public fun of(sessions: List<SharedSession>): SharedSessions {
            val usable = sessions.mapNotNull { it.cleaned() }.distinctBy { it.identity() }
            var left = MAX_SHARED_LENGTH
            val kept = usable.take(MAX_SHARED_SESSIONS).takeWhile { session ->
                left -= session.length
                left >= 0
            }
            return SharedSessions(kept, omitted = usable.size - kept.size)
        }
    }
}

/** The value that says which session this is. */
private fun SharedSession.identity() = when {
    slug != null -> SharedSession(slug, id = null, title = null)
    id != null -> SharedSession(slug = null, id, title = null)
    else -> this
}

private val SharedSession.length: Int
    get() = listOfNotNull(slug, id?.value, title).sumOf { it.length }

private fun SharedSession.cleaned(): SharedSession? {
    fun String.isIdentifier() = isNotBlank() && length <= MAX_IDENTIFIER_LENGTH
    val cleaned = SharedSession(
        slug = slug?.takeIf { it.isIdentifier() },
        id = id?.takeIf { it.value.isIdentifier() },
        title = title?.trim()?.take(MAX_TITLE_LENGTH)?.ifEmpty { null },
    )
    return cleaned.takeIf { it.slug != null || it.id != null || it.title != null }
}

/** The part that names the event if [url] is the address of one in the hub of this congress, else `null`. */
public fun hubEventSlug(url: String): String? = hubEvent.matchEntire(url)?.groupValues?.get(1)

/** The address of the event that [hubEventSlug] gives [slug] for. */
public fun hubEventUrl(slug: String): String = "https://events.ccc.de/congress/2026/hub/event/$slug/"

/**
 * Reads the text that the Fahrplan app shares: a block for each session with the title in the first line and the address
 * in a line of its own, and `---` between the blocks. A block without an address is known by its title only. A text
 * without the address of any session is not from there and gives nothing.
 */
public fun parseSharedText(text: String): SharedSessions {
    val sessions = blocksOf(text).flatMap { lines ->
        val title = lines.first().takeIf { hubEventSlug(it) == null }
        val slugs = lines.mapNotNull(::hubEventSlug)
        when (slugs.size) {
            0 -> listOf(SharedSession(slug = null, id = null, title))
            1 -> listOf(SharedSession(slugs.single(), id = null, title))
            // A mere list of addresses, whose first line names none of them.
            else -> slugs.map { SharedSession(it, id = null, title = null) }
        }
    }
    return if (sessions.any { it.slug != null }) SharedSessions.of(sessions) else SharedSessions.None
}

/** The lines of each block without the blank ones. */
private fun blocksOf(text: String): List<List<String>> {
    val blocks = mutableListOf(mutableListOf<String>())
    text.lineSequence().map { it.trim() }.forEach { line ->
        when {
            line == DIVIDER -> blocks += mutableListOf<String>()
            line.isNotEmpty() -> blocks.last() += line
        }
    }
    return blocks.filter { it.isNotEmpty() }
}

/** What became of [SharedSessions] in the schedule. */
public data class SharedMatches(
    /** Without duplicates. */
    val found: List<Session>,
    val missing: List<SharedSession>,
)

/** Looks for each of these in [sessions], by its address first and then by its ID. */
public fun SharedSessions.matchedWith(sessions: List<Session>): SharedMatches {
    val bySlug = sessions.mapNotNull { session -> hubEventSlug(session.hubUrl)?.let { it to session } }.toMap()
    val byId = sessions.associateBy { it.id }
    val matches = this.sessions.map { it to (bySlug[it.slug] ?: byId[it.id]) }
    return SharedMatches(
        found = matches.mapNotNull { it.second }.distinctBy { it.id },
        missing = matches.filter { it.second == null }.map { it.first },
    )
}
