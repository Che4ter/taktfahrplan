package app.taktfahrplan.core.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.content.pm.PackageManager
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.IOException

/** Hands an APK over to the system. */
internal interface ApkInstaller {
    /** Whether the visitor lets this app install other versions of itself. */
    val isAllowed: Boolean

    /**
     * Installs [apk] and returns why that failed, or `null` if it did not. [onConfirm] gets an intent if the visitor has
     * to agree. Usually Android ends the process before this returns `null`. Cancelling gives the installation up.
     */
    suspend fun install(apk: File, onConfirm: (Intent) -> Unit): UpdateFailure?

    /** Gives up installations that an earlier process did not get to hand over. */
    suspend fun abandonIncomplete()
}

/** Installs with a session of [PackageInstaller]. */
internal class SessionApkInstaller(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : ApkInstaller {
    private val installer: PackageInstaller
        get() = context.packageManager.packageInstaller

    override val isAllowed: Boolean
        get() = context.packageManager.canRequestPackageInstalls()

    override suspend fun install(apk: File, onConfirm: (Intent) -> Unit): UpdateFailure? = withContext(io) {
        var sessionId: Int? = null
        var isDone = false
        try {
            val id = installer.createSession(sessionParams(context.packageName, apk.length())).also { sessionId = it }
            val failure = installer.openSession(id).use { session ->
                session.write(apk) { ensureActive() }
                session.commitAndAwait(id, onConfirm)
            }
            isDone = true
            failure
        } catch (e: CancellationException) {
            // It is an IllegalStateException too.
            throw e
        } catch (_: IOException) {
            UpdateFailure.Storage
        } catch (_: SecurityException) {
            UpdateFailure.Blocked
        } catch (_: IllegalStateException) {
            // For example too many sessions, or one that Android has ended meanwhile.
            UpdateFailure.Installation
        } finally {
            if (!isDone) sessionId?.let(::abandon)
        }
    }

    private fun PackageInstaller.Session.write(apk: File, checkCancelled: () -> Unit) {
        apk.inputStream().use { input ->
            openWrite("taktfahrplan.apk", 0, apk.length()).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    checkCancelled()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                fsync(output)
            }
        }
    }

    private suspend fun PackageInstaller.Session.commitAndAwait(id: Int, onConfirm: (Intent) -> Unit): UpdateFailure? {
        val results = Channel<Intent>(Channel.UNLIMITED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                results.trySend(intent)
            }
        }
        // An action of its own, so that no late answer of an earlier session counts for this one.
        val action = "${context.packageName}.UPDATE_STATUS_$id"
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            // Android adds the status to the intent, so it has to be mutable. The package makes it explicit.
            val status = PendingIntent.getBroadcast(
                context,
                id,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            commit(status.intentSender)
            for (result in results) {
                if (!result.hasExtra(PackageInstaller.EXTRA_STATUS)) continue
                val statusCode = result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (statusCode != PackageInstaller.STATUS_PENDING_USER_ACTION) return failureOf(statusCode)
                val question = result.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?: return UpdateFailure.Installation
                onConfirm(question)
            }
            return UpdateFailure.Installation
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    override suspend fun abandonIncomplete(): Unit = withContext(io) {
        installer.mySessions.filterNot { it.isCommitted }.forEach { abandon(it.sessionId) }
    }

    private fun abandon(sessionId: Int) {
        try {
            installer.abandonSession(sessionId)
        } catch (_: SecurityException) {
            // Android has already ended it.
        }
    }
}

/** A session that replaces the app [packageName] with an APK of [size] bytes. */
internal fun sessionParams(packageName: String, size: Long) = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
    setAppPackageName(packageName)
    setSize(size)
    setInstallReason(PackageManager.INSTALL_REASON_USER)
    // The visitor has just asked for it in the app. Android can still insist on asking.
    setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
}

/** What a final status of [PackageInstaller] means, `null` for success. */
internal fun failureOf(status: Int): UpdateFailure? = when (status) {
    PackageInstaller.STATUS_SUCCESS -> null
    PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateFailure.Declined
    PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateFailure.Blocked
    PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateFailure.Storage
    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INVALID -> UpdateFailure.Untrusted
    else -> UpdateFailure.Installation
}
