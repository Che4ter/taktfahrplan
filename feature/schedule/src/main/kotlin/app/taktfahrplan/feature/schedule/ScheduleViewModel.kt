package app.taktfahrplan.feature.schedule

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.endPickHint
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.ScheduleView
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.chosenAt
import app.taktfahrplan.core.model.congressDayOf
import app.taktfahrplan.core.model.dayAt
import app.taktfahrplan.core.model.nextDayChange
import app.taktfahrplan.core.model.prepareSearch
import app.taktfahrplan.feature.schedule.calendar.CalendarDay
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STOP_TIMEOUT_MILLIS = 5_000L

/** The schedule as a calendar or a list. [dispatcher] is where both are filtered and arranged. */
class ScheduleViewModel(
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    private val settingsRepository: SettingsRepository,
    planNews: PlanNewsRepository,
    private val clock: ScreenClock,
    private val savedStateHandle: SavedStateHandle,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val input = MutableStateFlow(savedStateHandle.restoreInput())
    private val refreshing = MutableStateFlow(false)
    private val picks = PickEditor(planRepository)

    /** Counts over the stored one, so that the view changes even if the device cannot store it. */
    private val chosenView = MutableStateFlow<ScheduleView?>(null)
    private val shownSettings = combine(settingsRepository.settings, chosenView) { settings, chosen ->
        settings.copy(scheduleView = chosen ?: settings.scheduleView)
    }.distinctUntilChanged()

    private val shown: Flow<ScheduleUiState> = combine(
        combine(
            scheduleRepository.sessions,
            scheduleRepository.rooms,
            planNews.changes,
            scheduleRepository.newSessions,
        ) { sessions, rooms, changes, added -> Schedule(sessions, rooms, changes.associateBy { it.id }, added) },
        planRepository.plan,
        shownSettings,
        scheduleRepository.syncState,
        combine(input, clock.everyMinute(), ::Pair),
    ) { schedule, plan, settings, sync, (input, now) -> Sources(schedule, plan, settings, sync, now, input) }
        // While one state is built, only the latest sources wait.
        .conflate()
        .map { it.toUiState() }
        .reusingCalendar()
        .flowOn(dispatcher)

    internal val uiState: StateFlow<ScheduleUiState> =
        combine(shown, refreshing, picks.lastChange, settingsRepository.settings) { state, refreshing, lastChange, settings ->
            when (state) {
                is ScheduleUiState.Content ->
                    state.copy(refreshing = refreshing, lastChange = lastChange, hint = settings.hintFor(state))
                is ScheduleUiState.Offline -> state.copy(retrying = refreshing || state.retrying)
                ScheduleUiState.Loading -> state
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ScheduleUiState.Loading)

    /** Shows [day]. Another day clears the start window, which was meant for the day before. */
    internal fun selectDay(day: CongressDay) = change {
        val now = clock.now()
        val chosen = it.copy(day = day.chosenAt(now))
        if (day == it.day.dayAt(now)) chosen else chosen.withoutStartWindow()
    }

    /** Follows the date again, without anything that could hide the running sessions. Does nothing outside the congress. */
    internal fun showNow() {
        if (congressDayOf(clock.now()) == null) return
        change { it.withoutStartWindow().run { copy(day = null, filter = filter.copy(query = "")) } }
    }

    /** The search field also calls this with its empty [query] when it opens, so the texts are ready for the first letter. */
    internal fun search(query: String) {
        if (query.isEmpty()) prepareSearch()
        change { it.copy(filter = it.filter.copy(query = query)) }
    }

    private fun prepareSearch() {
        viewModelScope.launch(dispatcher) { scheduleRepository.sessions.first().prepareSearch(scheduleRepository.rooms.first()) }
    }

    internal fun toggleKind(kind: SessionKind) =
        change { it.copy(filter = it.filter.copy(kinds = it.filter.kinds.toggled(kind))) }

    internal fun toggleTrack(track: Track) =
        change { it.copy(filter = it.filter.copy(tracks = it.filter.tracks.toggled(track))) }

    /** Takes everything from [filter] except the query. With [followsNow] the start window is always the next two hours. */
    internal fun setFilter(filter: ScheduleFilter, followsNow: Boolean = false) = change {
        val window = if (followsNow) StartWindow.Any else filter.startWindow
        it.copy(
            filter = filter.with(window).copy(query = it.filter.query),
            followsNow = followsNow,
            startWindowUntil = nextDayChange(clock.now()).takeIf { followsNow || window != StartWindow.Any },
        )
    }

    internal fun resetFilter() = setFilter(ScheduleFilter())

    internal fun expandGroup(id: String) = change { it.copy(expandedGroups = it.expandedGroups + id) }

    /** Shows [view] now and the next time the app starts. */
    internal fun setView(view: ScheduleView) {
        chosenView.value = view
        store { it.copy(scheduleView = view) }
    }

    /** Unfolds a hall of the calendar, or folds it again. */
    internal fun toggleHall(group: CalendarGroup) = change { it.copy(unfolded = it.unfolded.toggled(group)) }

    internal fun toggleEarlier() = change { it.copy(showEarlier = !it.showEarlier) }

    internal fun setColorMode(mode: ColorMode) = store { it.copy(colorMode = mode) }

    private fun store(edit: (Settings) -> Settings) {
        viewModelScope.launch { picks.attempt { settingsRepository.update(edit) } }
    }

    /** Loads the current schedule. */
    internal fun refresh() {
        if (!refreshing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                scheduleRepository.sync()
            } finally {
                refreshing.value = false
            }
        }
    }

    /** Plans the session as [pick], or removes it from the plan if that is `null`. */
    internal fun setPick(id: SessionId, pick: PickState?) = edit(id) { set(it, pick) }

    /** Turns down the session and its repeats, which also takes it out of the plan, or shows them again. */
    internal fun setTurnedDown(id: SessionId, turnedDown: Boolean) = edit(id) { if (turnedDown) turnDown(it) else showAgain(it) }

    private fun edit(id: SessionId, change: suspend PickEditor.(Session) -> Unit) {
        // Leaving the screen does not take back what the visitor just did.
        viewModelScope.launch {
            withContext(NonCancellable) { scheduleRepository.session(id).first()?.let { picks.change(it) } }
        }
    }

    internal fun endPickHint() {
        viewModelScope.launch { settingsRepository.endPickHint() }
    }

    internal fun undo() {
        viewModelScope.launch { picks.undo() }
    }

    internal fun onChangeShown(change: PickChange) = picks.forget(change)

    private fun change(edit: (ScheduleInput) -> ScheduleInput) =
        savedStateHandle.save(input.updateAndGet { edit(it.at(clock.now())) })

    companion object {
        /** Builds the ViewModel with the saved state of its navigation entry. */
        fun factory(
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            planNews: PlanNewsRepository,
            clock: ScreenClock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ScheduleViewModel(
                    scheduleRepository,
                    planRepository,
                    settingsRepository,
                    planNews,
                    clock,
                    createSavedStateHandle(),
                )
            }
        }
    }
}

/** Most of the calendar stays the same from one state to the next, and whoever sees the same instance need not look at it. */
private fun Flow<ScheduleUiState>.reusingCalendar(): Flow<ScheduleUiState> = flow {
    var last: CalendarDay? = null
    collect { state ->
        val calendar = (state as? ScheduleUiState.Content)?.calendar
        if (calendar == null) {
            emit(state)
        } else {
            val reused = calendar.reusing(last)
            last = reused
            emit(state.copy(calendar = reused))
        }
    }
}

private fun Settings.hintFor(state: ScheduleUiState.Content): PickHint? = when {
    pickHintShown -> null
    state.calendar == null -> PickHint.Swipe
    else -> PickHint.LongPress
}

private class Sources(
    val schedule: Schedule,
    val plan: Plan,
    val settings: Settings,
    val sync: SyncState,
    val now: Instant,
    val input: ScheduleInput,
) {
    fun toUiState(): ScheduleUiState {
        val error = sync.error
        return when {
            // Without a success the sessions are at most what the plan remembers. A success can also arrive before them.
            sync.lastSuccess != null && schedule.sessions.isNotEmpty() -> contentOf(schedule, plan, settings, sync, now, input.at(now))
            error != null -> ScheduleUiState.Offline(error, retrying = sync.running)
            else -> ScheduleUiState.Loading
        }
    }
}

internal fun <T> Set<T>.toggled(element: T): Set<T> = if (element in this) this - element else this + element
