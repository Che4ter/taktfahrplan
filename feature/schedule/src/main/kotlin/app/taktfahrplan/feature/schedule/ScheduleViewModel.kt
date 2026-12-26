package app.taktfahrplan.feature.schedule

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PlanSnapshot
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.congressDayOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val STOP_TIMEOUT_MILLIS = 5_000L
private const val MILLIS_PER_MINUTE = 60_000L

/** The schedule as a list. [dispatcher] is where the list is filtered and grouped. */
class ScheduleViewModel(
    private val scheduleRepository: ScheduleRepository,
    private val planRepository: PlanRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: Clock,
    private val savedStateHandle: SavedStateHandle,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val input = MutableStateFlow(savedStateHandle.restoreInput())
    private val refreshing = MutableStateFlow(false)
    private val lastChange = MutableStateFlow<PlanEdit?>(null)
    private val oneChangeAtATime = Mutex()
    private var changeCount = 0L

    private val shown: Flow<ScheduleUiState> = combine(
        combine(scheduleRepository.sessions, scheduleRepository.rooms, ::Schedule),
        planRepository.plan,
        settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(),
        scheduleRepository.syncState,
        combine(input, everyMinute(), ::Pair),
    ) { schedule, plan, colorMode, sync, (input, now) -> Sources(schedule, plan, colorMode, sync, now, input) }
        // While one state is built, only the latest sources wait.
        .conflate()
        .map { it.toUiState() }
        .flowOn(dispatcher)

    internal val uiState: StateFlow<ScheduleUiState> =
        combine(shown, refreshing, lastChange, planRepository.plan) { state, refreshing, change, plan ->
            when (state) {
                is ScheduleUiState.Content -> state.copy(
                    refreshing = refreshing,
                    // Undo brings back the whole plan, so it is over once the plan changed elsewhere.
                    message = change?.takeIf { it.after == plan }?.message,
                )
                is ScheduleUiState.Offline -> state.copy(retrying = refreshing || state.retrying)
                ScheduleUiState.Loading -> state
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ScheduleUiState.Loading)

    /** Shows [day]. Another day clears the start window, which was meant for the day before. */
    internal fun selectDay(day: CongressDay) = change {
        val shownDay = it.day ?: nearestCongressDay(clock.now())
        if (day == shownDay) it.copy(day = day) else it.copy(day = day).withoutStartWindow()
    }

    /** Follows the date again, without anything that could hide the running sessions. Does nothing outside the congress. */
    internal fun showNow() {
        if (congressDayOf(clock.now()) == null) return
        change { it.withoutStartWindow().run { copy(day = null, filter = filter.copy(query = "")) } }
    }

    private fun ScheduleInput.withoutStartWindow() = copy(filter = filter.with(StartWindow.Any), followsNow = false)

    internal fun search(query: String) = change { it.copy(filter = it.filter.copy(query = query)) }

    internal fun toggleKind(kind: SessionKind) =
        change { it.copy(filter = it.filter.copy(kinds = it.filter.kinds.toggled(kind))) }

    internal fun toggleTrack(track: Track) =
        change { it.copy(filter = it.filter.copy(tracks = it.filter.tracks.toggled(track))) }

    /** Takes everything from [filter] except the query. With [followsNow] the start window is always the next two hours. */
    internal fun setFilter(filter: ScheduleFilter, followsNow: Boolean = false) = change {
        val window = if (followsNow) StartWindow.Any else filter.startWindow
        it.copy(filter = filter.with(window).copy(query = it.filter.query), followsNow = followsNow)
    }

    internal fun resetFilter() = setFilter(ScheduleFilter())

    internal fun expandGroup(id: String) = change { it.copy(expandedGroups = it.expandedGroups + id) }

    internal fun toggleEarlier() = change { it.copy(showEarlier = !it.showEarlier) }

    internal fun setColorMode(mode: ColorMode) {
        viewModelScope.launch { settingsRepository.update { it.copy(colorMode = mode) } }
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

    /** Plans the session, or removes it from the plan whatever its pick was. */
    internal fun togglePick(id: SessionId) =
        changePick(id) { plan -> if (id in plan.picks) null else PickState.Going }

    internal fun setPick(id: SessionId, pick: PickState?) = changePick(id) { pick }

    private fun changePick(id: SessionId, pickOf: (Plan) -> PickState?) {
        viewModelScope.launch {
            oneChangeAtATime.withLock {
                val before = planRepository.snapshot()
                val pick = pickOf(before.plan)
                planRepository.setPick(id, pick)
                val after = planRepository.snapshot().plan
                if (after == before.plan) return@withLock
                lastChange.value = PlanEdit(PlanMessage(++changeCount, pick), before, after)
            }
        }
    }

    /** Takes back the change that [message] is about. */
    internal fun undo(message: PlanMessage) {
        viewModelScope.launch {
            oneChangeAtATime.withLock {
                val change = lastChange.value?.takeIf { it.message == message } ?: return@withLock
                lastChange.value = null
                if (change.after == planRepository.snapshot().plan) planRepository.restore(change.before)
            }
        }
    }

    /** The visitor has seen [message], so it does not come back. */
    internal fun messageShown(message: PlanMessage) = lastChange.update { if (it?.message == message) null else it }

    private fun change(edit: (ScheduleInput) -> ScheduleInput) = savedStateHandle.save(input.updateAndGet(edit))

    /** Now and at the start of each minute, as long as someone collects it. */
    private fun everyMinute(): Flow<Instant> = flow {
        while (true) {
            val now = clock.now()
            emit(now)
            delay((MILLIS_PER_MINUTE - now.toEpochMilliseconds() % MILLIS_PER_MINUTE).milliseconds)
        }
    }

    private class PlanEdit(val message: PlanMessage, val before: PlanSnapshot, val after: Plan)

    companion object {
        /** Builds the ViewModel with the saved state of its navigation entry. */
        fun factory(
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            clock: Clock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ScheduleViewModel(
                    scheduleRepository,
                    planRepository,
                    settingsRepository,
                    clock,
                    createSavedStateHandle(),
                )
            }
        }
    }
}

private class Sources(
    val schedule: Schedule,
    val plan: Plan,
    val colorMode: ColorMode,
    val sync: SyncState,
    val now: Instant,
    val input: ScheduleInput,
) {
    fun toUiState(): ScheduleUiState {
        val error = sync.error
        return when {
            // Without a schedule the sessions are at most what the plan remembers.
            sync.lastSuccess != null -> contentOf(schedule, plan, colorMode, sync, now, input)
            error != null -> ScheduleUiState.Offline(error, retrying = sync.running)
            else -> ScheduleUiState.Loading
        }
    }
}

internal fun <T> Set<T>.toggled(element: T): Set<T> = if (element in this) this - element else this + element
