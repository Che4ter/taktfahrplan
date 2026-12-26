package app.taktfahrplan.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.everyMinute
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** The picked sessions of all days. */
class PlanViewModel(
    scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    settingsRepository: SettingsRepository,
    clock: Clock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val picks = PickEditor(planRepository)

    val uiState: StateFlow<PlanUiState> = combine(
        combine(scheduleRepository.sessions, scheduleRepository.rooms, ::Pair),
        planRepository.plan,
        settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(),
        picks.lastChange,
        clock.everyMinute(),
        ::contentOf,
    )
        .flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState.Loading)

    private fun contentOf(
        schedule: Pair<List<Session>, Map<RoomId, Room>>,
        plan: Plan,
        colorMode: ColorMode,
        lastChange: PickChange?,
        now: Instant,
    ): PlanUiState {
        val (sessions, rooms) = schedule
        val (watchLater, attending) = sessions
            .mapNotNull { session -> plan.picks[session.id]?.let { PlannedEvent(session, rooms[session.roomId], it.state) } }
            .sortedWith(compareBy({ it.session.start }, { it.session.end }, { it.session.id.value }))
            .partition { it.pick == PickState.WatchLater }
        val days = attending.groupBy { dayStartOf(it.session.start) }
            .map { (start, events) -> PlanDay(start, isPast = now >= start + 1.days, events) }
        return PlanUiState.Content(days, watchLater, colorMode, lastChange)
    }

    fun removePick(id: SessionId) {
        viewModelScope.launch { picks.remove(id) }
    }

    fun undo() {
        viewModelScope.launch { picks.undo() }
    }

    fun onChangeShown(change: PickChange) = picks.forget(change)

    companion object {
        fun factory(
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            clock: Clock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { PlanViewModel(scheduleRepository, planRepository, settingsRepository, clock) }
        }
    }
}

/** Goes on beyond the congress, so that a pick outside of it is not lost. The clocks do not change around that time. */
private fun dayStartOf(instant: Instant): Instant {
    val first = CongressDay.Day1.start
    return first + floor((instant - first) / 1.days).days
}
