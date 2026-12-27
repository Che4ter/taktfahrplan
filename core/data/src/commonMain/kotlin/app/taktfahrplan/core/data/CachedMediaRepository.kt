package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.db.MediaDao
import app.taktfahrplan.core.data.db.MediaRows
import app.taktfahrplan.core.data.db.MediaSource
import app.taktfahrplan.core.data.db.MediaStateEntity
import app.taktfahrplan.core.data.db.RecordingEntity
import app.taktfahrplan.core.data.db.StreamEntity
import app.taktfahrplan.core.data.network.MediaFeed
import app.taktfahrplan.core.data.network.MediaResult
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.StreamRoom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration

/** Keeps streams and recordings in the database of the schedule and replaces them there with what [feed] returns. */
internal class CachedMediaRepository(
    private val feed: MediaFeed,
    private val dao: MediaDao,
    private val clock: Clock,
) : MediaRepository {
    private val loadingStreams = Mutex()
    private val loadingRecordings = Mutex()

    override val media: Flow<Media> = dao.observeStates()
        .map { dao.read().toMedia() }
        .retryStorage(Media.Empty)
        .distinctUntilChanged()

    override suspend fun refreshStreams(maxAge: Duration): Boolean = loadingStreams.withLock {
        refresh(MediaSource.Streams, maxAge) {
            val answer = feed.streams()
            if (answer is MediaResult.Fresh) {
                val rows = answer.content.map { (room, stream) -> StreamEntity(room.value, stream.url, stream.onAir?.value) }
                dao.replaceStreams(rows, MediaStateEntity(MediaSource.Streams, clock.now(), answer.etag))
            }
            answer is MediaResult.Fresh
        }
    }

    override suspend fun refreshRecordings(maxAge: Duration): Boolean = loadingRecordings.withLock {
        refresh(MediaSource.Recordings, maxAge) { state ->
            when (val answer = feed.recordings(state?.etag)) {
                is MediaResult.Fresh -> storeRecordings(answer)
                // Without any recordings there was no ETag to compare with, so this answer makes no sense.
                MediaResult.NotModified -> state != null && true.also { dao.upsertState(state.copy(lastSuccess = clock.now())) }
                MediaResult.Failed -> false
            }
        }
    }

    /** Runs [load] with the last state if that is older than [maxAge]. A full device counts as a failure. */
    private suspend fun refresh(
        source: MediaSource,
        maxAge: Duration,
        load: suspend (MediaStateEntity?) -> Boolean,
    ): Boolean = try {
        storage {
            val state = dao.state(source)
            // An age below zero means that the clock was set back.
            val isCurrent = state != null && maxAge > Duration.ZERO && clock.now() - state.lastSuccess in Duration.ZERO..maxAge
            isCurrent || load(state)
        }
    } catch (_: StorageException) {
        false
    }

    private suspend fun storeRecordings(answer: MediaResult.Fresh<Map<SessionId, String>>): Boolean {
        // Recordings can be taken back one by one. All of them at once rather is a mistake of the server.
        if (answer.content.isEmpty() && dao.recordings().isNotEmpty()) return false
        val rows = answer.content.map { (id, url) -> RecordingEntity(id.value, url) }
        dao.replaceRecordings(rows, MediaStateEntity(MediaSource.Recordings, clock.now(), answer.etag))
        return true
    }
}

private fun MediaRows.toMedia() = Media(
    streams = streams.associate { RoomId(it.roomId) to StreamRoom(it.url, it.onAir?.let(::SessionId)) },
    streamsLoaded = states.find { it.source == MediaSource.Streams }?.lastSuccess,
    recordings = recordings.associate { SessionId(it.sessionId) to it.url },
)
