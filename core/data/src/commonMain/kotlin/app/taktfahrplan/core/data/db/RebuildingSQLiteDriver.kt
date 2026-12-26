package app.taktfahrplan.core.data.db

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteException

// https://www.sqlite.org/rescode.html
private const val SQLITE_CORRUPT = 11
private const val SQLITE_NOTADB = 26

private val errorCode = Regex("""^Error code: (\d+)""")

/** Deletes the file at [path] if it exists. */
internal expect fun deleteFile(path: String)

/**
 * Starts with an empty database if the file is damaged or is no database at all. Only for a database whose content can
 * be loaded again.
 *
 * It looks only at the first opening, before anything else uses the file. A device that damages its files all the time
 * would otherwise load the schedule again and again.
 */
internal class RebuildingSQLiteDriver(private val driver: SQLiteDriver) : SQLiteDriver {
    // Room opens the connections of one database one after the other.
    private var checked = false

    override fun open(fileName: String): SQLiteConnection {
        if (!checked) {
            if (isDamaged(fileName)) listOf("", "-wal", "-shm", "-journal").forEach { deleteFile(fileName + it) }
            checked = true
        }
        return driver.open(fileName)
    }

    private fun isDamaged(fileName: String): Boolean = try {
        // SQLite reads nothing on opening, so only a query finds the damage.
        driver.open(fileName).use { connection ->
            connection.prepare("PRAGMA quick_check(1)").use { it.step() && it.getText(0) != "ok" }
        }
    } catch (e: SQLiteException) {
        if (!e.meansDamage()) throw e
        true
    }
}

/** The exception has the code only in its message. The lowest byte of it is the kind of error. */
private fun SQLiteException.meansDamage(): Boolean {
    val code = errorCode.find(message.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: return false
    return code and 0xFF in setOf(SQLITE_CORRUPT, SQLITE_NOTADB)
}
