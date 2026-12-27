package app.taktfahrplan.feature.now

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.PositionRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.data.endPickHint
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.UnseenChange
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STOP_TIMEOUT_MILLIS = 5_000L
private const val FREE_TIME = "free_time"
private const val KINDS = "kinds"

/** What to leave for next, and what to join until then. [dispatcher] is where the latter is worked out. */
class NowViewModel(
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    private val positionRepository: PositionRepository,
    private val settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    planNews: PlanNewsRepository,
    whatsNext: WhatsNext,
    private val clock: ScreenClock,
    private val savedStateHandle: SavedStateHandle,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val input = MutableStateFlow(savedStateHandle.restoreInput())
    private val refreshing = MutableStateFlow(false)
    private val roomNotSaved = MutableStateFlow(false)
    private val picks = PickEditor(planRepository)

    private val shown: Flow<NowUiState> = combine(
        combine(whatsNext.moments, planNews.changes, ::Pair),
        combine(positionRepository.recentRooms, mediaRepository.media, ::Pair),
        settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(),
        scheduleRepository.syncState,
        input,
    ) { (moment, changes), (recentRooms, media), colorMode, sync, input ->
        Sources(moment, changes, recentRooms, media, colorMode, sync, input)
    }
        // While one state is built, only the latest sources wait.
        .conflate()
        .map { it.toUiState() }
        .flowOn(dispatcher)

    internal val uiState: StateFlow<NowUiState> =
        combine(shown, refreshing, picks.lastChange, roomNotSaved) { state, refreshing, lastChange, roomNotSaved ->
            when (state) {
                is NowUiState.Content -> state.copy(lastChange = lastChange, roomNotSaved = roomNotSaved)
                is NowUiState.Offline -> state.copy(retrying = refreshing || state.retrying)
                NowUiState.Loading -> state
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), NowUiState.Loading)

    /** Whether [state] is of the current minute, as far as it depends on the time. */
    internal fun isCurrent(state: NowUiState): Boolean =
        state !is NowUiState.Content || state.now == clock.now().startOfMinute()

    internal fun setFreeTime(freeTime: FreeTime) = change { it.copy(freeTime = freeTime) }

    internal fun toggleKind(kind: SessionKind) =
        change { it.copy(kinds = if (kind in it.kinds) it.kinds - kind else it.kinds + kind) }

    internal fun resetKinds() = change { it.copy(kinds = emptySet()) }

    private fun change(edit: (NowInput) -> NowInput) = savedStateHandle.save(input.updateAndGet(edit))

    /** Stores that the visitor is in this room. */
    internal fun setRoom(id: RoomId) {
        viewModelScope.launch {
            roomNotSaved.value = try {
                positionRepository.setRoom(id)
                false
            } catch (_: StorageException) {
                true
            }
        }
    }

    internal fun onRoomNotSavedShown() {
        roomNotSaved.value = false
    }

    /** Loads the schedule after the first attempt failed. */
    internal fun retry() {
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

    /** Turns down the session and its repeats, which also takes it out of the plan. */
    internal fun turnDown(id: SessionId) = edit(id) { turnDown(it) }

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

    companion object {
        /** Builds the ViewModel with the saved state of its navigation entry. */
        fun factory(
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            positionRepository: PositionRepository,
            settingsRepository: SettingsRepository,
            mediaRepository: MediaRepository,
            planNews: PlanNewsRepository,
            whatsNext: WhatsNext,
            clock: ScreenClock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                NowViewModel(
                    scheduleRepository,
                    planRepository,
                    positionRepository,
                    settingsRepository,
                    mediaRepository,
                    planNews,
                    whatsNext,
                    clock,
                    createSavedStateHandle(),
                )
            }
        }
    }
}

private class Sources(
    val moment: Moment,
    val changes: List<UnseenChange>,
    val recentRooms: List<RoomId>,
    val media: Media,
    val colorMode: ColorMode,
    val sync: SyncState,
    val input: NowInput,
) {
    fun toUiState(): NowUiState {
        val outlook = moment.outlook
        val content = contentOf(moment, changes.associateBy { it.id }, recentRooms, colorMode, input)
            .let { it.withStreams(liveStreamsOf(outlook, media, it.now)) }
        val error = sync.error
        return when {
            // Without a success the sessions are at most what the plan remembers. A success can also arrive before them.
            sync.lastSuccess != null && outlook.sessions.isNotEmpty() -> content
            // Nothing to join yet, and the date is known without a schedule.
            content.phase != Phase.During -> content
            error != null -> NowUiState.Offline(error, retrying = sync.running)
            else -> NowUiState.Loading
        }
    }
}

/** Enums are saved by name, because their position changes with a new entry. */
private fun SavedStateHandle.save(input: NowInput) {
    this[FREE_TIME] = input.freeTime.name
    this[KINDS] = input.kinds.map { it.name }.toTypedArray()
}

private fun SavedStateHandle.restoreInput(): NowInput {
    val kinds = get<Array<String>>(KINDS).orEmpty()
    return NowInput(
        freeTime = FreeTime.entries.find { it.name == get<String>(FREE_TIME) } ?: FreeTime.UntilNext,
        kinds = SessionKind.entries.filterTo(LinkedHashSet()) { it.name in kinds },
    )
}
