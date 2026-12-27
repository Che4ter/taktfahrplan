package app.taktfahrplan.core.notifications

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** By then the system has ended the process that only put back the files. */
private val untilTheAppCanStart = 1.minutes

/**
 * Sees to it that a restored plan has its reminders, also if nobody opens the app. Android itself saves and puts back the
 * files. It runs this without the application of the app, so only an alarm can start the work.
 */
internal class RestoreAgent : BackupAgent() {
    override fun onRestoreFinished() =
        SystemReminderAlarms(this).set(emptyList(), updateAt = Clock.System.now() + untilTheAppCanStart)

    // Both are only for apps that name each value they save.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
