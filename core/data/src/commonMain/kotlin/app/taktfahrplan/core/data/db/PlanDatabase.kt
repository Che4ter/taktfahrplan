package app.taktfahrplan.core.data.db

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.taktfahrplan.core.model.PickState
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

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
    suspend fun upsertPick(pick: PickEntity)

    /** In one transaction. Returns the row ID of each pick, or [NOT_INSERTED] if the session is already picked. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNewPicks(picks: List<PickEntity>): List<Long>

    /** Returns how many of [ids] are picked. */
    @Query("UPDATE pick SET state = :state WHERE id IN (:ids)")
    suspend fun setStates(ids: List<String>, state: PickState): Int

    /** Leaves the state alone, and does not bring back a pick that was removed in the meantime. */
    @Update(entity = PickEntity::class)
    suspend fun updateCopies(copies: List<SessionCopy>)

    @Query("DELETE FROM pick WHERE id IN (:ids)")
    suspend fun deletePicks(ids: List<String>)

    @Transaction
    suspend fun setStatesAndDelete(state: PickState, ids: List<String>, deleted: List<String>) {
        setStates(ids, state)
        deletePicks(deleted)
    }

    @Upsert
    suspend fun upsertOwnItem(item: OwnItemEntity)

    @Query("DELETE FROM own_item WHERE id = :id")
    suspend fun deleteOwnItem(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDismissed(dismissed: DismissedEntity)

    @Query("DELETE FROM dismissed WHERE repeatKey = :repeatKey")
    suspend fun deleteDismissed(repeatKey: String)

    @Transaction
    suspend fun replace(rows: PlanRows) {
        deleteAllPicks()
        deleteAllOwnItems()
        deleteAllDismissed()
        insertPicks(rows.picks)
        insertOwnItems(rows.own)
        insertAllDismissed(rows.dismissed)
    }

    @Query("DELETE FROM pick")
    suspend fun deleteAllPicks()

    @Query("DELETE FROM own_item")
    suspend fun deleteAllOwnItems()

    @Query("DELETE FROM dismissed")
    suspend fun deleteAllDismissed()

    @Insert
    suspend fun insertPicks(picks: List<PickEntity>)

    @Insert
    suspend fun insertOwnItems(items: List<OwnItemEntity>)

    @Insert
    suspend fun insertAllDismissed(dismissed: List<DismissedEntity>)

    companion object {
        const val NOT_INSERTED = -1L
    }
}

/** What the visitor entered. It exists nowhere else, so every new version needs a migration. */
@Database(entities = [PickEntity::class, OwnItemEntity::class, DismissedEntity::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
@ColumnTypeConverters(Converters::class)
@ConstructedBy(PlanDatabaseConstructor::class)
internal abstract class PlanDatabase : RoomDatabase() {
    abstract fun dao(): PlanDao

    companion object {
        const val FILE_NAME = "plan.db"
        val tables = arrayOf("pick", "own_item", "dismissed")
    }
}

// Room generates the actual objects.
internal expect object PlanDatabaseConstructor : RoomDatabaseConstructor<PlanDatabase> {
    override fun initialize(): PlanDatabase
}

internal fun RoomDatabase.Builder<PlanDatabase>.buildPlanDatabase(): PlanDatabase =
    setDriver(BundledSQLiteDriver()).build()
