package app.taktfahrplan.feature.schedule

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.feature.schedule.calendar.CalendarZoomStates
import app.taktfahrplan.feature.schedule.calendar.MINUTES_BEFORE_NOW
import app.taktfahrplan.feature.schedule.calendar.ZoomLevel
import kotlin.time.Instant

/** What the screen shows as a whole. The results of a search are of no [day]. */
private data class Page(val view: ScheduleView, val day: CongressDay?)

private val ScheduleUiState.Content.page: Page
    get() = when {
        searching -> Page(ScheduleView.List, day = null)
        calendar == null -> Page(ScheduleView.List, day)
        else -> Page(ScheduleView.Calendar, day)
    }

/** Slides to another day in its direction, and fades to another view. What leaves keeps its last state. */
@Composable
internal fun ScheduleViews(state: ScheduleUiState.Content, content: @Composable (ScheduleUiState.Content) -> Unit) {
    val states = remember { HashMap<Page, ScheduleUiState.Content>() }
    SideEffect { states[state.page] = state }
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        // Not the state itself, because comparing that takes long.
        targetState = state.page,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { change(motion) },
        label = "view and day",
        // A text, because the hash of an enum is another one after the end of the process. What is saved needs the same.
        contentKey = { "${it.view} ${it.day}" },
    ) { page ->
        DisposableEffect(page) { onDispose { states -= page } }
        content(if (page == state.page) state else states[page] ?: state)
    }
}

private fun AnimatedContentTransitionScope<Page>.change(motion: MotionScheme): ContentTransform {
    val from = initialState.day
    val to = targetState.day
    val transform = if (initialState.view == targetState.view && from != null && to != null) {
        val direction = if (to > from) 1 else -1
        slideInHorizontally(motion.defaultSpatialSpec()) { it * direction } togetherWith
            slideOutHorizontally(motion.defaultSpatialSpec()) { -it * direction }
    } else {
        fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = SMALLER) togetherWith
            fadeOut(motion.fastEffectsSpec())
    }
    // Both fill the screen, so there is no size to animate.
    return transform using null
}

private const val SMALLER = 0.94f

/** Shows the same time after a switch between calendar and list. */
internal class TimeInView(private val lists: ListStates, private val calendars: CalendarZoomStates) {
    private var goal: Goal? = null
    private var target = ScheduleView.Calendar
    private var hasAsked = false

    /** Where the list went to. As long as it stays there, the calendar can stay where it was too. */
    private var arrivedAt: Pair<CongressDay, Int>? = null

    private sealed interface Goal {
        data object Now : Goal
        data class Time(val time: Instant, val isEarlier: Boolean) : Goal
    }

    /** Call this before [view] is chosen in [state]. */
    fun leave(state: ScheduleUiState.Content, view: ScheduleView) {
        goal = null
        hasAsked = false
        target = view
        if (state.searching) return
        val calendar = state.calendar
        if (view == ScheduleView.List && calendar != null) {
            val shown = calendars[state.day]
            val inView = shown.minutesInView
            val now = calendar.closestToNow
            // Near the lower edge it is not what the visitor looks at.
            val lastNow = if (shown.level == ZoomLevel.Overview) inView.endInclusive else (inView.start + inView.endInclusive) / 2
            goal = if (now != null && now in inView.start..lastNow) {
                Goal.Now
            } else {
                Goal.Time(calendar.instantAt(inView.start), isEarlier = now != null && inView.start < now)
            }
        } else if (view == ScheduleView.Calendar && calendar == null) {
            val index = lists.of(state).firstVisibleItemIndex
            if (arrivedAt == state.day to index) return
            val group = state.groupAt(index)
            goal = group?.start?.takeIf { group.id != state.nowGroupId }?.let { Goal.Time(it, isEarlier = false) } ?: Goal.Now
        }
    }

    /** Call this for every [state] before it is laid out. [onShowEarlier] is for a time that the list still hides. */
    fun arrive(state: ScheduleUiState.Content, onShowEarlier: () -> Unit) {
        val goal = goal ?: return
        val calendar = state.calendar
        if (state.searching || (calendar == null) != (target == ScheduleView.List)) return
        if (calendar == null) {
            if (goal is Goal.Time && goal.isEarlier && state.earlier?.shown == false) {
                if (!hasAsked) onShowEarlier()
                hasAsked = true
                return
            }
            val index = when (goal) {
                // Else the button for what is over would be out of view.
                Goal.Now -> state.indexOfNow()?.takeIf { state.earlier?.shown == true } ?: 0
                is Goal.Time -> state.indexAt(goal.time)
            }
            lists.of(state).requestScrollToItem(index)
            arrivedAt = state.day to index
        } else {
            val minute = when (goal) {
                Goal.Now -> calendar.closestToNow?.minus(MINUTES_BEFORE_NOW)
                is Goal.Time -> calendar.minuteAt(goal.time)
            }
            if (minute != null) calendars[state.day].startAt(minute)
        }
        this.goal = null
    }
}
