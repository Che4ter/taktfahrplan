package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.model.Media
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** Keeps [media] in memory. A refresh loads what was handed to [serve]. */
public class FakeMediaRepository(
    media: Media = Media.Empty,
    private val clock: Clock = FakeClock(),
) : MediaRepository {
    private val state = MutableStateFlow(media)
    private var served = media
    private val oneAtATime = Mutex()
    private var streamsLoaded: Instant? = media.streamsLoaded
    private var recordingsLoaded: Instant? = null

    /** Lets every refresh fail. */
    public var failing: Boolean = false

    /** How long a refresh takes, in the virtual time of the test. */
    public var refreshDuration: Duration = Duration.ZERO

    /** How many times the streams were asked for. */
    public var streamsRequests: Int = 0
        private set

    /** How many times the recordings were asked for. */
    public var recordingsRequests: Int = 0
        private set

    override val media: Flow<Media> = state.asStateFlow()

    /** Makes this what the next refresh loads. */
    public fun serve(media: Media) {
        served = media
    }

    /** How many times the visitor opened the app. */
    public var openings: Int = 0
        private set

    /** It never waits after a failure, so there is nothing to forget. */
    override fun onAppOpened() {
        openings++
    }

    override suspend fun refreshStreams(maxAge: Duration): Boolean = oneAtATime.withLock {
        if (isCurrent(streamsLoaded, maxAge)) return true
        streamsRequests++
        load {
            streamsLoaded = clock.now()
            state.update { it.copy(streams = served.streams, streamsLoaded = streamsLoaded) }
        }
    }

    override suspend fun refreshRecordings(maxAge: Duration): Boolean = oneAtATime.withLock {
        if (isCurrent(recordingsLoaded, maxAge)) return true
        recordingsRequests++
        load {
            recordingsLoaded = clock.now()
            state.update { it.copy(recordings = served.recordings) }
        }
    }

    private suspend fun load(show: () -> Unit): Boolean {
        delay(refreshDuration)
        if (!failing) show()
        return !failing
    }

    private fun isCurrent(loaded: Instant?, maxAge: Duration) =
        loaded != null && maxAge > Duration.ZERO && clock.now() - loaded in Duration.ZERO..maxAge
}
