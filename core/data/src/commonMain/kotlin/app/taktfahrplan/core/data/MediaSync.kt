package app.taktfahrplan.core.data

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val streamsCurrentFor = 5.minutes
private val recordingsCurrentFor = 30.minutes

/** Keeps streams and recordings current while the app is in use. */
public class MediaSync(
    private val mediaRepository: MediaRepository,
    private val scheduleRepository: ScheduleRepository,
    private val scope: CoroutineScope,
    private val clock: Clock,
    /** How long after the start of a session to ask what is on. Different on each phone, for the sake of the server. */
    private val afterStart: Duration = Random.nextLong(from = 10_000, until = 70_000).milliseconds,
    private val mapping: CoroutineDispatcher = Dispatchers.Default,
) {
    /**
     * Loads what has grown old, again and again until the caller is cancelled. A request that runs at that time still
     * finishes, so that a rotation does not make a second one.
     */
    public suspend fun keepCurrent(): Unit = coroutineScope {
        launch { keepStreamsCurrent() }
        launch {
            while (true) {
                scope.launch { mediaRepository.refreshRecordings(recordingsCurrentFor) }.join()
                delay(1.minutes)
            }
        }
    }

    /** Also asks at the start of every streamed session, because what was loaded before says nothing about it. */
    private suspend fun keepStreamsCurrent(): Unit = coroutineScope {
        val starts = combine(scheduleRepository.sessions, mediaRepository.media) { sessions, media ->
            sessions.filter { it.roomId in media.streams && !it.cancelled }.mapTo(HashSet()) { it.start }.sorted()
        }.flowOn(mapping).stateIn(this)
        while (true) {
            val now = clock.now()
            val lastStart = starts.value.lastOrNull { it + afterStart <= now }
            val maxAge = if (lastStart == null) streamsCurrentFor else minOf(streamsCurrentFor, now - lastStart)
            scope.launch { mediaRepository.refreshStreams(maxAge) }.join()

            val later = clock.now()
            val nextStart = starts.value.firstOrNull { it + afterStart > later }
            delay(if (nextStart == null) 1.minutes else minOf(1.minutes, nextStart + afterStart - later))
        }
    }
}
