package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.recordingsExpectedUntil
import app.taktfahrplan.core.model.stateOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val mediaCurrentFor = 5.minutes

/** What there is to load while nobody looks at the app. */
public enum class BackgroundPhase(
    /** How often to load it, or `null` for never. */
    public val interval: Duration?,
) {
    /** The schedule and the streams change all the time. */
    Congress(1.hours),

    /** The schedule is final, and the last recordings are still to come. */
    Recordings(1.days),
    Over(null),
    ;

    public companion object {
        /** The phase at [now]. */
        public fun at(now: Instant): BackgroundPhase = when {
            now < CongressDay.entries.last().end -> Congress
            now < recordingsExpectedUntil -> Recordings
            else -> Over
        }
    }
}

/** Loads what the plan needs, for a caller without a screen. */
public class BackgroundSync(
    private val scheduleSync: ScheduleSync,
    private val scheduleRepository: ScheduleRepository,
    private val planRepository: PlanRepository,
    private val mediaRepository: MediaRepository,
    private val clock: Clock,
) {
    /** Loads what is due in the current [BackgroundPhase], and returns whether all of it worked. */
    public suspend fun run(): Boolean {
        val phase = BackgroundPhase.at(clock.now())
        if (phase == BackgroundPhase.Over) return true
        val isCurrent = phase != BackgroundPhase.Congress || refreshCongress()
        val hasRecordings = !isWaitingForRecording() || mediaRepository.refreshRecordings(mediaCurrentFor)
        return isCurrent && hasRecordings
    }

    private suspend fun refreshCongress(): Boolean = coroutineScope {
        listOf(
            async { scheduleSync.syncIfOutdated() },
            async { mediaRepository.refreshStreams(mediaCurrentFor) },
        ).awaitAll().all { it }
    }

    /** Whether a recording of the plan is still to come. Without one the server has nothing new to say. */
    private suspend fun isWaitingForRecording(): Boolean {
        val picks = planRepository.plan.first().picks
        val media = mediaRepository.media.first()
        val now = clock.now()
        return scheduleRepository.sessions.first().any {
            it.id in picks && media.stateOf(it, now) == MediaState.RecordingPending
        }
    }
}
