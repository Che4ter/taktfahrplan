package app.taktfahrplan.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val MINUTE = 60_000L

/**
 * The time of the phone for what depends on it on screen. The app has one instance, which learns when the app becomes
 * visible.
 *
 * The timers of coroutines stand still while the phone sleeps: the one that waits for the next minute, and the one that
 * keeps the flow of a hidden screen alive for a few seconds. Without [onAppVisible] such a flow would go on waiting for
 * the rest of a minute that is long over.
 */
public open class ScreenClock : Clock {
    private val timesVisible = MutableStateFlow(0)

    override fun now(): Instant = Clock.System.now()

    /** The time now, then at the start of every minute and each time the app becomes visible. */
    public fun everyMinute(): Flow<Instant> = flow {
        while (true) {
            // Read before the time, so that no change in between is missed.
            val seen = timesVisible.value
            val now = now()
            emit(now)
            withTimeoutOrNull((MINUTE - now.toEpochMilliseconds().mod(MINUTE)).milliseconds) {
                timesVisible.first { it != seen }
            }
        }
    }

    /** Lets every [everyMinute] read the time again. The activity calls this before its screens start. */
    public fun onAppVisible(): Unit = timesVisible.update { it + 1 }
}
