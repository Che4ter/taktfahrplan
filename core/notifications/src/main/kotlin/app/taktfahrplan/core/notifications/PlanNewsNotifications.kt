package app.taktfahrplan.core.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.core.app.NotificationCompat
import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.RecordingNews
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val IDS = "app.taktfahrplan.news.ids"
private const val TITLES = "app.taktfahrplan.news.titles"

/** The kinds of news. Each has one notification, whose place the next one of its kind takes. */
private enum class News(
    val tag: String,
    val channel: String,
    @DrawableRes val icon: Int,
    @PluralsRes val title: Int,
) {
    Changes("changes", CHANGES_CHANNEL, R.drawable.ic_notification_schedule, R.plurals.changes_title),
    Recordings("recordings", RECORDINGS_CHANNEL, R.drawable.ic_notification_play, R.plurals.recordings_title),
}

/** Tells the visitor quietly what has changed about their plan, and which recordings of it are out. */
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
     * While they do not allow it, nothing counts as told. The news are then shown once they do. A session with a
     * reminder is left out, because that already says when and where it starts now. So the reminders have to be up to
     * date before.
     */
    public suspend fun announce(): Unit = oneAtATime.withLock {
        announce(News.Changes) { planNews.takeUnannounced().associate { it.id to it.change.title } }
        announceRecordings()
    }

    private suspend fun announceRecordings() =
        announce(News.Recordings) { recordingNews.takeUntold().associate { it.id to it.title } }

    /** Takes the sessions that now have a reminder out of the changes on screen. */
    internal fun onReminded(ids: Set<SessionId>) = keepChanges { it !in ids }

    /** Announces everything that is new in this process, and takes back what the visitor has read in the app. */
    internal fun start(scope: CoroutineScope) {
        scope.launch {
            planNews.changes.collect { changes ->
                val ids = changes.mapTo(HashSet()) { it.id }
                keepChanges { it in ids }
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

    private suspend fun announce(news: News, takeTitles: suspend () -> Map<SessionId, String>) {
        if (!manager.canShow(news.channel)) return
        val titles = try {
            takeTitles()
        } catch (_: StorageException) {
            // They still count as new, so the next time shows them.
            return
        }
        reminders.withShown { reminded -> show(news, titles - reminded) }
    }

    /** Leaves only the sessions that [isNews] in the notification about changes, if there is one. */
    private fun keepChanges(isNews: (SessionId) -> Boolean) {
        val shown = manager.activeNotifications.find { it.tag == News.Changes.tag }?.notification?.titles().orEmpty()
        val kept = shown.filterKeys(isNews)
        when {
            kept.size == shown.size -> Unit
            kept.isEmpty() -> manager.cancel(News.Changes.tag, 0)
            else -> show(News.Changes, kept)
        }
    }

    private fun show(news: News, titles: Map<SessionId, String>) {
        if (titles.isNotEmpty()) manager.notify(news.tag, 0, build(news, titles))
    }

    private fun build(news: News, titlesById: Map<SessionId, String>): Notification {
        val titles = titlesById.values
        val title = context.resources.getQuantityString(news.title, titles.size, titles.size)
        val content = Bundle()
        content.putStringArray(IDS, titlesById.keys.map { it.value }.toTypedArray())
        content.putStringArray(TITLES, titles.toTypedArray())
        return NotificationCompat.Builder(context, news.channel)
            .setSmallIcon(news.icon)
            .setContentTitle(title)
            .setContentText(titles.joinToString(" · "))
            .setStyle(NotificationCompat.InboxStyle().also { style -> titles.forEach(style::addLine) })
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addExtras(content)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            // Anyone may read on a locked screen that there is something, but not what.
            .setPublicVersion(
                NotificationCompat.Builder(context, news.channel).setSmallIcon(news.icon).setContentTitle(title).build(),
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

/** What [IDS] and [TITLES] hold, so that a notification can shrink also after a restart of the app. */
private fun Notification.titles(): Map<SessionId, String> {
    val ids = extras.getStringArray(IDS).orEmpty()
    return ids.map(::SessionId).zip(extras.getStringArray(TITLES).orEmpty()).toMap()
}
