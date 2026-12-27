package app.taktfahrplan.feature.plan.importing

import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SyncError
import kotlin.time.Instant

/** What [ImportScreen] shows. */
internal sealed interface ImportUiState {
    data object Loading : ImportUiState

    /** There has never been a schedule on this device, and loading it failed. */
    data class Offline(val error: SyncError, val retrying: Boolean) : ImportUiState

    /** The shared text names no session. */
    data object NothingShared : ImportUiState

    /** The shared text is too long to be read. */
    data object TooLong : ImportUiState

    data class Content(
        /** Ordered by start. */
        val rows: List<ImportRow>,
        /** What the other app calls the sessions that the schedule does not have. */
        val missing: List<String>,
        /** How many more there were than can be imported at once. */
        val omitted: Int,
        /** What the selected sessions become. */
        val state: PickState,
        val progress: ImportProgress,
    ) : ImportUiState {
        val selectedCount: Int
            get() = rows.count { it.isSelected }

        /** How many of the selected sessions become a [PickState.Maybe] instead, as there will be nothing to watch later. */
        val withoutRecordingCount: Int
            get() = if (state == PickState.WatchLater) rows.count { it.isSelected && !it.recordingPlanned } else 0

        /** Whether the choice is made and cannot change any more. */
        val isBusy: Boolean
            get() = progress == ImportProgress.Running || progress == ImportProgress.Done
    }
}

internal data class ImportRow(
    val id: SessionId,
    val title: String,
    val start: Instant,
    val end: Instant,
    val room: Room?,
    val locationText: String?,
    val recordingPlanned: Boolean,
    /** What the session already is in the plan. It stays that way. */
    val planned: PickState?,
    val isSelected: Boolean,
)

internal enum class ImportProgress {
    Choosing,
    Running,

    /** The device could not store the import, so the plan is as it was before. */
    Failed,
    Done,
}
