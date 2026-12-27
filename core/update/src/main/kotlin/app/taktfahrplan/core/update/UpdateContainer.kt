package app.taktfahrplan.core.update

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import android.net.ConnectivityManager
import android.os.Build
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/**
 * The updates of the app that [context] belongs to. There must be only one, and [scope] has to live as long as the
 * process.
 */
public fun AppUpdates(context: Context, scope: CoroutineScope, clock: Clock = Clock.System): AppUpdates {
    val app = context.applicationContext
    val io = Dispatchers.IO
    val installed = app.packageManager.getPackageInfo(app.packageName, PackageInfoFlags.of(0))
    val url = releasesUrl(BuildConfig.REPOSITORY)
    return GithubAppUpdates(
        releases = GithubReleases({ releaseClient(installed.versionName.orEmpty()) }, url, io),
        store = UpdateStore(
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                scope = scope + io,
            ) { app.filesDir.resolve("update.preferences_pb") },
        ),
        files = ApkFiles(app.cacheDir.resolve("update"), io),
        verify = ApkVerifier(app.packageManager, app.packageName, Build.VERSION.SDK_INT, io)::verify,
        installer = SessionApkInstaller(app, io),
        isMetered = { app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered },
        installedVersionCode = installed.longVersionCode,
        sdk = Build.VERSION.SDK_INT,
        scope = scope,
        clock = clock,
        downloadPage = url.toString(),
    )
}
