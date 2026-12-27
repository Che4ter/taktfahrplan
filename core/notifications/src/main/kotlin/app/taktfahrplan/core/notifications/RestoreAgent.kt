package app.taktfahrplan.core.notifications

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import app.taktfahrplan.core.data.deleteStoredPlan
import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** By then the system has ended the process that only put back the files. */
private val untilTheAppCanStart = 1.minutes

/**
 * Sees to it that a restored plan has its reminders, also if nobody opens the app. Android itself saves and puts back the
 * files. It runs this without the application of the app, so only an alarm can start the work.
 */
internal class RestoreAgent : BackupAgent() {
    private var isEmptied = false

    /**
     * Android empties an app before a restore only if it has no agent. If the app is open meanwhile, it would write into
     * the restored plan. So it keeps the deleted one, until the system ends it after the restore.
     */
    override fun onRestoreFile(data: ParcelFileDescriptor, size: Long, destination: File, type: Int, mode: Long, mtime: Long) {
        if (!isEmptied) deleteStoredPlan()
        isEmptied = true
        super.onRestoreFile(data, size, destination, type, mode, mtime)
    }

    override fun onRestoreFinished() =
        SystemReminderAlarms(this).set(emptyList(), updateAt = Clock.System.now() + untilTheAppCanStart)

    // Both are only for apps that name each value they save.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
