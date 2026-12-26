package app.taktfahrplan.core.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val MINUTE = 60_000L

/** The time now and then at the start of every minute, for what depends on it on screen. */
public fun Clock.everyMinute(): Flow<Instant> = flow {
    while (true) {
        val now = now()
        emit(now)
        delay((MINUTE - now.toEpochMilliseconds().mod(MINUTE)).milliseconds)
    }
}
