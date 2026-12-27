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
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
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
    private val streams = Source()
    private val recordings = Source()

    override val media: Flow<Media> = dao.observeStates()
        .map { dao.read().toMedia() }
        .retryStorage(Media.Empty)
        .distinctUntilChanged()

    override suspend fun refreshStreams(maxAge: Duration): Boolean = streams.loading.withLock {
        refresh(MediaSource.Streams, streams.attempts, maxAge) {
            when (val answer = feed.streams()) {
                is MediaResult.Fresh -> {
                    val rows = answer.content.map { (room, stream) ->
                        StreamEntity(room.value, stream.url, stream.isStreaming, stream.onAir?.value)
                    }
                    dao.replaceStreams(rows, MediaStateEntity(MediaSource.Streams, clock.now(), answer.etag))
                    Outcome.Loaded
                }
                MediaResult.NotModified -> Outcome.Failed()
                is MediaResult.Failed -> Outcome.Failed(answer.retryAfter)
            }
        }
    }

    override suspend fun refreshRecordings(maxAge: Duration): Boolean = recordings.loading.withLock {
        refresh(MediaSource.Recordings, recordings.attempts, maxAge) { state ->
            when (val answer = feed.recordings(state?.etag)) {
                is MediaResult.Fresh -> storeRecordings(answer)
                // Without any recordings there was no ETag to compare with, so this answer makes no sense.
                MediaResult.NotModified -> if (state == null) {
                    Outcome.Failed()
                } else {
                    dao.upsertState(state.copy(lastSuccess = clock.now()))
                    Outcome.Loaded
                }
                is MediaResult.Failed -> Outcome.Failed(answer.retryAfter)
            }
        }
    }

    /**
     * Runs [load] with the last state if that is older than [maxAge] and the last failure is long enough ago. A full
     * device counts as a failure.
     */
    private suspend fun refresh(
        source: MediaSource,
        attempts: Attempts,
        maxAge: Duration,
        load: suspend (MediaStateEntity?) -> Outcome,
    ): Boolean {
        val outcome = try {
            storage {
                val state = dao.state(source)
                // An age below zero means that the clock was set back.
                if (state != null && clock.now() - state.lastSuccess in Duration.ZERO..maxAge && maxAge > Duration.ZERO) return true
                if (maxAge > Duration.ZERO && attempts.isPause(clock.now())) return false
                load(state)
            }
        } catch (_: StorageException) {
            Outcome.Failed()
        }
        attempts.record(outcome, clock.now())
        return outcome == Outcome.Loaded
    }

    private suspend fun storeRecordings(answer: MediaResult.Fresh<Map<SessionId, String>>): Outcome {
        // Recordings can be taken back one by one. All of them at once rather is a mistake of the server, which will take
        // it a while to notice.
        if (answer.content.isEmpty() && dao.recordings().isNotEmpty()) return Outcome.Failed(pauses.last())
        val rows = answer.content.map { (id, url) -> RecordingEntity(id.value, url) }
        dao.replaceRecordings(rows, MediaStateEntity(MediaSource.Recordings, clock.now(), answer.etag))
        return Outcome.Loaded
    }
}

private sealed interface Outcome {
    data object Loaded : Outcome

    /** It may be tried again after [pause], or as soon as failures in a row allow. */
    data class Failed(val pause: Duration? = null) : Outcome
}

/** What belongs to one server. */
private class Source {
    val loading = Mutex()
    val attempts = Attempts()
}

private val pauses = listOf(1.minutes, 2.minutes, 5.minutes, 15.minutes, 30.minutes)

/** A longer wish of a server is a mistake, because it would last for the rest of the congress. */
private val longestPause = 6.hours

/** Remembers failures, so that a server in trouble is asked less and less. */
private class Attempts {
    private var failures = 0
    private var lastFailure: Instant? = null
    private var pause = Duration.ZERO

    fun isPause(now: Instant): Boolean = lastFailure?.let { now - it in Duration.ZERO..<pause } ?: false

    fun record(outcome: Outcome, now: Instant) {
        when (outcome) {
            Outcome.Loaded -> {
                failures = 0
                lastFailure = null
            }
            is Outcome.Failed -> {
                val ownPause = pauses[failures.coerceAtMost(pauses.lastIndex)]
                pause = maxOf(ownPause, outcome.pause ?: Duration.ZERO).coerceAtMost(longestPause)
                lastFailure = now
                failures++
            }
        }
    }
}

private fun MediaRows.toMedia() = Media(
    streams = streams.associate { RoomId(it.roomId) to StreamRoom(it.url, it.isStreaming, it.onAir?.let(::SessionId)) },
    streamsLoaded = states.find { it.source == MediaSource.Streams }?.lastSuccess,
    recordings = recordings.associate { SessionId(it.sessionId) to it.url },
)
