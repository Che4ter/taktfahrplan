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
import androidx.room3.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Entity(tableName = "session")
internal data class SessionEntity(
    @PrimaryKey val id: String,
    /** Keeps the feed order. */
    val position: Int,
    val title: String,
    val speakers: List<String>,
    val startTime: Instant,
    val endTime: Instant,
    val roomId: String?,
    val locationText: String?,
    val kind: SessionKind,
    val track: Track?,
    val languages: List<String>,
    val interpretation: List<String>,
    val abstractDe: String?,
    val abstractEn: String?,
    val descriptionDe: String?,
    val descriptionEn: String?,
    val recordingPlanned: Boolean,
    val hubUrl: String,
    val repeatKey: String,
    /** No longer in the feed. The row stays, because the session can be in the plan or return to it with an undo. */
    val cancelled: Boolean,
)

/** The point is not stored, because it does not come from the feed. */
@Entity(tableName = "room")
internal data class RoomEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** Only counts for a room that the app does not know, so that an app update can correct it. */
    val hall: Hall,
    /** Belongs to [hall]. */
    val floor: Int?,
)

/** The one row that says where the content comes from. */
@Entity(tableName = "schedule_state")
internal data class ScheduleStateEntity(
    val etag: String?,
    val lastSuccess: Instant,
    /** The version of the app that translated the feed. `null` if that was before it was stored. */
    val appVersion: Long? = null,
    /** Since when the server has answered with a schedule that is too small to be true. `null` if its last one was not. */
    val smallerSince: Instant? = null,
    /** How many sessions that schedule has. */
    val smallerSize: Int? = null,
    @PrimaryKey val id: Int = 0,
)

/** Sessions and rooms that belong together. */
internal class ScheduleRows(val sessions: List<SessionEntity>, val rooms: List<RoomEntity>)

/** What the plan remembers of a session. */
internal data class SessionCopy(
    val id: String,
    val title: String,
    val startTime: Instant,
    val endTime: Instant,
    val place: String?,
)

@Dao
internal interface ScheduleDao {
    @Query("SELECT * FROM schedule_state")
    fun observeState(): Flow<ScheduleStateEntity?>

    @Transaction
    suspend fun read(): ScheduleRows = ScheduleRows(sessions(), rooms())

    @Query("SELECT * FROM session ORDER BY position")
    suspend fun sessions(): List<SessionEntity>

    @Query("SELECT id FROM session WHERE NOT cancelled")
    suspend fun listedIds(): List<String>

    @Query("SELECT * FROM room")
    suspend fun rooms(): List<RoomEntity>

    @Query("SELECT * FROM schedule_state")
    suspend fun state(): ScheduleStateEntity?

    @Query(
        """
        SELECT session.id, title, startTime, endTime, COALESCE(room.name, locationText) AS place
        FROM session LEFT JOIN room ON room.id = roomId
        WHERE session.id IN (:ids)
        """,
    )
    suspend fun copiesOf(ids: List<String>): List<SessionCopy>

    /** The titles of all sessions with one of [repeatKeys], in feed order. */
    @Query("SELECT repeatKey, title FROM session WHERE repeatKey IN (:repeatKeys) ORDER BY position")
    suspend fun titlesOf(repeatKeys: List<String>): List<DismissedEntity>

    /** The server confirmed the stored schedule, so it does not answer with a smaller one any more. */
    @Query("UPDATE schedule_state SET lastSuccess = :lastSuccess, smallerSince = NULL, smallerSize = NULL")
    suspend fun setLastSuccess(lastSuccess: Instant)

    @Query("UPDATE schedule_state SET smallerSince = :since, smallerSize = :size")
    suspend fun setSmaller(since: Instant, size: Int)

    /** Replaces the whole content at once, so that no reader sees half of it. */
    @Transaction
    suspend fun replace(rows: ScheduleRows, state: ScheduleStateEntity) {
        deleteSessions()
        deleteRooms()
        insertSessions(rows.sessions)
        insertRooms(rows.rooms)
        upsertState(state)
    }

    @Query("DELETE FROM session")
    suspend fun deleteSessions()

    @Query("DELETE FROM room")
    suspend fun deleteRooms()

    @Insert
    suspend fun insertSessions(sessions: List<SessionEntity>)

    @Insert
    suspend fun insertRooms(rooms: List<RoomEntity>)

    @Upsert
    suspend fun upsertState(state: ScheduleStateEntity)
}

/**
 * The last loaded schedule, streams and recordings. They can be loaded again at any time, but until then the visitor sees
 * nothing. So a new version should have an automatic migration if that is possible. It needs none for another translation
 * of the feed, see [ScheduleStateEntity.appVersion].
 */
@Database(
    entities = [
        SessionEntity::class,
        RoomEntity::class,
        ScheduleStateEntity::class,
        StreamEntity::class,
        RecordingEntity::class,
        MediaStateEntity::class,
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 2, to = 3)],
)
@ColumnTypeConverters(Converters::class)
@ConstructedBy(ScheduleDatabaseConstructor::class)
internal abstract class ScheduleDatabase : RoomDatabase() {
    abstract fun dao(): ScheduleDao

    abstract fun mediaDao(): MediaDao

    companion object {
        const val FILE_NAME = "schedule.db"
    }
}

// Room generates the actual objects.
internal expect object ScheduleDatabaseConstructor : RoomDatabaseConstructor<ScheduleDatabase> {
    override fun initialize(): ScheduleDatabase
}

internal fun RoomDatabase.Builder<ScheduleDatabase>.buildScheduleDatabase(): ScheduleDatabase {
    @Suppress("NoDestructiveMigrationInMain") // reason: a cache of the public feed without anything the visitor wrote
    val builder = fallbackToDestructiveMigration(dropAllTables = true)
    return builder.setDriver(RebuildingSQLiteDriver(BundledSQLiteDriver())).build()
}
