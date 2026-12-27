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
import app.taktfahrplan.core.data.endPickHint
import app.taktfahrplan.core.data.firstLoad
import app.taktfahrplan.core.model.ChosenDay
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
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.chosenAt
import app.taktfahrplan.core.model.dayAt
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.plannedDays
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    private val settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    private val planNews: PlanNewsRepository,
    /** Reads a file the first time, so it is only called in the background. */
    private val measuredWalks: () -> MeasuredWalks,
    private val clock: ScreenClock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val editor = PickEditor(planRepository)
    private val chosenDay = MutableStateFlow(savedState.chosenDay())

    val uiState: StateFlow<PlanUiState> = combine(
        combine(
            scheduleRepository.sessions,
            scheduleRepository.rooms,
            mediaRepository.media,
            scheduleRepository.firstLoad(),
            ::Schedule,
        ),
        combine(planRepository.plan, planNews.changes, ::Pair),
        combine(settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(), editor.lastChange, ::Pair),
        chosenDay,
        clock.everyMinute(),
        ::contentOf,
    )
        .flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState.Loading)

    private fun contentOf(
        schedule: Schedule,
        planWithChanges: Pair<Plan, List<UnseenChange>>,
        screen: Pair<ColorMode, PickChange?>,
        chosenDay: ChosenDay?,
        now: Instant,
    ): PlanUiState.Content {
        val sessions = schedule.sessions
        val rooms = schedule.rooms
        val (plan, changes) = planWithChanges
        val changesById = changes.associateBy { it.id }
        val (colorMode, lastChange) = screen
        val day = chosenDay.dayAt(now)
        val rows = rowsOf(day, sessions, rooms, plan, measuredWalks(), now, changesById)
        return PlanUiState.Content(
            day = day,
            plannedDays = plan.plannedDays(),
            changes = changes.mapNotNull { change ->
                sessions.find { it.id == change.id }?.let {
                    PlannedEvent(it, rooms[it.roomId], plan.picks[it.id]?.state, change)
                }
            },
            openCount = shortlistOf(day, sessions, plan, now).count { it.isOpen },
            conflictCount = rows.count { it is PlanRow.Conflict && it.resolution != null },
            rows = rows,
            watchLater = watchLaterOf(sessions, rooms, plan, schedule.media, now, changesById),
            rooms = rooms.values.sortedWith(compareBy({ !it.isMainStage }, { it.name })),
            newEntryStart = newEntryStart(day, now),
            colorMode = colorMode,
            lastChange = lastChange,
            noSchedule = schedule.missing,
        )
    }

    /** Loads the schedule after the first attempt failed. */
    fun retry() {
        viewModelScope.launch { scheduleRepository.sync() }
    }

    fun selectDay(day: CongressDay) {
        val chosen = day.chosenAt(clock.now())
        chosenDay.value = chosen
        savedState[DAY] = chosen?.day?.name
        savedState[DAY_UNTIL] = chosen?.until?.toEpochMilliseconds()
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
        viewModelScope.launch { editor.attempt { planNews.markSeen(changes) } }
    }

    private fun edit(change: suspend PickEditor.() -> Unit) {
        viewModelScope.launch { editor.change() }
    }

    fun endPickHint() {
        viewModelScope.launch { settingsRepository.endPickHint() }
    }

    fun onChangeShown(change: PickChange) = editor.forget(change)

    private class Schedule(
        val sessions: List<Session>,
        val rooms: Map<RoomId, Room>,
        val media: Media,
        firstLoad: SyncState?,
    ) {
        /** `null` once there is a schedule. */
        val missing: NoSchedule? = firstLoad?.error?.let { NoSchedule.Failed(it, retrying = firstLoad.running) }
            // A success can arrive before the sessions.
            ?: NoSchedule.Loading.takeIf { firstLoad != null || sessions.isEmpty() }
    }

    companion object {
        // Older versions of the app saved another type as "day".
        private const val DAY = "chosen_day"
        private const val DAY_UNTIL = "chosen_day_until"

        private fun SavedStateHandle.chosenDay(): ChosenDay? {
            val day = CongressDay.entries.find { it.name == get<String>(DAY) } ?: return null
            return get<Long>(DAY_UNTIL)?.let { ChosenDay(day, Instant.fromEpochMilliseconds(it)) }
        }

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
