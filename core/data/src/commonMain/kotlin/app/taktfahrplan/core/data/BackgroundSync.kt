package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.recordingsExpectedUntil
import app.taktfahrplan.core.model.stateOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val streamsCurrentFor = 5.minutes

/**
 * For what every third hourly run loads: the schedule on a network that may cost something, and the recordings, whose list
 * is large and changes with every view. A bit less than three hours, else that run would often be too early.
 */
private val currentForLonger = 3.hours - 10.minutes

/** The hours in Berlin in which hardly anything takes place and nobody looks. */
private val quietHours = 3..<8

private val berlin = TimeZoneContext.System.get("Europe/Berlin")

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

/** Loads what the plan needs, for a caller without a screen. What costs the visitor something it loads less often. */
public class BackgroundSync(
    private val scheduleSync: ScheduleSync,
    private val scheduleRepository: ScheduleRepository,
    private val planRepository: PlanRepository,
    private val mediaRepository: MediaRepository,
    private val clock: Clock,
    /** Whether the visitor may pay for what is loaded now. */
    private val isMetered: () -> Boolean = { false },
) {
    /** Loads what is due in the current [BackgroundPhase], and returns whether all of it worked. */
    public suspend fun run(): Boolean {
        val phase = BackgroundPhase.at(clock.now())
        if (phase == BackgroundPhase.Over) return true
        val isCurrent = phase != BackgroundPhase.Congress || refreshCongress()
        val hasRecordings = !isWaitingForRecording() || mediaRepository.refreshRecordings(currentForLonger)
        return isCurrent && hasRecordings
    }

    private suspend fun refreshCongress(): Boolean = coroutineScope {
        listOf(
            async { refreshSchedule() },
            async { mediaRepository.refreshStreams(streamsCurrentFor) },
        ).awaitAll().all { it }
    }

    private suspend fun refreshSchedule(): Boolean = when {
        !isMetered() -> scheduleSync.syncIfOutdated()
        // Without any schedule it loads the first one all the same.
        clock.now().toLocalDateTime(berlin).hour in quietHours -> scheduleSync.syncIfOutdated(Duration.INFINITE)
        else -> scheduleSync.syncIfOutdated(currentForLonger)
    }

    /** Whether a recording of the plan that is not watched yet is still to come. Without one the server has nothing new to say. */
    private suspend fun isWaitingForRecording(): Boolean {
        val picks = planRepository.plan.first().picks
        val media = mediaRepository.media.first()
        val now = clock.now()
        return scheduleRepository.sessions.first().any {
            picks[it.id]?.isWatched == false && media.stateOf(it, now) == MediaState.RecordingPending
        }
    }
}
