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
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.markdown
import app.taktfahrplan.feature.plan.ShortlistItem
import app.taktfahrplan.feature.plan.shortlistOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** Goes through the open sessions of one [day], one after the other. */
class ShortlistViewModel(
    private val day: CongressDay,
    private val savedState: SavedStateHandle,
    scheduleRepository: ScheduleRepository,
    planRepository: PlanRepository,
    settingsRepository: SettingsRepository,
    clock: Clock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val editor = PickEditor(planRepository)

    /** What the visitor has voted on since the screen was opened, so that undo can return there. */
    private val voted = ArrayDeque<Position>()

    /** The undo under way, or the vote until the plan shows it. */
    private var changing: Job? = null

    /** The texts as last formatted, because the state is derived far more often than they change. */
    @Volatile
    private var lastTexts: CardTexts? = null

    val uiState: StateFlow<ShortlistUiState> = combine(
        combine(scheduleRepository.sessions, scheduleRepository.rooms, ::Pair),
        planRepository.plan,
        combine(
            settingsRepository.settings.map { it.colorMode }.distinctUntilChanged(),
            editor.lastChange,
            editor.canUndo,
            ::EditState,
        ),
        savedState.getStateFlow(PLACE, Place(Position.Start).toSaved()).map(::placeOf),
        clock.everyMinute(),
    ) { schedule, plan, edit, place, now -> derive(schedule, plan, edit, place, now) }
        .flowOn(dispatcher)
        .onEach { if (it.from == place) place = it.shown }
        .map { it.content }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShortlistUiState.Loading)

    /** Where the visitor is. In one piece, so that no state is derived from half of a change. */
    private var place: Place
        get() = savedState.get<ArrayList<String?>>(PLACE)?.let(::placeOf) ?: Place(Position.Start)
        set(value) {
            savedState[PLACE] = value.toSaved()
        }

    /** Goes to the card to return to as soon as [plan] has it open again, and stays at the current one until then. */
    private fun derive(
        schedule: Pair<List<Session>, Map<RoomId, Room>>,
        plan: Plan,
        edit: EditState,
        place: Place,
        now: Instant,
    ): Derived {
        fun contentAt(position: Position) = contentOf(schedule, plan, edit, position, now)
        val returned = place.returnTo?.let { target -> contentAt(target).takeIf { it.card?.session?.id == target.card } }
        if (returned != null) return Derived(place, Place(place.returnTo), returned)
        val content = contentAt(place.current)
        // Kept from now on, so that an update of the schedule does not put another card in its place.
        val current = content.card?.let { place.current.copy(card = it.session.id) } ?: place.current
        return Derived(place, place.copy(current = current), content)
    }

    private fun contentOf(
        schedule: Pair<List<Session>, Map<RoomId, Room>>,
        plan: Plan,
        edit: EditState,
        position: Position,
        now: Instant,
    ): ShortlistUiState.Content {
        val (sessions, rooms) = schedule
        val shortlist = shortlistOf(day, sessions, plan, now, shown = position.card)
        val ofTopic = shortlist.filter { it.session in position.topic }
        val open = ofTopic.filter { it.isOpen }.map { it.session }
        val card = open.find { it.id == position.card } ?: open.firstOrNull()
        return ShortlistUiState.Content(
            day = day,
            topic = position.topic,
            openCount = open.size,
            totalCount = ofTopic.size,
            card = card?.let { cardOf(it, sessions, rooms, plan, now) },
            nextTopic = if (card == null) nextTopicWithOpen(position.topic, shortlist) else null,
            canUndo = edit.canUndo,
            failure = edit.lastChange as? PickChange.Failed,
            colorMode = edit.colorMode,
        )
    }

    private fun cardOf(session: Session, sessions: List<Session>, rooms: Map<RoomId, Room>, plan: Plan, now: Instant): ShortlistCard {
        val texts = lastTexts?.takeIf { it.abstract == session.abstract && it.description == session.description }
            ?: CardTexts(session).also { lastTexts = it }
        val attending = sessions.filter { !it.cancelled && plan.picks[it.id]?.state == PickState.Going }
            .map { Triple(it.start, it.end, it.title) } + plan.own.map { Triple(it.start, it.end, it.title) }
        return ShortlistCard(
            session = session,
            room = rooms[session.roomId],
            germanText = texts.german,
            englishText = texts.english,
            overlaps = attending
                .filter { (start, end, _) -> start < session.end && session.start < end }
                .sortedBy { (start) -> start }
                .map { (_, _, title) -> title },
            repeats = sessions
                .filter { it.repeatKey == session.repeatKey && it.id != session.id && !it.cancelled && it.start > now }
                .map { it.start }
                .sorted(),
        )
    }

    fun selectTopic(topic: Topic) {
        place = Place(Position(topic, card = null))
    }

    /** Decides about the session with this [id]. Nothing happens if it is no longer on the card, as after a double tap. */
    fun vote(id: SessionId, vote: Vote) {
        val content = uiState.value as? ShortlistUiState.Content ?: return
        val session = content.card?.session?.takeIf { it.id == id } ?: return
        if (changing?.isActive == true) return
        place = place.copy(returnTo = null)
        changing = viewModelScope.launch {
            val changed = when (vote) {
                Vote.No -> editor.dismiss(session.repeatKey)
                Vote.Maybe -> editor.set(id, PickState.Maybe)
                Vote.Going -> editor.set(id, PickState.Going)
            }
            if (changed) {
                voted += Position(content.topic, id)
                // The plan can still have it open for a moment.
                uiState.first { it !is ShortlistUiState.Content || it.card?.session?.id != id }
            }
        }
    }

    /** Takes back the last vote and returns to its card, after the vote or undo that is still under way. */
    fun undo() {
        val previous = changing
        changing = viewModelScope.launch {
            previous?.join()
            if (editor.undo()) voted.removeLastOrNull()?.let { place = place.copy(returnTo = it) }
        }
    }

    fun onFailureShown(failure: PickChange.Failed) = editor.forget(failure)

    private data class Position(val topic: Topic, val card: SessionId?) {
        companion object {
            val Start = Position(Topic.Start, card = null)
        }
    }

    /** [returnTo] is what an undo brings back, until the plan has it open and it was shown. */
    private data class Place(val current: Position, val returnTo: Position? = null)

    /** The [content] for the place it was derived [from], and the place that is then on screen. */
    private class Derived(val from: Place, val shown: Place, val content: ShortlistUiState.Content)

    private class EditState(val colorMode: ColorMode, val lastChange: PickChange?, val canUndo: Boolean)

    private class CardTexts(session: Session) {
        val abstract = session.abstract
        val description = session.description
        val german = session.shortTextIn("de")
        val english = session.shortTextIn("en")
    }

    companion object {
        private const val PLACE = "place"

        private fun Place.toSaved(): ArrayList<String?> =
            arrayListOf(current.topic.id, current.card?.value, returnTo?.topic?.id, returnTo?.card?.value)

        private fun placeOf(saved: List<String?>): Place {
            val (topic, card, returnTopic, returnCard) = saved
            return Place(positionOf(topic, card) ?: Position.Start, positionOf(returnTopic, returnCard))
        }

        private fun positionOf(topicId: String?, card: String?): Position? =
            Topic.all.find { it.id == topicId }?.let { Position(it, card?.let(::SessionId)) }

        fun factory(
            day: CongressDay,
            scheduleRepository: ScheduleRepository,
            planRepository: PlanRepository,
            settingsRepository: SettingsRepository,
            clock: Clock,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ShortlistViewModel(day, createSavedStateHandle(), scheduleRepository, planRepository, settingsRepository, clock)
            }
        }
    }
}

/** The first topic after [topic] that has something open, starting over at the end. */
private fun nextTopicWithOpen(topic: Topic, shortlist: List<ShortlistItem>): Topic? {
    val position = Topic.all.indexOf(topic)
    val others = Topic.all.drop(position + 1) + Topic.all.take(position)
    return others.firstOrNull { other -> shortlist.any { it.isOpen && it.session in other } }
}

/** The abstract, or else the description, for the BCP 47 [language] of the app. Its links are plain text, the card is for deciding. */
private fun Session.shortTextIn(language: String): AnnotatedString? {
    val source = if (abstract.resolve(language) != null) abstract else description
    val text = source.resolve(language) ?: return null
    return markdown(text)
        .flatMapAnnotations { if (it.item is LinkAnnotation) emptyList() else listOf(it) }
        .inLanguage(if (text == source.de) "de" else "en")
}
