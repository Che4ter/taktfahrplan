package app.taktfahrplan.core.data.db

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Entity(tableName = "stream")
internal data class StreamEntity(
    @PrimaryKey val roomId: String,
    val url: String,
    val isStreaming: Boolean,
    /** The session that was streamed at the time of loading. */
    val onAir: String?,
)

@Entity(tableName = "recording")
internal data class RecordingEntity(@PrimaryKey val sessionId: String, val url: String)

/** Stored by name. */
internal enum class MediaSource { Streams, Recordings }

/** When something was loaded for the last time. */
@Entity(tableName = "media_state")
internal data class MediaStateEntity(@PrimaryKey val source: MediaSource, val lastSuccess: Instant, val etag: String?)

/** The content of all media tables at one moment. */
internal class MediaRows(
    val streams: List<StreamEntity>,
    val recordings: List<RecordingEntity>,
    val states: List<MediaStateEntity>,
)

@Dao
internal interface MediaDao {
    @Transaction
    suspend fun read(): MediaRows = MediaRows(streams(), recordings(), states())

    /** Emits at every change of a state, which comes with every change of the content. */
    @Query("SELECT * FROM media_state")
    fun observeStates(): Flow<List<MediaStateEntity>>

    @Query("SELECT * FROM stream")
    suspend fun streams(): List<StreamEntity>

    @Query("SELECT * FROM recording")
    suspend fun recordings(): List<RecordingEntity>

    @Query("SELECT * FROM media_state")
    suspend fun states(): List<MediaStateEntity>

    @Query("SELECT * FROM media_state WHERE source = :source")
    suspend fun state(source: MediaSource): MediaStateEntity?

    @Transaction
    suspend fun replaceStreams(streams: List<StreamEntity>, state: MediaStateEntity) {
        deleteStreams()
        insertStreams(streams)
        upsertState(state)
    }

    @Transaction
    suspend fun replaceRecordings(recordings: List<RecordingEntity>, state: MediaStateEntity) {
        deleteRecordings()
        insertRecordings(recordings)
        upsertState(state)
    }

    @Query("DELETE FROM stream")
    suspend fun deleteStreams()

    @Query("DELETE FROM recording")
    suspend fun deleteRecordings()

    @Insert
    suspend fun insertStreams(streams: List<StreamEntity>)

    @Insert
    suspend fun insertRecordings(recordings: List<RecordingEntity>)

    @Upsert
    suspend fun upsertState(state: MediaStateEntity)
}
