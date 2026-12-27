package app.taktfahrplan.feature.plan.importing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.PlanImport
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedMatches
import app.taktfahrplan.core.model.SharedSessions
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.matchedWith
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/** Finds the [shared] sessions in the schedule and puts the selected ones into the plan. */
class ImportViewModel(
    private val shared: SharedSessions,
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    private val planImport: PlanImport,
    private val savedStateHandle: SavedStateHandle,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val choice = MutableStateFlow(savedStateHandle.restoreChoice())
    private val progress = MutableStateFlow(ImportProgress.Choosing)
    private val retrying = MutableStateFlow(false)

    private val found: Flow<Found> = combine(scheduleRepository.sessions, scheduleRepository.rooms) { sessions, rooms ->
        val matches = shared.matchedWith(sessions)
        Found(
            matches = matches.copy(found = matches.found.sortedWith(compareBy({ it.start }, { it.end }, { it.id.value }))),
            rooms = rooms,
            hasSessions = sessions.isNotEmpty(),
        )
    }

    private val content: Flow<ImportUiState> = combine(
        found,
        planRepository.plan,
        scheduleRepository.syncState,
        combine(choice, progress, ::Pair),
        retrying,
    ) { found, plan, sync, (choice, progress), retrying -> stateOf(found, plan, sync, choice, progress, retrying) }
        // What was imported is in the plan before this screen is gone. It would flicker for that moment.
        .runningReduce { last, next ->
            if (last is ImportUiState.Content && next is ImportUiState.Content && next.isBusy) {
                last.copy(progress = next.progress)
            } else {
                next
            }
        }

    internal val uiState: StateFlow<ImportUiState> =
        when {
            shared == SharedSessions.TooLong -> flowOf(ImportUiState.TooLong)
            shared.sessions.isEmpty() -> flowOf(ImportUiState.NothingShared)
            else -> content
        }
            .flowOn(dispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportUiState.Loading)

    private fun stateOf(
        found: Found,
        plan: Plan,
        sync: SyncState,
        choice: ImportChoice,
        progress: ImportProgress,
        retrying: Boolean,
    ): ImportUiState {
        val error = sync.error
        return when {
            // Without a success the sessions are at most what the plan remembers. A success can also arrive before them.
            sync.lastSuccess != null && found.hasSessions -> ImportUiState.Content(
                rows = found.matches.found.map { it.toRow(found.rooms, plan, choice) },
                missing = found.matches.missing.mapNotNull { it.title ?: it.slug ?: it.id?.value },
                omitted = shared.omitted,
                state = choice.state,
                progress = progress,
            )
            error != null -> ImportUiState.Offline(error, retrying = retrying || sync.running)
            else -> ImportUiState.Loading
        }
    }

    /** Loads the schedule. */
    internal fun retry() {
        if (!retrying.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                scheduleRepository.sync()
            } finally {
                retrying.value = false
            }
        }
    }

    internal fun setSelected(id: SessionId, isSelected: Boolean) = change {
        it.copy(deselected = if (isSelected) it.deselected - id else it.deselected + id)
    }

    internal fun setState(state: PickState) = change { it.copy(state = state) }

    private fun change(edit: (ImportChoice) -> ImportChoice) = savedStateHandle.save(choice.updateAndGet(edit))

    /** Puts the selected sessions into the plan, all of them or none. */
    internal fun import() {
        val content = uiState.value as? ImportUiState.Content ?: return
        if (progress.value == ImportProgress.Running || progress.value == ImportProgress.Done) return
        progress.value = ImportProgress.Running
        viewModelScope.launch {
            progress.value = try {
                val selected = content.rows.filter { it.isSelected }.mapTo(HashSet()) { it.id }
                planImport.add(scheduleRepository.sessions.first().filter { it.id in selected }, content.state)
                ImportProgress.Done
            } catch (_: StorageException) {
                ImportProgress.Failed
            }
        }
    }

    internal fun onFailureShown() {
        progress.compareAndSet(ImportProgress.Failed, ImportProgress.Choosing)
    }

    private class Found(val matches: SharedMatches, val rooms: Map<RoomId, Room>, val hasSessions: Boolean)

    companion object {
        /** Builds the ViewModel with the saved state of its navigation entry. */
        fun factory(
            shared: SharedSessions,
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            planImport: PlanImport,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ImportViewModel(shared, scheduleRepository, planRepository, planImport, createSavedStateHandle())
            }
        }
    }
}

private fun Session.toRow(rooms: Map<RoomId, Room>, plan: Plan, choice: ImportChoice): ImportRow {
    val planned = plan.picks[id]?.state
    val isSelected = planned == null && id !in choice.deselected
    return ImportRow(id, title, start, end, rooms[roomId], locationText, recordingPlanned, planned, isSelected)
}

/** What the visitor changed on the screen. */
private data class ImportChoice(
    val deselected: Set<SessionId> = emptySet(),
    // Favourites often overlap.
    val state: PickState = PickState.Maybe,
)

private const val DESELECTED = "deselected"
private const val STATE = "state"

private fun SavedStateHandle.save(choice: ImportChoice) {
    this[DESELECTED] = choice.deselected.map { it.value }.toTypedArray()
    this[STATE] = choice.state.name
}

private fun SavedStateHandle.restoreChoice(): ImportChoice = ImportChoice(
    deselected = get<Array<String>>(DESELECTED).orEmpty().mapTo(HashSet(), ::SessionId),
    state = PickState.entries.find { it.name == get<String>(STATE) } ?: PickState.Maybe,
)
