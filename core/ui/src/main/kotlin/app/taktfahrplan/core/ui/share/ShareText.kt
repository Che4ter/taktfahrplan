package app.taktfahrplan.core.ui.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.speakerNames
import app.taktfahrplan.core.ui.R
import app.taktfahrplan.core.ui.berlin
import app.taktfahrplan.core.ui.isHubUrl
import app.taktfahrplan.core.ui.languageNames
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.whenText
import java.time.ZoneId
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** What others get to know about a session when the visitor shares it. */
public data class SessionToShare(
    val title: String,
    val speakers: String?,
    val start: Instant,
    val end: Instant,
    val room: Room?,
    val locationText: String?,
    /** Language codes, such as `de`. */
    val languages: List<String>,
    val kind: SessionKind,
    val track: Track?,
    val cancelled: Boolean,
    val hubUrl: String,
)

/** This session, which takes place in [room], as others get to know it. */
public fun Session.toShare(room: Room?): SessionToShare = SessionToShare(
    title = title,
    speakers = speakerNames(),
    start = start,
    end = end,
    room = room,
    locationText = locationText,
    languages = languages,
    kind = kind,
    track = track,
    cancelled = cancelled,
    hubUrl = hubUrl,
)

/** Reads well in every messenger, because it has one fact per line and no formatting. The link is last, for its preview. */
@Composable
internal fun shareText(session: SessionToShare): String = listOfNotNull(
    session.title.shortened(),
    stringResource(R.string.session_cancelled).takeIf { session.cancelled },
    session.speakers?.shortened(),
    withCongressZone(whenText(session.start, session.end), session.start),
    placeText(session.room, session.locationText).shortened(),
    languageNames(session.languages).ifEmpty { null },
    linkToShare(session.hubUrl),
).joinToString("\n")

/** This address if it leads into the hub, and else `null`. The import finds the event by it. */
public fun linkToShare(hubUrl: String): String? = hubUrl.takeIf { isHubUrl(it) && it.length <= LONGEST_LINK }

/** Says that the time in [text] is the one in Hamburg if the phone has another one at that [instant]. */
@Composable
@ReadOnlyComposable
public fun withCongressZone(text: String, instant: Instant): String {
    val time = instant.toJavaInstant()
    val isSame = ZoneId.systemDefault().rules.getOffset(time) == berlin.rules.getOffset(time)
    return if (isSame) text else stringResource(R.string.share_congress_zone, text)
}

private const val LONGEST_TEXT = 160
private const val LONGEST_LINK = 500

/** Cuts what the schedule should never contain, but could. */
public fun String.shortened(): String {
    if (length <= LONGEST_TEXT) return this
    val end = LONGEST_TEXT - 1
    // An emoji takes two characters, and half of one is no character at all.
    return take(if (this[end - 1].isHighSurrogate()) end - 1 else end).trimEnd() + "…"
}
