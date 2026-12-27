package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.ScreenClock
import kotlin.time.Duration
import kotlin.time.Instant

/** A clock that stands still until a test moves it. It starts at noon of the first congress day. */
public class FakeClock(private var now: Instant = Instant.parse("2026-12-27T12:00:00+01:00")) : ScreenClock() {
    override fun now(): Instant = now

    /** Moves the clock, with a negative [duration] back. */
    public fun advanceBy(duration: Duration) {
        now += duration
    }
}
