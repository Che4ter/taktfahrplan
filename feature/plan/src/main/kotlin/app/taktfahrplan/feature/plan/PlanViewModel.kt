package app.taktfahrplan.feature.plan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.data.endPickHint
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.MeasuredWalks
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.nearestCongressDay
import kotlin.time.Instant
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

/** The visitor's plan for one day, with its conflicts, walks and gaps. */
class PlanViewModel(
    private val savedState: SavedStateHandle,
    scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    private val settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    private val planNews: PlanNewsRepository,
    /** Reads a file the first time, so it is only called in the background. */
    private val measuredWalks: () -> MeasuredWalks,
    clock: ScreenClock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val editor = PickEditor(planRepository)

    val uiState: StateFlow<PlanUiState> = combine(
        combine(scheduleRepository.sessions, scheduleRepository.rooms, mediaRepository.media, ::Triple),
        combine(planRepository.plan, planNews.changes, ::Pair),
        combine(settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(), editor.lastChange, ::Pair),
        savedState.getStateFlow<CongressDay?>(DAY, null),
        clock.everyMinute(),
        ::contentOf,
    )
        .flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState.Loading)

    private fun contentOf(
        schedule: Triple<List<Session>, Map<RoomId, Room>, Media>,
        planWithChanges: Pair<Plan, List<UnseenChange>>,
        screen: Pair<ColorMode, PickChange?>,
        selectedDay: CongressDay?,
        now: Instant,
    ): PlanUiState {
        val (sessions, rooms, media) = schedule
        val (plan, changes) = planWithChanges
        val changesById = changes.associateBy { it.id }
        val (colorMode, lastChange) = screen
        val day = selectedDay ?: nearestCongressDay(now)
        val rows = rowsOf(day, sessions, rooms, plan, measuredWalks(), now, changesById)
        return PlanUiState.Content(
            day = day,
            changes = changes.mapNotNull { change ->
                sessions.find { it.id == change.id }?.let {
                    PlannedEvent(it, rooms[it.roomId], plan.picks[it.id]?.state, change)
                }
            },
            openCount = shortlistOf(day, sessions, plan, now).count { it.isOpen },
            conflictCount = rows.count { it is PlanRow.Conflict && it.resolution != null },
            rows = rows,
            watchLater = watchLaterOf(sessions, rooms, plan, media, now, changesById),
            rooms = rooms.values.sortedWith(compareBy({ !it.isMainStage }, { it.name })),
            newEntryStart = newEntryStart(day, now),
            colorMode = colorMode,
            lastChange = lastChange,
        )
    }

    fun selectDay(day: CongressDay) {
        savedState[DAY] = day
    }

    /** Plans [session] as [pick], or removes it from the plan if that is `null`. */
    fun setPick(session: Session, pick: PickState?) = edit { set(session, pick) }

    /** Turns down [session] and its repeats. */
    fun turnDown(session: Session) = edit { turnDown(session) }

    fun removePick(id: SessionId) = edit { remove(id) }

    fun applySuggestion(suggestion: PlanSuggestion) = edit { apply(suggestion) }

    /** Adds [item], or changes the own entry with the same ID. */
    fun saveOwn(item: PlanItem.Own) = edit { saveOwn(item) }

    fun deleteOwn(id: Long) = edit { deleteOwn(id) }

    fun undo() = edit { undo() }

    /** Lets go of the [changes] that the visitor has read. */
    fun onChangesSeen(changes: List<UnseenChange>) {
        viewModelScope.launch {
            try {
                planNews.markSeen(changes)
            } catch (_: StorageException) {
                // They stay on the screen, which shows it.
            }
        }
    }

    private fun edit(change: suspend PickEditor.() -> Unit) {
        viewModelScope.launch { editor.change() }
    }

    fun endPickHint() {
        viewModelScope.launch { settingsRepository.endPickHint() }
    }

    fun onChangeShown(change: PickChange) = editor.forget(change)

    companion object {
        private const val DAY = "day"

        fun factory(
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            mediaRepository: MediaRepository,
            planNews: PlanNewsRepository,
            measuredWalks: () -> MeasuredWalks,
            clock: ScreenClock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PlanViewModel(
                    savedState = createSavedStateHandle(),
                    scheduleRepository = scheduleRepository,
                    planRepository = planRepository,
                    settingsRepository = settingsRepository,
                    mediaRepository = mediaRepository,
                    planNews = planNews,
                    measuredWalks = measuredWalks,
                    clock = clock,
                )
            }
        }
    }
}
