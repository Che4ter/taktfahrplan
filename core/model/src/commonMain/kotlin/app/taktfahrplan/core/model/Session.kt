package app.taktfahrplan.core.model

import kotlin.jvm.JvmInline
import kotlin.time.Instant

/** The event GUID of the schedule feed. */
@JvmInline
public value class SessionId(public val value: String)

/** Who puts a session on. The database stores the names, so renaming one needs a new version of it. */
public enum class SessionKind { MainStage, Workshop, SelfOrganized, Community, Tour }

/** The topic tracks of the schedule. The database stores the names, so renaming one needs a new version of it. */
public enum class Track { Security, Hardware, Science, Society, Community, Art, Entertainment }

/** One event of the schedule. */
public data class Session(
    val id: SessionId,
    val title: String,
    /** Display names in feed order. */
    val speakers: List<String>,
    val start: Instant,
    val end: Instant,
    val roomId: RoomId?,
    /** Where it happens, as free text from the feed. */
    val locationText: String?,
    val kind: SessionKind,
    val track: Track?,
    /** Languages it is held in. */
    val languages: List<String>,
    /** Languages it is interpreted into. */
    val interpretation: List<String>,
    val abstract: LocalizedText,
    val description: LocalizedText,
    /** Whether the schedule announces a recording, or one is out without that. */
    val recordingPlanned: Boolean,
    val hubUrl: String,
    /** Equal for sessions that repeat each other, see [repeatKeyOf]. */
    val repeatKey: String,
    val cancelled: Boolean,
    /** Where it is on the map of the venue as far as its [locationText] or its host says so, see [Room.slug]. */
    val mapSlug: String? = null,
)

/** Whether the schedule says where it takes place, in whatever form. */
public val Session.hasPlace: Boolean
    get() = roomId != null || !locationText.isNullOrBlank()

/** Whether the only way to see it is to go there: a talk of the main stage without a planned recording. */
public val Session.canOnlyBeSeenLive: Boolean
    get() = canOnlyBeSeenLive(kind, recordingPlanned)

/** The same as [Session.canOnlyBeSeenLive]. Most other sessions are not recorded either, but nobody expects them to be. */
public fun canOnlyBeSeenLive(kind: SessionKind, recordingPlanned: Boolean): Boolean =
    kind == SessionKind.MainStage && !recordingPlanned

/** A text in German, English or both. */
public data class LocalizedText(val de: String?, val en: String?) {
    /**
     * The text for the BCP 47 [language]: German for German, otherwise English, and the other one if that is missing.
     * Blank text counts as missing.
     */
    public fun resolve(language: String): String? {
        val german = language.substringBefore('-').equals("de", ignoreCase = true)
        val preferred = if (german) listOf(de, en) else listOf(en, de)
        return preferred.firstOrNull { !it.isNullOrBlank() }
    }
}

/** All speakers in one line, or `null` if there are none. */
public fun Session.speakerNames(): String? = speakers.joinToString().ifEmpty { null }
