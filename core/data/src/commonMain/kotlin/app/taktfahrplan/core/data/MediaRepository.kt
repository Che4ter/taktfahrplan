package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Media
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/** The streams and recordings as last loaded. */
public interface MediaRepository {
    /** What can be watched. It never fails: while the device cannot read it, it stays as it was or is empty. */
    public val media: Flow<Media>

    /**
     * Loads the streams unless they were loaded within [maxAge], and returns whether they are current now.
     *
     * Without a network or with a broken answer [media] stays as it is. The more often that happens in a row, the longer
     * the next request has to wait, unless [maxAge] is zero. A call during another one waits for it, so that the two
     * make one request.
     */
    public suspend fun refreshStreams(maxAge: Duration = Duration.ZERO): Boolean

    /** The visitor is back, so after a failed connection the next refresh need not wait. A server in trouble has its pause. */
    public fun onAppOpened()

    /** Loads the recordings, with the same rules as [refreshStreams]. */
    public suspend fun refreshRecordings(maxAge: Duration = Duration.ZERO): Boolean
}
