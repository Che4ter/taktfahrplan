package app.taktfahrplan

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.hubEventSlug
import app.taktfahrplan.navigation.TopLevelDestination

private const val ACTION_OPEN_EVENT = "app.taktfahrplan.OPEN_EVENT"
private const val ACTION_OPEN_PLAN = "app.taktfahrplan.OPEN_PLAN"
private const val ACTION_OPEN_NOW = "app.taktfahrplan.OPEN_NOW"
private const val ACTION_OPEN_SCHEDULE = "app.taktfahrplan.OPEN_SCHEDULE"
private const val EXTRA_SESSION_ID = "session_id"

/** Far longer than any ID of the schedule. What is opened becomes part of the saved state, which must stay small. */
private const val MAX_ID_LENGTH = 200

/** Opens the app with the event of [id], for a notification or the widget. */
internal fun eventIntent(context: Context, id: SessionId): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_EVENT)
        .putExtra(EXTRA_SESSION_ID, id.value)

private const val LINK_SCHEME = "taktfahrplan"
private val linkedEvent = Regex("[a-zA-Z0-9-]{1,100}")
private val linkedHubEvent = Regex("[a-zA-Z0-9_-]{1,200}")

/** Longer than any name of a room or on the map. */
private const val MAX_PLACE_LENGTH = 100

/** The event that this intent opens, or `null` if it opens none. Any app can send one with any content. */
internal fun Intent.eventToOpen(): SessionId? {
    linkTo("event")?.let { id -> return id.takeIf(linkedEvent::matches)?.let(::SessionId) }
    if (action != ACTION_OPEN_EVENT) return null
    val id = try {
        getStringExtra(EXTRA_SESSION_ID)
    } catch (_: RuntimeException) {
        // What a value that cannot be read throws depends on its type.
        null
    }
    return id?.takeIf { it.isNotBlank() && it.length <= MAX_ID_LENGTH }?.let(::SessionId)
}

/** The event in the hub that this link leads to, by the last part of its address, or `null` if it is no such link. */
internal fun Intent.hubEventToOpen(): String? =
    dataString?.takeIf { action == Intent.ACTION_VIEW }?.let(::hubEventSlug)?.takeIf(linkedHubEvent::matches)

/** The name of a place, or what c3nav calls it, whose events this intent opens. Any website can send one with any text. */
internal fun Intent.placeToOpen(): String? = linkTo("room")?.trim()
    ?.takeIf { place -> place.isNotEmpty() && place.length <= MAX_PLACE_LENGTH && place.none(Char::isISOControl) }

/** The one part behind [host] in a link of this app, as another app wrote it. */
private fun Intent.linkTo(host: String): String? {
    val link = data?.takeIf { action == Intent.ACTION_VIEW && it.scheme == LINK_SCHEME && it.host == host }
    return link?.pathSegments?.singleOrNull()
}

/** Opens the app with the plan, for a notification about it or the widget. */
internal fun planIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_PLAN)

/** Opens the app with one of its other destinations, for the widget. */
internal fun nowIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_NOW)

internal fun scheduleIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_SCHEDULE)

/** The destination that this intent opens, or `null` if it opens none. */
internal fun Intent.destinationToOpen(): TopLevelDestination? = when (action) {
    ACTION_OPEN_NOW -> TopLevelDestination.Now
    ACTION_OPEN_SCHEDULE -> TopLevelDestination.Schedule
    ACTION_OPEN_PLAN -> TopLevelDestination.Plan
    else -> null
}

/** Holds the event to open until the navigation has opened it, like [ShareInbox]. */
internal class EventInbox : ViewModel() {
    var event: SessionId? by mutableStateOf(null)
        private set

    /** What is to be opened instead. */
    var destination: TopLevelDestination? by mutableStateOf(null)
        private set

    /** Whose events are to be shown instead, see [placeToOpen]. */
    var place: String? by mutableStateOf(null)
        private set

    /** Which event is to be opened instead, see [hubEventToOpen]. */
    var hubEvent: String? by mutableStateOf(null)
        private set

    fun receiveHubEvent(slug: String) {
        hubEvent = slug
    }

    fun receive(id: SessionId) {
        event = id
    }

    fun receivePlace(name: String) {
        place = name
    }

    fun receive(destination: TopLevelDestination) {
        this.destination = destination
    }

    fun onOpened() {
        event = null
        destination = null
        place = null
        hubEvent = null
    }
}
