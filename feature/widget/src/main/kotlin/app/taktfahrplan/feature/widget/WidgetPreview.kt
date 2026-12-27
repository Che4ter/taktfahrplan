package app.taktfahrplan.feature.widget

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Hands the preview for the list of widgets over to the system, once for each version and language of the app. The system
 * takes only a few of them an hour. Before Android 15 the list shows a picture instead.
 */
internal suspend fun publishPreview(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val version = context.packageManager.getPackageInfo(context.packageName, PackageInfoFlags.of(0)).longVersionCode
    val key = "$version ${context.resources.configuration.locales.toLanguageTags()}"
    // Not in the backup, because the system of another phone does not have the preview.
    val published = context.noBackupFilesDir.resolve("widget_preview")
    withContext(Dispatchers.IO) {
        try {
            if (published.exists() && published.readText() == key) return@withContext
            val result = GlanceAppWidgetManager(context).setWidgetPreviews(NextUpWidgetReceiver::class)
            if (result == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) published.writeText(key)
        } catch (_: IOException) {
            // The next start tries again.
        }
    }
}

/** A made-up afternoon. */
internal fun sampleContent(context: Context): WidgetContent {
    val configuration = context.resources.configuration
    val next = context.sampleEvent(R.string.widget_sample_1, 14.hours + 20.minutes, 40.minutes, sampleFork)
    val rows = listOf(
        next,
        context.sampleEvent(R.string.widget_sample_2, 15.hours, 45.minutes, sampleAccess),
        context.sampleEvent(R.string.widget_sample_3, 18.hours, 60.minutes, room = null),
    )
    return WidgetContent(
        state = NextUpWidgetState.Next(
            event = next,
            lead = Lead.LeaveAt(next.start - 9.minutes, isEstimate = false),
            today = rows.map { WidgetRow.Event(it, isNext = it == next) },
        ),
        appearance = Appearance.System,
        locales = configuration.locales,
        fontScale = configuration.fontScale,
    )
}

private val sampleFork = Room(RoomId("fork"), "fork", Hall.B7, point = null)
private val sampleAccess = Room(RoomId("access"), "access", Hall.A4, point = null)

/** The day of the congress begins at six. */
private fun Context.sampleEvent(title: Int, time: Duration, length: Duration, room: Room?): WidgetEvent {
    val start = CongressDay.Day1.start + time - 6.hours
    return WidgetEvent(room?.let { SessionId(it.name) }, getString(title), start, start + length, room, locationText = null)
}
