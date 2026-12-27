package app.taktfahrplan.core.notifications

import android.app.Notification
import android.content.Context
import android.os.Bundle
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private const val IDS = "app.taktfahrplan.news.ids"
private const val TITLES = "app.taktfahrplan.news.titles"
private const val WHATS = "app.taktfahrplan.news.whats"
private const val CANCELLED = "app.taktfahrplan.news.cancelled"
private const val RENAMED = "app.taktfahrplan.news.renamed"

private val berlin = ZoneId.of("Europe/Berlin")
private val clockTime = DateTimeFormatter.ofPattern("HH:mm").withZone(berlin)

/** What a notification says about one session. */
internal data class NewsLine(
    val id: SessionId,
    val title: String,
    /** What has changed, or `null` if the heading says it for all of them. */
    val what: String? = null,
    val isCancelled: Boolean = false,
    /** Whether [what] has a new title for the session, and [title] is the old one. */
    val isRenamed: Boolean = false,
) {
    /** A reminder says where and when the session starts now. It cannot say that it is off, or what it was called. */
    val isMoreThanAReminder: Boolean
        get() = isCancelled || isRenamed

    /** The change first, because the end of a long title is cut off. */
    val text: String
        get() = listOfNotNull(what, title).joinToString(" · ")

    /** A new title alone is no news. */
    fun saysTheSameAs(other: NewsLine): Boolean = id == other.id && what == other.what
}

/** Under the title that the visitor knows. */
internal fun UnseenChange.toLine(context: Context): NewsLine {
    val newTitle = change.title.takeIf { oldTitle != null }?.let { context.getString(R.string.changes_renamed, it) }
    val what = listOfNotNull(context.newsText(this), newTitle).joinToString(" · ").ifEmpty { null }
    return NewsLine(id, oldTitle ?: change.title, what, isCancelled = change is PlanChange.Cancelled, isRenamed = newTitle != null)
}

private fun Context.newsText(unseen: UnseenChange): String? = when (val change = unseen.change) {
    is PlanChange.Cancelled -> getString(R.string.changes_cancelled)
    is PlanChange.Reinstated -> joined(getString(R.string.changes_reinstated), timeText(change.start), unseen.place)
    is PlanChange.Moved -> {
        val time = timeText(change.newStart)
        val isOnlyEnd = change.newStart == change.oldStart
        val day = if (change.oldStart.berlinDate() == change.newStart.berlinDate()) null else weekday(change.newStart)
        when {
            unseen.isTakenBack -> joined(
                when {
                    isOnlyEnd -> getString(R.string.changes_end_back, timeText(change.newEnd))
                    day == null -> getString(R.string.changes_moved_back, time)
                    else -> getString(R.string.changes_moved_back_day, day, time)
                },
                unseen.place.takeIf { change.place != null },
            )
            isOnlyEnd ->
                getString(R.string.changes_moved, joined(getString(R.string.changes_range, time, timeText(change.newEnd)), unseen.place))
            else -> getString(R.string.changes_moved, joined(listOfNotNull(day, time).joinToString(" "), unseen.place))
        }
    }
    is PlanChange.RoomChanged -> {
        val place = unseen.place
        when {
            unseen.isTakenBack -> joined(getString(R.string.changes_place_back), place)
            place == null -> getString(R.string.changes_place)
            else -> getString(R.string.changes_place_now, place)
        }
    }
    // The new title comes with every kind of change, and only the app says that a session was entered again.
    is PlanChange.Renamed, is PlanChange.EnteredAgain -> null
}

private fun joined(vararg parts: String?): String = parts.filterNotNull().joinToString()

private fun timeText(instant: Instant): String = clockTime.format(instant.toJavaInstant())

internal fun Context.weekday(instant: Instant): String =
    DateTimeFormatter.ofPattern("ccc", resources.configuration.locales[0]).withZone(berlin).format(instant.toJavaInstant())

internal fun Instant.berlinDate() = toJavaInstant().atZone(berlin).toLocalDate()

/** For the extras of a notification, so that it can change also after a restart of the app. */
internal fun List<NewsLine>.toBundle(): Bundle = Bundle().also { bundle ->
    bundle.putStringArray(IDS, map { it.id.value }.toTypedArray())
    bundle.putStringArray(TITLES, map { it.title }.toTypedArray())
    bundle.putStringArray(WHATS, map { it.what }.toTypedArray())
    bundle.putBooleanArray(CANCELLED, map { it.isCancelled }.toBooleanArray())
    bundle.putBooleanArray(RENAMED, map { it.isRenamed }.toBooleanArray())
}

/** What [toBundle] has put into this notification. */
internal fun Notification.newsLines(): List<NewsLine> {
    val titles = extras.getStringArray(TITLES).orEmpty()
    val whats = extras.getStringArray(WHATS).orEmpty()
    val cancelled = extras.getBooleanArray(CANCELLED) ?: BooleanArray(0)
    val renamed = extras.getBooleanArray(RENAMED) ?: BooleanArray(0)
    return extras.getStringArray(IDS).orEmpty().mapIndexed { index, id ->
        NewsLine(
            id = SessionId(id),
            title = titles[index],
            what = whats.getOrNull(index),
            isCancelled = cancelled.getOrElse(index) { false },
            isRenamed = renamed.getOrElse(index) { false },
        )
    }
}
