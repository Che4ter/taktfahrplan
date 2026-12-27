package app.taktfahrplan.core.model

import kotlin.time.Duration
import kotlin.time.Instant

/** The way to a place, for whatever can show it. */
public data class Way(
    /** The place in the words of the indoor navigation, see [Room.mapTarget]. */
    val target: String,
    /** When the visitor wants to be there. */
    val start: Instant,
) {
    /**
     * Opens the way in Congress Navi, from the target [from] if that is not left to the other app, and without stairs if it
     * has to be [stepFree].
     */
    public fun naviLink(from: String? = null, stepFree: Boolean = false): String {
        val parameters = listOfNotNull(
            from?.let { "from=$it" },
            "free=1".takeIf { stepFree },
            "start=${start.epochSeconds}",
        )
        return "congressnavi://to/$target?${parameters.joinToString("&")}"
    }

    /** Shows the place, but no way, in a browser. */
    public val webLink: String
        get() = "https://40c3.c3nav.de/l/$target/"
}

/**
 * The way to what is next, which takes place in [room], or `null` if nobody needs one or knows where to. Only those who are
 * surely there already need none.
 */
public fun NextUp.wayTo(room: Room?): Way? = item.wayTo(room).takeUnless { walk == Duration.ZERO && !isWalkEstimate }

internal fun PlanItem.wayTo(room: Room?): Way? = when (this) {
    is PlanItem.Picked -> session.wayTo(room)
    is PlanItem.Own -> room?.mapTarget?.let { Way(it, start) }
}

/** The way to this session, which takes place in [room], or `null` if nobody needs one or knows where to. */
public fun Session.wayTo(room: Room?): Way? {
    if (cancelled) return null
    val target = if (roomId == null) mapSlug else room?.mapTarget
    return target?.let { Way(it, start) }
}
