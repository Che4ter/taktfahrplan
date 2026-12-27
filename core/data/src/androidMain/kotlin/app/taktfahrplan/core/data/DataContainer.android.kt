package app.taktfahrplan.core.data

import android.content.Context
import android.content.pm.PackageInfo
import android.net.ConnectivityManager
import androidx.room3.Room
import app.taktfahrplan.core.data.db.PlanDatabase
import app.taktfahrplan.core.data.db.ScheduleDatabase
import app.taktfahrplan.core.data.db.buildPlanDatabase
import app.taktfahrplan.core.data.db.buildScheduleDatabase
import app.taktfahrplan.core.data.network.HttpMediaFeed
import app.taktfahrplan.core.data.network.ScheduleFeed
import app.taktfahrplan.core.data.network.feedClient
import app.taktfahrplan.core.data.network.recordingFeedUrl
import app.taktfahrplan.core.data.network.scheduleFeedUrl
import app.taktfahrplan.core.data.network.streamFeedUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus
import okio.Path.Companion.toOkioPath

/** The data layer of the app that [context] belongs to. [scope] has to live as long as the process, and [clock] is that of the screens. */
public fun DataContainer(context: Context, scope: CoroutineScope, clock: ScreenClock): DataContainer {
    val app = context.applicationContext
    // The HTTP client is slow to build, and the application starts on the main thread.
    val client by lazy { feedClient(app.packageInfo().versionName.orEmpty()) }
    val feed by lazy { ScheduleFeed(client, scheduleFeedUrl) }
    val connectivity = app.getSystemService(ConnectivityManager::class.java)
    return StoredDataContainer(
        scheduleDatabase = Room
            .databaseBuilder<ScheduleDatabase>(app, app.getDatabasePath(ScheduleDatabase.FILE_NAME).path)
            .buildScheduleDatabase(),
        planDatabase = Room
            .databaseBuilder<PlanDatabase>(app, app.getDatabasePath(PlanDatabase.FILE_NAME).path)
            .buildPlanDatabase(),
        settingsStore = preferencesStore(scope + Dispatchers.IO) {
            app.filesDir.resolve("settings.preferences_pb").toOkioPath()
        },
        positionStore = preferencesStore(scope + Dispatchers.IO) {
            app.filesDir.resolve("position.preferences_pb").toOkioPath()
        },
        seenStore = preferencesStore(scope + Dispatchers.IO) {
            app.filesDir.resolve("seen_sessions.preferences_pb").toOkioPath()
        },
        newsStore = preferencesStore(scope + Dispatchers.IO) {
            app.filesDir.resolve("news.preferences_pb").toOkioPath()
        },
        fetchSchedule = { etag -> feed.fetch(etag) },
        mediaFeed = HttpMediaFeed({ client }, streamFeedUrl, recordingFeedUrl),
        isMetered = connectivity::isActiveNetworkMetered,
        readNavi = { app.contentResolver.readNaviPosition() },
        scope = scope,
        clock = clock,
        appVersion = app.packageInfo().longVersionCode,
        bundledSchedule = ::readBundledSchedule,
    )
}

private fun Context.packageInfo(): PackageInfo = packageManager.getPackageInfo(packageName, 0)
