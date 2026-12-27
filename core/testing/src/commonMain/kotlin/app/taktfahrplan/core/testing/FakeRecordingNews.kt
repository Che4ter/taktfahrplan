package app.taktfahrplan.core.testing

import app.taktfahrplan.core.data.RecordingNews
import app.taktfahrplan.core.model.PlannedSession

/** Hands out what [report] was given, once. */
public class FakeRecordingNews : RecordingNews {
    private var untold = emptyList<PlannedSession>()

    /** Makes this what the next call returns. */
    public fun report(sessions: List<PlannedSession>) {
        untold = sessions
    }

    override suspend fun takeUntold(): List<PlannedSession> = untold.also { untold = emptyList() }
}
