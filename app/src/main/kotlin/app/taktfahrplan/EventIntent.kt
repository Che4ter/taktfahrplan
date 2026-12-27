package app.taktfahrplan

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.taktfahrplan.core.model.SessionId

private const val ACTION_OPEN_EVENT = "app.taktfahrplan.OPEN_EVENT"
private const val ACTION_OPEN_PLAN = "app.taktfahrplan.OPEN_PLAN"
private const val EXTRA_SESSION_ID = "session_id"

/** Far longer than any ID of the schedule. What is opened becomes part of the saved state, which must stay small. */
private const val MAX_ID_LENGTH = 200

/** Opens the app with the event of [id], for a notification. */
internal fun eventIntent(context: Context, id: SessionId): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_EVENT)
        .putExtra(EXTRA_SESSION_ID, id.value)

/** The event that this intent opens, or `null` if it opens none. Any app can send one with any content. */
internal fun Intent.eventToOpen(): SessionId? {
    if (action != ACTION_OPEN_EVENT) return null
    val id = try {
        getStringExtra(EXTRA_SESSION_ID)
    } catch (_: RuntimeException) {
        // What a value that cannot be read throws depends on its type.
        null
    }
    return id?.takeIf { it.isNotBlank() && it.length <= MAX_ID_LENGTH }?.let(::SessionId)
}

/** Opens the app with the plan, for a notification about it. */
internal fun planIntent(context: Context): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_PLAN)

internal val Intent.opensPlan: Boolean
    get() = action == ACTION_OPEN_PLAN

/** Holds the event to open until the navigation has opened it, like [ShareInbox]. */
internal class EventInbox : ViewModel() {
    var event: SessionId? by mutableStateOf(null)
        private set

    /** Whether the plan is to be opened instead. */
    var opensPlan: Boolean by mutableStateOf(false)
        private set

    fun receive(id: SessionId) {
        event = id
    }

    fun receivePlan() {
        opensPlan = true
    }

    fun onOpened() {
        event = null
        opensPlan = false
    }
}
