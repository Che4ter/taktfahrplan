package app.taktfahrplan.feature.schedule

import androidx.lifecycle.SavedStateHandle
import androidx.savedstate.SavedState
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.ScheduleFilter
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable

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

@Serializable
private class SavedInput(
    val day: CongressDay?,
    val kinds: Set<SessionKind>,
    val tracks: Set<Track>,
    val languages: Set<String>,
    /** By name, unlike the enums above: saved state holds their position, which a new hall shifts. */
    val hallNames: Set<String>,
    val startFrom: LocalTime?,
    val startUntil: LocalTime?,
    val onlyWithoutRecording: Boolean,
    val onlyFittingPlan: Boolean,
    val showDismissed: Boolean,
    val query: String,
    val expandedGroups: Set<String>,
    val showEarlier: Boolean,
    val followsNow: Boolean,
) {
    constructor(input: ScheduleInput) : this(
        day = input.day,
        kinds = input.filter.kinds,
        tracks = input.filter.tracks,
        languages = input.filter.languages,
        hallNames = input.filter.halls.mapTo(HashSet()) { it.name },
        startFrom = input.filter.startFrom,
        startUntil = input.filter.startUntil,
        onlyWithoutRecording = input.filter.onlyWithoutRecording,
        onlyFittingPlan = input.filter.onlyFittingPlan,
        showDismissed = input.filter.showDismissed,
        query = input.filter.query,
        expandedGroups = input.expandedGroups,
        showEarlier = input.showEarlier,
        followsNow = input.followsNow,
    )

    fun toInput() = ScheduleInput(
        day = day,
        filter = ScheduleFilter(
            kinds = kinds,
            tracks = tracks,
            languages = languages,
            halls = Hall.entries.filterTo(HashSet()) { it.name in hallNames },
            startFrom = startFrom,
            startUntil = startUntil,
            onlyWithoutRecording = onlyWithoutRecording,
            onlyFittingPlan = onlyFittingPlan,
            showDismissed = showDismissed,
            query = query,
        ),
        expandedGroups = expandedGroups,
        showEarlier = showEarlier,
        followsNow = followsNow,
    )
}
