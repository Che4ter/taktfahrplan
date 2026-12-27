package app.taktfahrplan.feature.schedule

import app.taktfahrplan.core.model.ChosenDay
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.FakeClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal val fork = Room(RoomId("fork"), "fork", Hall.B7, point = null)
internal val access = Room(RoomId("access"), "access", Hall.A4, point = null)
internal val rooms = listOf(fork, access).associateBy { it.id }

/** [time] is in Berlin, such as `27T14:00` in December 2026. */
internal fun at(time: String) = Instant.parse("2026-12-$time:00+01:00")

/** What the visitor looks at, however late it gets. */
internal fun chosen(day: CongressDay) = ChosenDay(day, until = Instant.DISTANT_FUTURE)

internal fun clockAt(time: String) = FakeClock(at(time))

/** One hour long unless it has an [end]. */
internal fun session(
    id: String,
    start: String,
    end: String? = null,
    length: Duration = 60.minutes,
    title: String = "Session $id",
    kind: SessionKind = SessionKind.Workshop,
    track: Track? = null,
    room: Room? = null,
    languages: List<String> = listOf("en"),
    repeatKey: String = id,
    cancelled: Boolean = false,
) = Session(
    id = SessionId(id),
    title = title,
    speakers = emptyList(),
    start = at(start),
    end = end?.let(::at) ?: (at(start) + length),
    roomId = room?.id,
    locationText = null,
    kind = kind,
    track = track,
    languages = languages,
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = true,
    hubUrl = "",
    repeatKey = repeatKey,
    cancelled = cancelled,
)
