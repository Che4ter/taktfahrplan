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
    /** Hears of the recordings that have come out since the last answer, just before they are stored. */
    private val onNewRecordings: suspend (Set<SessionId>) -> Unit = {},
) : MediaRepository {
    private val streams = Source()
    private val recordings = Source()

    override val media: Flow<Media> = dao.observeStates()
        .map { dao.read().toMedia() }
        .retryStorage(Media.Empty)
        .distinctUntilChanged()

    override suspend fun refreshStreams(maxAge: Duration): Boolean = streams.loading.withLock {
        refresh(MediaSource.Streams, streams.attempts, maxAge) {
            // What the server says was true at the latest now, not when the answer had arrived.
            val asked = clock.now()
            when (val answer = feed.streams()) {
                is MediaResult.Fresh -> {
                    val rows = answer.content.map { (room, stream) ->
                        StreamEntity(room.value, stream.url, stream.isStreaming, stream.onAir?.value)
                    }
                    dao.replaceStreams(rows, MediaStateEntity(MediaSource.Streams, asked, answer.etag))
                    Outcome.Loaded
                }
                MediaResult.NotModified -> Outcome.Failed()
                MediaResult.Offline -> Outcome.Offline
                is MediaResult.Failed -> Outcome.Failed(answer.retryAfter)
            }
        }
    }

    override suspend fun refreshRecordings(maxAge: Duration): Boolean = recordings.loading.withLock {
        refresh(MediaSource.Recordings, recordings.attempts, maxAge) { state ->
            val asked = clock.now()
            when (val answer = feed.recordings(state?.etag)) {
                is MediaResult.Fresh -> storeRecordings(answer, asked, isFirst = state == null)
                // Without any recordings there was no ETag to compare with, so this answer makes no sense.
                MediaResult.NotModified -> if (state == null) {
                    Outcome.Failed()
                } else {
                    dao.upsertState(state.copy(lastSuccess = asked))
                    Outcome.Loaded
                }
                MediaResult.Offline -> Outcome.Offline
                is MediaResult.Failed -> Outcome.Failed(answer.retryAfter)
            }
        }
    }

    override fun onAppOpened() {
        streams.attempts.forgetConnection()
        recordings.attempts.forgetConnection()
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

    private suspend fun storeRecordings(
        answer: MediaResult.Fresh<Map<SessionId, String>>,
        asked: Instant,
        isFirst: Boolean,
    ): Outcome {
        // Recordings can be taken back one by one. All of them at once rather is a mistake of the server, which will take
        // it a while to notice.
        val old = dao.recordings()
        if (answer.content.isEmpty() && old.isNotEmpty()) return Outcome.Failed(pauses.last())
        try {
            // At first nobody knows how long they have been out.
            if (!isFirst) onNewRecordings(answer.content.keys - old.mapTo(HashSet()) { SessionId(it.sessionId) })
        } catch (_: StorageException) {
            // The recordings are worth more than the news about them.
        }
        val rows = answer.content.map { (id, url) -> RecordingEntity(id.value, url) }
        dao.replaceRecordings(rows, MediaStateEntity(MediaSource.Recordings, asked, answer.etag))
        return Outcome.Loaded
    }
}

private sealed interface Outcome {
    data object Loaded : Outcome

    /** The network can be back at any moment. */
    data object Offline : Outcome

    /** The server is in trouble. It may be tried again after [pause], or as soon as failures in a row allow. */
    data class Failed(val pause: Duration? = null) : Outcome
}

/** What belongs to one server. */
private class Source {
    val loading = Mutex()
    val attempts = Attempts()
}

/** After failures in a row. */
private val pauses = listOf(1.minutes, 2.minutes, 5.minutes, 15.minutes, 30.minutes)

/** Asking without a network costs no server anything. */
private val longestPauseOffline = 5.minutes

/** A longer wish of a server is a mistake, because it would last for the rest of the congress. */
private val longestPause = 6.hours

/** Remembers failures, so that a server in trouble is asked less and less. */
private class Attempts {
    /** Changes as a whole, because the app can be opened while a request runs. */
    @Volatile
    private var last: Failure? = null

    fun isPause(now: Instant): Boolean = last?.let { now - it.at in Duration.ZERO..<it.pause } ?: false

    fun record(outcome: Outcome, now: Instant) {
        val before = last
        val isOffline = outcome == Outcome.Offline
        // A server that is out of reach says nothing about how it is, and the other way round.
        val count = if (before?.isOffline == isOffline) before.count + 1 else 1
        val ownPause = pauses[(count - 1).coerceAtMost(pauses.lastIndex)]
        last = when (outcome) {
            Outcome.Loaded -> null
            Outcome.Offline -> Failure(count, now, minOf(ownPause, longestPauseOffline), isOffline)
            is Outcome.Failed -> {
                val pause = maxOf(ownPause, outcome.pause ?: Duration.ZERO)
                Failure(count, now, pause.coerceAtMost(longestPause), isOffline)
            }
        }
    }

    fun forgetConnection() {
        if (last?.isOffline == true) last = null
    }

    /** The last of [count] failures of the same kind. */
    private class Failure(val count: Int, val at: Instant, val pause: Duration, val isOffline: Boolean)
}

private fun MediaRows.toMedia() = Media(
    streams = streams.associate { RoomId(it.roomId) to StreamRoom(it.url, it.isStreaming, it.onAir?.let(::SessionId)) },
    streamsLoaded = states.find { it.source == MediaSource.Streams }?.lastSuccess,
    recordings = recordings.associate { SessionId(it.sessionId) to it.url },
)
