package app.taktfahrplan.core.data

import app.taktfahrplan.core.data.network.FeedResult
import app.taktfahrplan.core.data.network.parseSchedule
import app.taktfahrplan.core.data.network.toFresh
import app.taktfahrplan.core.data.network.toProgramme
import kotlin.time.Instant

/** The schedule as it was when this version of the app was made, so that the first start does not wait for the server. */
internal class BundledSchedule(val schedule: FeedResult.Fresh, val from: Instant)

/** Reads the file that `tools/make_schedule.py` writes: a line with the time, then the feed. */
internal fun readBundledSchedule(): BundledSchedule {
    val text = readResource("app/taktfahrplan/core/data/schedule.txt")
    return BundledSchedule(
        schedule = parseSchedule(text.substringAfter('\n')).toProgramme(RoomPlaces.bundled).toFresh(etag = null),
        from = Instant.parse(text.substringBefore('\n')),
    )
}
