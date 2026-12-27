package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import app.taktfahrplan.feature.schedule.Schedule
import app.taktfahrplan.feature.schedule.ScheduleInput
import app.taktfahrplan.feature.schedule.ScheduleUiState
import app.taktfahrplan.feature.schedule.at
import app.taktfahrplan.feature.schedule.contentOf

/** A phone with one pixel per dp. */
internal val phone = Size(400f, 600f)

internal fun metrics(fontScale: Float = 1f) =
    CalendarMetrics(Density(1f, fontScale), railWidth = 45f, lineHeight = 16f * fontScale)

internal fun planOf(vararg picks: Pair<Session, PickState>) = Plan(
    picks = picks.associate { (session, state) ->
        session.id to PlannedSession(session.id, state, session.title, session.start, session.end, place = null)
    },
    own = emptyList(),
    dismissed = emptySet(),
)

/** The schedule screen for the second day of the congress, which has the most sessions. */
internal fun congressContent(
    input: ScheduleInput = ScheduleInput(),
    plan: Plan = planOf(),
    now: String = "28T14:05",
    colorMode: ColorMode = ColorMode.Kind,
    view: ScheduleView = ScheduleView.Calendar,
): ScheduleUiState.Content {
    val sync = SyncState(at(now), running = false, error = null)
    return contentOf(Schedule(congressSessions(), congressRooms()), plan, Settings(colorMode, scheduleView = view), sync, at(now), input)
}

internal fun congressDay(vararg unfolded: CalendarGroup, now: String = "28T14:05"): CalendarDay =
    checkNotNull(congressContent(ScheduleInput(unfolded = unfolded.toSet()), now = now).calendar)

internal fun CalendarZoomState.show(day: CalendarDay, now: String = "28T14:05") = show(day, day.closestTo(at(now)))

/** Every frame comes at once, 16 ms after the one before. Calls [afterFrame] after each. */
internal class ImmediateFrames(private val afterFrame: () -> Unit = {}) : MonotonicFrameClock {
    private var time = 0L

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        time += 16_000_000
        return onFrame(time).also { afterFrame() }
    }
}
