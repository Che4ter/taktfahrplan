package app.taktfahrplan.core.ui

import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import kotlin.time.Instant

internal fun session(kind: SessionKind, track: Track?) = Session(
    id = SessionId("6a1f"),
    title = "Lessons learned",
    speakers = emptyList(),
    start = Instant.parse("2026-12-27T14:40:00Z"),
    end = Instant.parse("2026-12-27T15:20:00Z"),
    roomId = null,
    locationText = null,
    kind = kind,
    track = track,
    languages = emptyList(),
    interpretation = emptyList(),
    abstract = LocalizedText(null, null),
    description = LocalizedText(null, null),
    recordingPlanned = true,
    hubUrl = "",
    repeatKey = "6a1f",
    cancelled = false,
)
