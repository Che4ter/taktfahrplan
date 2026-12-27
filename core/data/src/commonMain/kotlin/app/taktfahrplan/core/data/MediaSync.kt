package app.taktfahrplan.core.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes

private val streamsCurrentFor = 5.minutes
private val recordingsCurrentFor = 30.minutes

/** Keeps streams and recordings current while the app is in use. */
public class MediaSync(private val repository: MediaRepository, private val scope: CoroutineScope) {
    /**
     * Loads what has grown old, again and again until the caller is cancelled. A request that runs at that time still
     * finishes, so that a rotation does not make a second one.
     */
    public suspend fun keepCurrent() {
        while (true) {
            scope.launch {
                launch { repository.refreshStreams(streamsCurrentFor) }
                launch { repository.refreshRecordings(recordingsCurrentFor) }
            }.join()
            delay(1.minutes)
        }
    }
}
