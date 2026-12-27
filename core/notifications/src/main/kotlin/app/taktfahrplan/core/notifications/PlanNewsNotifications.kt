package app.taktfahrplan.core.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.core.app.NotificationCompat
import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.RecordingNews
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The kinds of news. Each has one notification, whose place the next one of its kind takes. */
private enum class News(
    val tag: String,
    val channel: String,
    @DrawableRes val icon: Int,
    @PluralsRes val title: Int,
) {
    Changes("changes", CHANGES_CHANNEL, R.drawable.ic_notification_schedule, R.plurals.changes_title),

    /** Has one notification for each session, which takes the place of its reminder and is as loud. */
    Cancelled("cancelled", REMINDER_CHANNEL, R.drawable.ic_notification_schedule, R.plurals.changes_title),
    Recordings("recordings", RECORDINGS_CHANNEL, R.drawable.ic_notification_play, R.plurals.recordings_title),
}

/**
 * Tells the visitor what has changed about their plan, and which recordings of it are out. It does so quietly, unless a
 * session is cancelled that they were just reminded of.
 */
public class PlanNewsNotifications internal constructor(
    private val context: Context,
    private val planNews: PlanNewsRepository,
    private val recordingNews: RecordingNews,
    private val mediaRepository: MediaRepository,
    private val reminders: LeaveReminders,
    private val openPlan: () -> Intent,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val oneAtATime = Mutex()

    /**
     * Shows what the visitor was not told about yet. When it returns, all of it is shown.
     *
     * What they do not allow does not count as told, and is shown once they do. A session with a reminder is left out
     * unless it is cancelled or has a new title, because the reminder already says when and where it starts now. So the
     * reminders have to be up to date before.
     */
    public suspend fun announce(): Unit = oneAtATime.withLock {
        tell { planNews.tellNew { changes -> showChanges(changes.map { it.toLine(context) }) } }
        announceRecordings()
    }

    private suspend fun announceRecordings() {
        if (!manager.canShow(News.Recordings.channel)) return
        tell { recordingNews.tellNew { out -> showRecordings(out.map { NewsLine(it.id, it.title) }) } }
    }

    /** Returns the sessions whose change the visitor can see now. */
    private suspend fun showChanges(lines: List<NewsLine>): Set<SessionId> {
        val cancelled = lines.filter { it.isCancelled }.mapTo(HashSet()) { it.id }
        val reminded = if (manager.canShow(News.Cancelled.channel)) reminders.takeCancelled(cancelled) else emptySet()
        val onTheirOwn = active(News.Cancelled).flatMap { it.notification.newsLines() }.mapTo(HashSet()) { it.id }
        val (loud, quiet) = lines.partition { it.id in reminded }
        loud.forEach { show(News.Cancelled, listOf(it), it.id.value.hashCode()) }
        // The reminder would be gone without a word, so this comes also if the visitor wants no news about changes.
        if (!manager.canShow(News.Changes.channel)) return reminded

        reminders.withShown { onScreen ->
            show(News.Changes, quiet.filter { if (it.isCancelled) it.id !in onTheirOwn else it.isRenamed || it.id !in onScreen })
        }
        return lines.mapTo(HashSet()) { it.id }
    }

    private fun showRecordings(lines: List<NewsLine>) {
        // What the visitor has not looked at since the last time stays in the list.
        val unread = active(News.Recordings).flatMap { it.notification.newsLines() }
        show(News.Recordings, (unread + lines).distinctBy { it.id })
    }

    /** Takes the sessions that now have a reminder out of the changes on screen. */
    internal fun onReminded(ids: Set<SessionId>) = keepChanges { it.isMoreThanAReminder || it.id !in ids }

    /** Announces everything that is new in this process, and takes back what the visitor has read in the app. */
    internal fun start(scope: CoroutineScope) {
        scope.launch {
            planNews.changes.collect { changes ->
                val ids = changes.mapTo(HashSet()) { it.id }
                keepChanges { it.id in ids }
                keepCancelled(changes.filter { it.change is PlanChange.Cancelled }.mapTo(HashSet()) { it.id })
                if (ids.isNotEmpty()) {
                    // The reminders first, because they decide which changes are left to tell.
                    reminders.reschedule()
                    announce()
                }
            }
        }
        scope.launch {
            mediaRepository.media.map { it.recordings.keys }.distinctUntilChanged()
                .collect { oneAtATime.withLock { announceRecordings() } }
        }
    }

    private suspend fun tell(tellNew: suspend () -> Unit) {
        try {
            tellNew()
        } catch (_: StorageException) {
            // They still count as new, so the next time shows them, at worst once more.
        }
    }

    /** Leaves only the lines that [isNews] in the notification about changes, if there is one. */
    private fun keepChanges(isNews: (NewsLine) -> Boolean) {
        val shown = active(News.Changes).flatMap { it.notification.newsLines() }
        val kept = shown.filter(isNews)
        if (kept.size < shown.size) show(News.Changes, kept)
    }

    /** Removes the notifications about cancelled sessions that are not among these [ids]. */
    private fun keepCancelled(ids: Set<SessionId>) = active(News.Cancelled)
        .filter { shown -> shown.notification.newsLines().none { it.id in ids } }
        .forEach { manager.cancel(it.tag, it.id) }

    private fun active(news: News): List<StatusBarNotification> = manager.activeNotifications.filter { it.tag == news.tag }

    private fun show(news: News, lines: List<NewsLine>, code: Int = 0) =
        if (lines.isEmpty()) manager.cancel(news.tag, code) else manager.notify(news.tag, code, build(news, lines))

    private fun build(news: News, lines: List<NewsLine>): Notification {
        val count = context.resources.getQuantityString(news.title, lines.size, lines.size)
        val what = lines.singleOrNull()?.what
        val style = if (what != null) {
            NotificationCompat.BigTextStyle().bigText(what)
        } else {
            NotificationCompat.InboxStyle().also { style -> lines.forEach { style.addLine(it.text) } }
        }
        return NotificationCompat.Builder(context, news.channel)
            .setSmallIcon(news.icon)
            .setContentTitle(if (what != null) lines.single().title else count)
            .setContentText(what ?: lines.joinToString(" · ") { it.title })
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addExtras(lines.toBundle())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            // Anyone may read on a locked screen that there is something, but not what.
            .setPublicVersion(
                NotificationCompat.Builder(context, news.channel).setSmallIcon(news.icon).setContentTitle(count).build(),
            )
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    openPlan(),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
    }
}
