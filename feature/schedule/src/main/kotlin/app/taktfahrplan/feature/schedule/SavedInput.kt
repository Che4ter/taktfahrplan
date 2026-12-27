package app.taktfahrplan.feature.schedule

import androidx.lifecycle.SavedStateHandle
import androidx.savedstate.SavedState
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import app.taktfahrplan.core.model.CalendarGroup
import app.taktfahrplan.core.model.ChosenDay
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.mainStageNames
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant

private const val KEY = "schedule"

internal fun SavedStateHandle.save(input: ScheduleInput) {
    this[KEY] = encodeToSavedState(SavedInput.serializer(), SavedInput(input))
}

/** The saved input, or the default one if there is none or an older version of the app wrote it differently. */
internal fun SavedStateHandle.restoreInput(): ScheduleInput {
    val saved = get<SavedState>(KEY) ?: return ScheduleInput()
    return try {
        decodeFromSavedState(SavedInput.serializer(), saved).toInput()
    } catch (_: IllegalArgumentException) {
        ScheduleInput()
    }
}

/** Enums are saved by name, because saved state would hold their position, which a new entry shifts. */
@Serializable
private class SavedInput(
    val dayName: String?,
    /** In milliseconds. `null` without a chosen day, and in what older versions of the app saved, which nobody can date. */
    val dayUntil: Long? = null,
    val kindNames: Set<String>,
    val trackNames: Set<String>,
    val languages: Set<String>,
    val hallNames: Set<String>,
    /** `null` in what older versions of the app saved. */
    val stageNames: Set<String>? = null,
    /** The default is for what older versions of the app saved. */
    val otherRoomNames: Set<String> = emptySet(),
    val startFrom: LocalTime?,
    val startUntil: LocalTime?,
    /** In milliseconds, `null` for the same reasons as [dayUntil]. */
    val startWindowUntil: Long? = null,
    val onlyWithoutRecording: Boolean,
    val onlyFittingPlan: Boolean,
    val showDismissed: Boolean,
    /** The defaults are for what older versions of the app saved. */
    val onlyNew: Boolean = false,
    val onlySigned: Boolean = false,
    val query: String,
    val expandedGroups: Set<String>,
    val showEarlier: Boolean,
    val followsNow: Boolean,
    val unfoldedHallNames: Set<String>,
    val unfoldedNoRoom: Boolean,
) {
    constructor(input: ScheduleInput) : this(
        dayName = input.day?.day?.name,
        dayUntil = input.day?.until?.toEpochMilliseconds(),
        kindNames = input.filter.kinds.names(),
        trackNames = input.filter.tracks.names(),
        languages = input.filter.languages,
        hallNames = input.filter.halls.names(),
        stageNames = input.filter.stages,
        otherRoomNames = input.filter.otherRooms,
        startFrom = input.filter.startFrom,
        startUntil = input.filter.startUntil,
        startWindowUntil = input.startWindowUntil?.toEpochMilliseconds(),
        onlyWithoutRecording = input.filter.onlyWithoutRecording,
        onlyFittingPlan = input.filter.onlyFittingPlan,
        showDismissed = input.filter.showDismissed,
        onlyNew = input.filter.onlyNew,
        onlySigned = input.filter.onlySigned,
        query = input.filter.query,
        expandedGroups = input.expandedGroups,
        showEarlier = input.showEarlier,
        followsNow = input.followsNow,
        unfoldedHallNames = input.unfolded.filterIsInstance<CalendarGroup.InHall>().map { it.hall }.toSet().names(),
        unfoldedNoRoom = CalendarGroup.NoRoom in input.unfolded,
    )

    private fun chosenDay(): ChosenDay? {
        val day = CongressDay.entries.find { it.name == dayName } ?: return null
        return dayUntil?.let { ChosenDay(day, Instant.fromEpochMilliseconds(it)) }
    }

    fun toInput() = ScheduleInput(
        day = chosenDay(),
        filter = ScheduleFilter(
            kinds = SessionKind.entries.named(kindNames),
            tracks = Track.entries.named(trackNames),
            languages = languages,
            stages = stageNames?.intersect(mainStageNames.toSet()) ?: hallNames.flatMap { stagesOfHalls[it].orEmpty() }.toSet(),
            otherRooms = otherRoomNames,
            halls = Hall.entries.named(if (stageNames == null) hallNames - stagesOfHalls.keys else hallNames),
            startFrom = startFrom,
            startUntil = startUntil,
            onlyWithoutRecording = onlyWithoutRecording,
            onlyFittingPlan = onlyFittingPlan,
            showDismissed = showDismissed,
            onlyNew = onlyNew,
            onlySigned = onlySigned,
            query = query,
        ),
        expandedGroups = expandedGroups,
        showEarlier = showEarlier,
        followsNow = followsNow,
        startWindowUntil = startWindowUntil?.let(Instant::fromEpochMilliseconds),
        unfolded = Hall.entries.named(unfoldedHallNames).map { CalendarGroup.InHall(it) }.toSet<CalendarGroup>() +
            setOfNotNull(CalendarGroup.NoRoom.takeIf { unfoldedNoRoom }),
    ).let { if (startWindowUntil == null) it.withoutStartWindow() else it }
}

/** The halls that had nothing but main stages to choose, before these could be chosen themselves. */
private val stagesOfHalls = mapOf(Hall.A4.name to setOf("access"), Hall.B7.name to setOf("distribute", "fork"))

private fun Set<Enum<*>>.names(): Set<String> = mapTo(HashSet()) { it.name }

/** Leaves out names that this version of the app does not know. */
private fun <E : Enum<E>> List<E>.named(names: Set<String>): Set<E> = filterTo(HashSet()) { it.name in names }
