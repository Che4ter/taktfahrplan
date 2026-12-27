package app.taktfahrplan.core.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.taktfahrplan.core.model.SessionId
import kotlin.time.Instant

/** What [ReminderReceiver] is asked to do. */
internal enum class ReminderAction {
    /** Show the reminder in the extras. */
    Remind,

    /** Look at the plan and the schedule again. */
    Update,

    /** Try once more what did not work after a restart. */
    Retry,
    Skip,
    Dismissed,
}

private const val ID = "id"
private const val TITLE = "title"
private const val PLACE = "place"
private const val START = "start"
private const val LEAVE_AT = "leave_at"
private const val IS_ESTIMATE = "is_estimate"
private const val WAY = "way"

internal fun Reminder.toBundle(): Bundle = Bundle().apply {
    putString(ID, sessionId.value)
    putString(TITLE, title)
    putString(PLACE, place)
    putLong(START, start.toEpochMilliseconds())
    leaveAt?.let { putLong(LEAVE_AT, it.toEpochMilliseconds()) }
    putBoolean(IS_ESTIMATE, isEstimate)
    putString(WAY, wayTarget)
}

internal fun Bundle.toReminder(): Reminder? {
    val id = getString(ID) ?: return null
    val title = getString(TITLE) ?: return null
    if (!containsKey(START)) return null
    return Reminder(
        sessionId = SessionId(id),
        title = title,
        place = getString(PLACE),
        start = Instant.fromEpochMilliseconds(getLong(START)),
        leaveAt = if (containsKey(LEAVE_AT)) Instant.fromEpochMilliseconds(getLong(LEAVE_AT)) else null,
        isEstimate = getBoolean(IS_ESTIMATE),
        wayTarget = getString(WAY),
    )
}

/**
 * A broadcast that only this app can send and nobody can change.
 *
 * @param code tells intents with the same [action] apart, because the system does not look at the extras
 */
internal fun Context.reminderIntent(action: ReminderAction, code: Int, reminder: Reminder? = null): PendingIntent {
    val intent = reminderBroadcast(action)
    reminder?.let { intent.putExtras(it.toBundle()) }
    return PendingIntent.getBroadcast(this, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

/** The one from [reminderIntent], if there is any. */
internal fun Context.existingReminderIntent(action: ReminderAction, code: Int): PendingIntent? =
    PendingIntent.getBroadcast(
        this,
        code,
        reminderBroadcast(action),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )

private fun Context.reminderBroadcast(action: ReminderAction): Intent =
    Intent(this, ReminderReceiver::class.java)
        .setAction(action.name)
        // Otherwise it can wait behind the broadcasts of other apps.
        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
