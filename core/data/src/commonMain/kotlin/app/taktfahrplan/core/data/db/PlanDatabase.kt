package app.taktfahrplan.core.data.db

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.Upsert
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.taktfahrplan.core.model.PickState
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/** A planned session with a copy of its data, for the time when the schedule no longer has it. */
@Entity(tableName = "pick")
internal data class PickEntity(
    @PrimaryKey val id: String,
    /** Stored by name, so renaming a [PickState] needs a migration. */
    val state: PickState,
    val title: String,
    val startTime: Instant,
    val endTime: Instant,
    val place: String?,
)

@Entity(tableName = "own_item")
internal data class OwnItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val title: String,
    val startTime: Instant,
    val endTime: Instant,
    /** `null` without a room, and for every entry from version 1. */
    val roomId: String?,
)

@Entity(tableName = "dismissed")
internal data class DismissedEntity(
    /** Follows the rules of `repeatKeyOf`, so changing them needs a migration. */
    @PrimaryKey val repeatKey: String,
    /** The title of one of the sessions, to make the key again in such a migration. `null` if it was not known. */
    val title: String?,
)

/** The content of all tables at one moment. */
internal class PlanRows(
    val picks: List<PickEntity>,
    val own: List<OwnItemEntity>,
    val dismissed: List<DismissedEntity>,
)

@Dao
internal interface PlanDao {
    @Query("SELECT * FROM pick ORDER BY startTime, id")
    fun observePicks(): Flow<List<PickEntity>>

    @Transaction
    suspend fun read(): PlanRows = PlanRows(picks(), ownItems(), dismissed())

    @Query("SELECT * FROM pick ORDER BY startTime, id")
    suspend fun picks(): List<PickEntity>

    @Query("SELECT * FROM own_item ORDER BY startTime, id")
    suspend fun ownItems(): List<OwnItemEntity>

    @Query("SELECT * FROM dismissed")
    suspend fun dismissed(): List<DismissedEntity>

    @Upsert
    suspend fun upsertPicks(picks: List<PickEntity>)

    /** Leaves the state alone, and does not bring back a pick that was removed in the meantime. */
    @Update(entity = PickEntity::class)
    suspend fun updateCopies(copies: List<SessionCopy>)

    @Query("DELETE FROM pick WHERE id IN (:ids)")
    suspend fun deletePicks(ids: List<String>)

    @Upsert
    suspend fun upsertOwnItems(items: List<OwnItemEntity>)

    @Query("DELETE FROM own_item WHERE id IN (:ids)")
    suspend fun deleteOwnItems(ids: List<Long>)

    @Insert
    suspend fun insertDismissed(dismissed: List<DismissedEntity>)

    @Query("DELETE FROM dismissed WHERE repeatKey IN (:repeatKeys)")
    suspend fun deleteDismissed(repeatKeys: List<String>)
}

/**
 * What the visitor entered. It exists nowhere else, so from 1.0 on every new version needs a migration. Until then a
 * change of the schema only raises the version.
 */
@Database(entities = [PickEntity::class, OwnItemEntity::class, DismissedEntity::class], version = PlanDatabase.VERSION, autoMigrations = [AutoMigration(from = 1, to = 2)])
@ColumnTypeConverters(Converters::class)
@ConstructedBy(PlanDatabaseConstructor::class)
internal abstract class PlanDatabase : RoomDatabase() {
    abstract fun dao(): PlanDao

    companion object {
        const val FILE_NAME = "plan.db"
        const val VERSION = 2
        val tables = arrayOf("pick", "own_item", "dismissed")
    }
}

// Room generates the actual objects.
internal expect object PlanDatabaseConstructor : RoomDatabaseConstructor<PlanDatabase> {
    override fun initialize(): PlanDatabase
}

internal fun RoomDatabase.Builder<PlanDatabase>.buildPlanDatabase(): PlanDatabase =
    setDriver(PlanDriver(BundledSQLiteDriver())).build()

/** Room says the same about every version that it has no migration for, so this looks before Room does. */
private class PlanDriver(private val driver: SQLiteDriver) : SQLiteDriver by driver {
    override fun open(fileName: String): SQLiteConnection {
        val connection = driver.open(fileName)
        try {
            val version = connection.prepare("PRAGMA user_version").use {
                it.step()
                it.getLong(0)
            }
            if (version > PlanDatabase.VERSION) throw NewerPlanException(version)
        } catch (e: Exception) {
            connection.close()
            throw e
        }
        return connection
    }
}

private class NewerPlanException(version: Long) : Exception("The plan has version $version")

/** Whether the plan could not be opened because a newer version of the app has written it. */
internal fun Throwable.isNewerPlan(): Boolean = generateSequence(this) { it.cause }.any { it is NewerPlanException }
