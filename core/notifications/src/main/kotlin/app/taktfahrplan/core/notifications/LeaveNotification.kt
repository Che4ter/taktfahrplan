package app.taktfahrplan.core.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.Metric
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.Way
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import app.taktfahrplan.core.ui.R as UiR

private const val REMINDER = "app.taktfahrplan.reminder"

private val clockTime = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Berlin"))

/**
 * Shows reminders as Live Updates where the system and the visitor allow it, and as usual notifications elsewhere.
 *
 * @param canPromote whether the visitor allows Live Updates of this app
 * @param openEvent the way to the screen of a session
 * @param showWay an activity that shows a way
 */
internal class SystemReminderNotifications(
    private val context: Context,
    private val canPromote: () -> Boolean,
    private val openEvent: (SessionId) -> Intent,
    private val showWay: (Way) -> Intent,
) : ReminderNotifications {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createChannels(context)
    }

    override fun shown(): List<Reminder> =
        manager.activeNotifications.mapNotNull { it.notification.extras.getBundle(REMINDER)?.toReminder() }

    override fun show(reminder: Reminder, now: Instant, alert: Boolean, skipFailed: Boolean, scheduleFrom: Instant?): Boolean {
        if (!manager.areNotificationsEnabled() || !manager.isReminderChannelOn) return false
        manager.notify(reminder.code, build(reminder, now, alert, skipFailed, scheduleFrom))
        return true
    }

    override fun cancel(id: SessionId) = manager.cancel(id.code)

    private fun build(
        reminder: Reminder,
        now: Instant,
        alert: Boolean,
        skipFailed: Boolean,
        scheduleFrom: Instant?,
    ): Notification {
        val phase = reminder.phaseAt(now)
        val target = reminder.leaveAt.takeIf { phase == Phase.LeaveLater } ?: reminder.start
        val note = if (skipFailed) context.getString(R.string.reminder_skip_failed) else null
        val age = scheduleFrom?.let { ageText(it, now) }
        val builder = NotificationCompat.Builder(context, REMINDER_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_walk)
            .setContentTitle(reminder.title)
            .setContentText(joined(note, reminder.text(phase), age))
            .setWhen(target.toEpochMilliseconds())
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(!alert)
            // Also without the app the system takes it back at the start.
            .setTimeoutAfter((reminder.start - now).inWholeMilliseconds)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(reminder, phase, target))
            .setContentIntent(activity(reminder.code, openEvent(reminder.sessionId)))
            .setDeleteIntent(context.reminderIntent(ReminderAction.Dismissed, reminder.code, reminder))
        reminder.way?.let { builder.addAction(0, context.getString(UiR.string.way_show), activity(reminder.code, showWay(it))) }
        builder.addAction(skip(reminder))
        builder.extras.putBundle(REMINDER, reminder.toBundle())
        if (Build.VERSION.SDK_INT >= 36 && canPromote()) builder.promote(reminder, phase, target, note, age)
        return builder.build()
    }

    /** What anyone may read on a locked screen, if the visitor hides private content there. */
    private fun publicVersion(reminder: Reminder, phase: Phase, target: Instant): Notification {
        val text = when (phase) {
            Phase.LeaveLater, Phase.StartsSoon -> reminder.headline(phase)
            Phase.LeaveNow -> context.getString(R.string.reminder_leave_now)
        }
        return NotificationCompat.Builder(context, REMINDER_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_walk)
            .setContentTitle(context.getString(R.string.reminder_public_title))
            .setContentText(text)
            .setWhen(target.toEpochMilliseconds())
            .setShowWhen(true)
            .build()
    }

    private fun NotificationCompat.Builder.promote(
        reminder: Reminder,
        phase: Phase,
        target: Instant,
        note: String?,
        age: String?,
    ) {
        setRequestPromotedOngoing(true)
        setOngoing(true)
        if (phase == Phase.LeaveNow) setShortCriticalText(context.getString(R.string.reminder_chip_leave_now))
        if (Build.VERSION.SDK_INT >= 37) {
            // This style has no room for the text.
            val leaveNow = if (phase == Phase.LeaveNow) context.getString(R.string.reminder_leave_now) else null
            joined(note, leaveNow, age).takeIf { it.isNotEmpty() }?.let(::setSubText)
            setStyle(metrics(reminder, phase, target))
        } else {
            setUsesChronometer(true)
            setChronometerCountDown(true)
        }
    }

    @RequiresApi(37)
    private fun metrics(reminder: Reminder, phase: Phase, target: Instant): NotificationCompat.MetricStyle {
        val label = if (phase == Phase.LeaveLater) R.string.reminder_metric_leave_in else R.string.reminder_metric_starts_in
        val countdown = Metric.TimeDifference.forTimer(target.toJavaInstant(), Metric.TimeDifference.FORMAT_ADAPTIVE)
        val style = NotificationCompat.MetricStyle().addMetric(Metric(countdown, context.getString(label)))
        reminder.place?.let {
            style.addMetric(Metric(Metric.FixedText(it), context.getString(R.string.reminder_metric_room)))
        }
        reminder.walkMinutes?.let {
            val unit = context.getString(R.string.reminder_metric_minutes)
            val minutes = if (reminder.isEstimate) {
                Metric.FixedText(context.getString(R.string.reminder_metric_about, it), unit)
            } else {
                Metric.FixedInt(it, unit)
            }
            style.addMetric(Metric(minutes, context.getString(R.string.reminder_metric_walk)))
        }
        return style
    }

    private fun ageText(scheduleFrom: Instant, now: Instant): String {
        val time = clockTime.format(scheduleFrom.toJavaInstant())
        val isToday = scheduleFrom.berlinDate() == now.berlinDate()
        return context.getString(R.string.reminder_schedule_from, if (isToday) time else "${context.weekday(scheduleFrom)} $time")
    }

    private fun Reminder.text(phase: Phase): String {
        val walk = walkMinutes?.takeIf { phase == Phase.LeaveLater }
            ?.let { context.getString(if (isEstimate) R.string.reminder_walk_about else R.string.reminder_walk, it) }
        return joined(headline(phase), place, walk)
    }

    private fun Reminder.headline(phase: Phase): String = when (phase) {
        Phase.LeaveLater -> context.getString(
            if (isEstimate) R.string.reminder_leave_at_about else R.string.reminder_leave_at,
            clockTime.format((leaveAt ?: start).toJavaInstant()),
        )
        Phase.LeaveNow -> context.getString(R.string.reminder_leave_now_starts_at, clockTime.format(start.toJavaInstant()))
        Phase.StartsSoon -> context.getString(R.string.reminder_starts_at, clockTime.format(start.toJavaInstant()))
    }

    private fun skip(reminder: Reminder): NotificationCompat.Action {
        val intent = context.reminderIntent(ReminderAction.Skip, reminder.code, reminder)
        return NotificationCompat.Action.Builder(0, context.getString(R.string.reminder_skip), intent)
            // Only the visitor may change the plan, also if the notification shows on a locked screen.
            .setAuthenticationRequired(true)
            .build()
    }

    /** Leads straight to the screen, because the system does not let a receiver open one. */
    private fun activity(code: Int, intent: Intent): PendingIntent = PendingIntent.getActivity(
        context,
        code,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

private fun joined(vararg parts: String?): String = parts.filterNotNull().joinToString(" · ")

private val SessionId.code: Int
    get() = value.hashCode()

private val Reminder.code: Int
    get() = sessionId.code

/** How long the way is, unless there is none or it is not known. */
private val Reminder.walkMinutes: Int?
    get() = leaveAt?.let { (start - it).inWholeMinutes.toInt() }?.takeIf { it > 0 }
