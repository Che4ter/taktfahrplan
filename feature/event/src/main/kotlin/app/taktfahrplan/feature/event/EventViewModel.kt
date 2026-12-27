package app.taktfahrplan.feature.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.MediaRepository
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.data.SessionWithRoom
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.firstLoad
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Media
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.stateOf
import app.taktfahrplan.core.ui.PickReport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Instant

/** One session in detail, with what the plan says about it. */
class EventViewModel(
    private val sessionId: SessionId,
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    planNews: PlanNewsRepository,
    clock: ScreenClock,
    known: SessionWithRoom? = null,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val picks = PickEditor(planRepository)

    /** The session as last seen. It keeps the screen open when the session leaves the schedule or a cancelled one the plan. */
    @Volatile
    private var lastSeen: Session? = known?.session

    /** Another one than [sessionId] once the host has entered a planned session again. */
    @Volatile
    private var currentId: SessionId = sessionId

    /** The texts as last formatted, because the state is derived far more often than they change. */
    @Volatile
    private var lastTexts: FormattedTexts? = null

    val uiState: StateFlow<EventUiState> = combine(
        combine(
            scheduleRepository.sessions,
            scheduleRepository.rooms,
            mediaRepository.media,
            scheduleRepository.unloadedState(),
            ::Schedule,
        ),
        combine(planRepository.plan, planNews.changes, ::Pair),
        settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(),
        picks.lastChange,
        clock.everyMinute(),
        ::stateOf,
    )
        .flowOn(dispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), known?.let { firstLook(it, settingsRepository.knownSettings.colorMode) } ?: EventUiState.Loading)

    /** Reports the last change after the screen has closed. */
    internal val report = PickReport(picks.lastChange, undo = { picks.undo() }, onShown = picks::forget)

    /** What there is to show before anything is read. The plan and the streams follow a moment later. */
    private fun firstLook(known: SessionWithRoom, colorMode: ColorMode): EventUiState {
        val texts = FormattedTexts(known.session).also { lastTexts = it }
        return EventUiState.Content(
            session = known.session,
            germanTexts = texts.german,
            englishTexts = texts.english,
            room = known.room,
            pick = null,
            media = MediaState.None,
            colorMode = colorMode,
            overlaps = emptyList(),
            repeats = emptyList(),
            lastChange = null,
            change = null,
        )
    }

    init {
        viewModelScope.launch { scheduleRepository.markOpened(sessionId) }
    }

    private fun stateOf(
        schedule: Schedule,
        planWithChanges: Pair<Plan, List<UnseenChange>>,
        colorMode: ColorMode,
        lastChange: PickChange?,
        now: Instant,
    ): EventUiState {
        val (plan, changes) = planWithChanges
        // Both can take place, if the host brings back the first one too.
        if (schedule.sessions.none { it.id == currentId && !it.cancelled }) {
            plan.picks.values.find { it.previousId == currentId }?.let { currentId = it.id }
        }
        val session = schedule.sessions.find { it.id == currentId }?.also { lastSeen = it }
            ?: lastSeen?.copy(cancelled = true)
            ?: return schedule.unloaded ?: EventUiState.NotFound
        val texts = lastTexts?.takeIf { it.abstract == session.abstract && it.description == session.description }
            ?: FormattedTexts(session).also { lastTexts = it }
        return EventUiState.Content(
            session = session,
            germanTexts = texts.german,
            englishTexts = texts.english,
            room = schedule.rooms[session.roomId],
            pick = plan.picks[session.id]?.state,
            media = schedule.media.stateOf(session, now),
            change = changes.find { it.id == session.id },
            colorMode = colorMode,
            overlaps = overlapsOf(session, schedule.sessions, plan),
            repeats = repeatsOf(session, schedule.sessions, now),
            lastChange = lastChange,
        )
    }

    /** Plans the session as [state], or takes it out of the plan if it already is. */
    fun togglePick(state: PickState) {
        val session = lastSeen ?: return
        viewModelScope.launch { picks.toggle(session, state) }
    }

    /** Loads the schedule after the first attempt failed. */
    fun retry() {
        viewModelScope.launch { scheduleRepository.sync() }
    }

    fun undo() {
        viewModelScope.launch { picks.undo() }
    }

    fun onChangeShown(change: PickChange) = picks.forget(change)

    private class Schedule(
        val sessions: List<Session>,
        val rooms: Map<RoomId, Room>,
        val media: Media,
        /** What to show instead of an unknown session as long as there is no schedule. */
        val unloaded: EventUiState?,
    )

    private class FormattedTexts(session: Session) {
        val abstract = session.abstract
        val description = session.description
        val german = session.textsIn("de")
        val english = session.textsIn("en")
    }

    companion object {
        fun factory(
            sessionId: SessionId,
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            mediaRepository: MediaRepository,
            planNews: PlanNewsRepository,
            clock: ScreenClock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val known = scheduleRepository.knownSession(sessionId)
                EventViewModel(
                    sessionId, scheduleRepository, planRepository, settingsRepository, mediaRepository, planNews, clock, known,
                )
            }
        }
    }
}

private const val MAX_REPEATS = 4

/** Without any schedule yet, nobody can say what is in it. `null` as soon as there is one. */
private fun ScheduleRepository.unloadedState(): Flow<EventUiState?> = firstLoad().map { load ->
    val error = load?.error
    when {
        load == null -> null
        error == null -> EventUiState.Loading
        else -> EventUiState.NotLoaded(error, load.running)
    }
}

/** Picks count with the current times of their sessions, not with those the plan remembers. */
private fun overlapsOf(session: Session, sessions: List<Session>, plan: Plan): List<Overlap> {
    if (session.cancelled) return emptyList()
    val picked = sessions.filter {
        it.id != session.id && !it.cancelled &&
            plan.picks[it.id]?.state.let { state -> state == PickState.Going || state == PickState.Maybe }
    }
    return (picked.map { Overlap(it.id, it.title, it.start, it.end) } + plan.own.map { Overlap(null, it.title, it.start, it.end) })
        .filter { it.start < session.end && session.start < it.end }
        .sortedWith(compareBy({ it.start }, { it.end }))
}

private fun repeatsOf(session: Session, sessions: List<Session>, now: Instant): List<Session> =
    sessions
        .filter { it.repeatKey == session.repeatKey && it.id != session.id && !it.cancelled && it.start > now }
        .sortedBy { it.start }
        .take(MAX_REPEATS)
