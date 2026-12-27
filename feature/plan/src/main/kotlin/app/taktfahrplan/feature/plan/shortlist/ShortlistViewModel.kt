package app.taktfahrplan.feature.plan.shortlist

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.taktfahrplan.core.data.PickEditor
import app.taktfahrplan.core.data.PlanRepository
import app.taktfahrplan.core.data.ScheduleRepository
import app.taktfahrplan.core.data.ScreenClock
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.firstLoad
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Plan
import app.taktfahrplan.core.model.PlannedSession
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncState
import app.taktfahrplan.core.model.overlapsWith
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.markdown
import app.taktfahrplan.feature.plan.ShortlistItem
import app.taktfahrplan.feature.plan.shortlistOf
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Goes through the open sessions of one [day], one after the other. */
class ShortlistViewModel(
    private val day: CongressDay,
    private val savedState: SavedStateHandle,
    private val scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    settingsRepository: SettingsRepository,
    clock: ScreenClock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val editor = PickEditor(planRepository)

    private val progress = MutableStateFlow(Progress(savedState.get<ArrayList<String?>>(POSITION)?.let(::positionOf) ?: Position.Start))

    /** Votes and undos reach the plan one after the other, in the order the visitor made them. */
    private val oneAtATime = Mutex()

    /** The votes that [editor] can take back, in its order. */
    private val stored = ArrayDeque<CastVote>()

    /** The texts as last formatted, because the state is derived far more often than they change. */
    @Volatile
    private var lastTexts: CardTexts? = null

    /** The progress with a plan that was read after it, so that the plan has every vote that is no longer waiting. */
    @OptIn(ExperimentalCoroutinesApi::class) // reason: flatMapLatest, a new progress makes the plan before worthless
    private val progressWithPlan: Flow<Pair<Progress, Plan>> =
        progress.flatMapLatest { progress -> planRepository.plan.map { progress to it } }

    internal val uiState: StateFlow<ShortlistUiState> = combine(
        combine(scheduleRepository.sessions, scheduleRepository.rooms, scheduleRepository.firstLoad(), ::Schedule),
        progressWithPlan,
        combine(settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(), editor.lastChange, ::EditState),
        clock.everyMinute(),
    ) { schedule, (progress, plan), edit, now -> derive(schedule, plan.with(progress.waiting), edit, progress, now) }
        .flowOn(dispatcher)
        .onEach { derived -> if (derived.from === progress.value) change { derived.next } }
        .map { it.uiState }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShortlistUiState.Loading)

    private fun change(next: (Progress) -> Progress) {
        progress.value = next(progress.value)
        savedState[POSITION] = progress.value.position.toSaved()
    }

    private fun derive(
        schedule: Schedule,
        plan: Plan,
        edit: EditState,
        progress: Progress,
        now: Instant,
    ): Derived {
        val content = contentOf(schedule, plan, edit, progress, now)
        // Kept from now on, so that an update of the schedule does not put another card in its place.
        val position = content.card?.let { progress.position.copy(card = it.session.id) } ?: progress.position
        return Derived(progress, progress.copy(position = position), schedule.unloaded ?: content)
    }

    private fun contentOf(
        schedule: Schedule,
        plan: Plan,
        edit: EditState,
        progress: Progress,
        now: Instant,
    ): ShortlistUiState.Content {
        val sessions = schedule.sessions
        val position = progress.position
        val shortlist = shortlistOf(day, sessions, plan, now, shown = position.card)
        val ofTopic = shortlist.filter { it.session in position.topic }
        val open = ofTopic.filter { it.isOpen }.map { it.session }
        val (skipped, waiting) = open.partition { it.repeatKey in progress.skipped }
        val card = waiting.find { it.id == position.card } ?: waiting.firstOrNull()
        return ShortlistUiState.Content(
            day = day,
            topic = position.topic,
            openCount = open.size,
            totalCount = ofTopic.size,
            card = card?.let { cardOf(it, sessions, schedule.rooms, plan, now) },
            nextTopic = if (card == null) nextTopicWithOpen(position.topic, shortlist, progress.skipped) else null,
            canUndo = progress.votes.isNotEmpty(),
            failure = edit.lastChange as? PickChange.Failed,
            colorMode = edit.colorMode,
            turn = progress.turn,
            skipped = skipped.mapTo(HashSet()) { it.repeatKey },
        )
    }

    private fun cardOf(session: Session, sessions: List<Session>, rooms: Map<RoomId, Room>, plan: Plan, now: Instant): ShortlistCard {
        val texts = lastTexts?.takeIf { it.abstract == session.abstract && it.description == session.description }
            ?: CardTexts(session).also { lastTexts = it }
        return ShortlistCard(
            session = session,
            room = rooms[session.roomId],
            germanText = texts.german,
            englishText = texts.english,
            overlaps = plan.overlapsWith(session, sessions),
            repeats = sessions
                .filter { it.repeatKey == session.repeatKey && it.id != session.id && !it.cancelled && it.start > now }
                .map { it.start }
                .sorted(),
        )
    }

    /** Loads the schedule after the first attempt failed. */
    fun retry() {
        viewModelScope.launch { scheduleRepository.sync() }
    }

    internal fun selectTopic(topic: Topic) = change { it.copy(position = Position(topic, card = null), turn = it.turn + 1) }

    /** Decides about the session with this [id]. It does not count if it is no longer on the card, as after a double tap. */
    internal fun vote(id: SessionId, vote: Vote) {
        val content = uiState.value as? ShortlistUiState.Content ?: return
        val turn = progress.value.turn + 1
        val session = content.card?.session?.takeIf { it.id == id && content.turn == progress.value.turn }
        if (session == null) {
            change { it.copy(turn = turn) }
            return
        }
        val cast = CastVote(Position(content.topic, id), session, vote, turn)
        if (vote == Vote.Skip) {
            change { it.copy(turn = turn, votes = it.votes + cast, skipped = it.skipped + session.repeatKey) }
            return
        }
        val decision = Decision(cast, isUndone = false)
        change { it.copy(turn = turn, votes = it.votes + cast, waiting = it.waiting + decision) }
        inOrder {
            val isStored = when (vote) {
                Vote.No -> editor.dismiss(session.repeatKey)
                Vote.Maybe -> editor.set(session, PickState.Maybe)
                Vote.Going -> editor.set(session, PickState.Going)
                Vote.Skip -> error("A skipped card has nothing to store")
            }
            if (isStored) {
                stored += cast
                change { it.copy(waiting = it.waiting - decision) }
            } else {
                change { it.copy(votes = it.votes - cast).without(decision, returnTo = cast.position) }
            }
        }
    }

    /** Takes back the last vote and returns to its card. */
    fun undo() {
        val cast = progress.value.votes.lastOrNull() ?: return
        if (cast.vote == Vote.Skip) {
            change {
                it.copy(
                    position = cast.position,
                    turn = it.turn + 1,
                    votes = it.votes - cast,
                    skipped = it.skipped - cast.session.repeatKey,
                )
            }
            return
        }
        val before = progress.value.position
        val decision = Decision(cast, isUndone = true)
        change {
            it.copy(position = cast.position, turn = it.turn + 1, votes = it.votes - cast, waiting = it.waiting + decision)
        }
        inOrder {
            val isUndone = when {
                // It could not be stored.
                cast !in stored -> true
                // A later one could not be undone.
                stored.last() != cast -> false
                else -> editor.undo().also { if (it) stored -= cast }
            }
            if (isUndone) {
                change { it.copy(waiting = it.waiting - decision) }
            } else {
                change {
                    it.copy(votes = (it.votes + cast).sortedBy(CastVote::turn))
                        .without(decision, returnTo = if (it.position == cast.position) before else it.position)
                }
            }
        }
    }

    /** Starts another pass through what was skipped in this topic. Undo goes on with the answers before. */
    internal fun showSkipped() {
        val again = (uiState.value as? ShortlistUiState.Content)?.skipped ?: return
        change {
            it.copy(
                position = it.position.copy(card = null),
                turn = it.turn + 1,
                votes = it.votes.filterNot { cast -> cast.vote == Vote.Skip && cast.session.repeatKey in again },
                skipped = it.skipped - again,
            )
        }
    }

    /** Also runs [block] if the visitor leaves the screen while it waits. */
    private fun inOrder(block: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { oneAtATime.withLock { block() } } }
    }

    fun onFailureShown(failure: PickChange.Failed) = editor.forget(failure)

    private class Schedule(val sessions: List<Session>, val rooms: Map<RoomId, Room>, firstLoad: SyncState?) {
        /** What to show as long as there is nothing to decide about. */
        val unloaded: ShortlistUiState? = when (val error = firstLoad?.error) {
            // A success can arrive before the sessions.
            null -> ShortlistUiState.Loading.takeIf { firstLoad != null || sessions.isEmpty() }
            else -> ShortlistUiState.Offline(error, retrying = firstLoad.running)
        }
    }

    private data class Position(val topic: Topic, val card: SessionId?) {
        companion object {
            val Start = Position(Topic.Start, card = null)
        }
    }

    /** What the visitor did. In one piece, so that no state is derived from half of a change. */
    private data class Progress(
        val position: Position,
        /** See [ShortlistUiState.Content.turn]. */
        val turn: Int = 0,
        /** What undo can take back, in order. */
        val votes: List<CastVote> = emptyList(),
        /** What is not stored yet, in order. The screen goes on without waiting for it. */
        val waiting: List<Decision> = emptyList(),
        /** See [ShortlistUiState.Content.skipped], here of all topics. Not saved, so that a new start asks again. */
        val skipped: Set<String> = emptySet(),
    ) {
        /** After [decision] could not be stored. Another topic chosen since then stays. */
        fun without(decision: Decision, returnTo: Position) = copy(
            position = if (returnTo.topic == position.topic || decision.isUndone) returnTo else position,
            turn = turn + 1,
            waiting = waiting - decision,
        )
    }

    /** A vote on the card at [position]. The [turn] tells votes apart and puts them in order. */
    private data class CastVote(val position: Position, val session: Session, val vote: Vote, val turn: Int)

    /** A vote or its undo. */
    private data class Decision(val cast: CastVote, val isUndone: Boolean)

    /** The [uiState] for the progress it was derived [from], and the progress once that is on screen. */
    private class Derived(val from: Progress, val next: Progress, val uiState: ShortlistUiState)

    private class EditState(val colorMode: ColorMode, val lastChange: PickChange?)

    private class CardTexts(session: Session) {
        val abstract = session.abstract
        val description = session.description
        val german = session.shortTextIn("de")
        val english = session.shortTextIn("en")
    }

    companion object {
        private const val POSITION = "position"

        private fun Position.toSaved(): ArrayList<String?> = arrayListOf(topic.id, card?.value)

        private fun positionOf(saved: List<String?>): Position? {
            val (topicId, card) = saved
            return Topic.all.find { it.id == topicId }?.let { Position(it, card?.let(::SessionId)) }
        }

        /** This plan as it will be once it contains [decisions]. */
        private fun Plan.with(decisions: List<Decision>): Plan = decisions.fold(this) { plan, decision ->
            val session = decision.cast.session
            when {
                decision.isUndone -> plan.copy(picks = plan.picks - session.id, dismissed = plan.dismissed - session.repeatKey)
                decision.cast.vote == Vote.No -> plan.copy(dismissed = plan.dismissed + session.repeatKey)
                else -> {
                    val state = if (decision.cast.vote == Vote.Going) PickState.Going else PickState.Maybe
                    val pick = PlannedSession(session.id, state, session.title, session.start, session.end, place = null)
                    plan.copy(picks = plan.picks + (session.id to pick))
                }
            }
        }

        fun factory(
            day: CongressDay,
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            clock: ScreenClock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ShortlistViewModel(day, createSavedStateHandle(), scheduleRepository, planRepository, settingsRepository, clock)
            }
        }
    }
}

/** The first topic after [topic] that has something open, starting over at the end. One with only [skipped] ones comes last. */
private fun nextTopicWithOpen(topic: Topic, shortlist: List<ShortlistItem>, skipped: Set<String>): Topic? {
    val position = Topic.all.indexOf(topic)
    val others = Topic.all.drop(position + 1) + Topic.all.take(position)
    val (later, open) = shortlist.filter { it.isOpen }.map { it.session }.partition { it.repeatKey in skipped }
    return others.firstOrNull { other -> open.any { it in other } }
        // What this topic has left was skipped too, and is offered already.
        ?: others.takeIf { later.none { it in topic } }?.firstOrNull { other -> later.any { it in other } }
}

/** The abstract, or else the description, for the BCP 47 [language] of the app. Its links are plain text, the card is for deciding. */
private fun Session.shortTextIn(language: String): AnnotatedString? {
    val source = if (abstract.resolve(language) != null) abstract else description
    val text = source.resolve(language) ?: return null
    return markdown(text)
        .flatMapAnnotations { if (it.item is LinkAnnotation) emptyList() else listOf(it) }
        .inLanguage(if (text == source.de) "de" else "en")
}
