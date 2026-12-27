package app.taktfahrplan.core.data.network

import app.taktfahrplan.core.data.RoomPlaces
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.testing.congressRooms
import app.taktfahrplan.core.testing.congressSessions
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SessionMapperTest {
    private fun map(feed: String): Programme = parseSchedule(feed).toProgramme(RoomPlaces.bundled)

    private fun sessionWith(vararg fields: String): Session = map(feedWith(event("a", *fields))).sessions.single()

    @Test
    fun parse_realFeed_hasExpectedCounts() {
        val programme = map(realFeed)

        assertEquals(1135, programme.sessions.size)
        assertEquals(
            mapOf(
                SessionKind.MainStage to 205,
                SessionKind.Workshop to 433,
                SessionKind.SelfOrganized to 241,
                SessionKind.Community to 215,
                SessionKind.Tour to 41,
            ),
            programme.sessions.groupingBy { it.kind }.eachCount(),
        )
        assertEquals(55, programme.rooms.size)
    }

    @Test
    fun parse_mainStage_recordingFlag() {
        val mainStage = map(realFeed).sessions.filter { it.kind == SessionKind.MainStage }

        assertEquals(12, mainStage.count { !it.recordingPlanned })
    }

    @Test
    fun parse_sessionWithoutLanguageOrPlace_keepsSession() {
        val schedule = parseSchedule(realFeed)
        val sessions = map(realFeed).sessions

        assertEquals(43, sessions.count { it.languages.isEmpty() })
        assertEquals(72, schedule.events.count { it.room == null && it.location?.name == null })
        // Another 31 events name a placeholder such as "TBA" as their place.
        assertEquals(72 + 31, sessions.count { it.roomId == null && it.locationText == null })
    }

    @Test
    fun mapper_realFeed_equalsSharedFixture() {
        val programme = map(realFeed)

        // One by one, so that a failure shows one session instead of all.
        congressSessions().zip(programme.sessions).forEach { (expected, actual) -> assertEquals(expected, actual) }
        assertEquals(congressSessions().size, programme.sessions.size)
        assertEquals(congressRooms(), programme.rooms)
    }

    @Test
    fun mapper_oversizedTexts_areCut() {
        val long = "x".repeat(100_000)
        val session = map(
            feedWith(
                """
                { "guid": "a", "title": "$long", "start": "2026-12-27T11:00:00+01:00", "end": "2026-12-27T11:30:00+01:00",
                  "url": "https://example.org/a", "participants": [{ "name": "$long" }], "location": { "name": "$long" },
                  "abstract": "$long", "description": { "de": "$long", "en": "$long" } }
                """,
            ),
        ).sessions.single()

        listOf(session.title, session.speakers.single(), session.locationText, session.repeatKey)
            .forEach { assertTrue(checkNotNull(it).length <= 300) }
        listOf(session.abstract.en, session.description.de, session.description.en)
            .forEach { assertEquals(50_000, it?.length) }
    }

    @Test
    fun mapper_cutBetweenHalvesOfAnEmoji_leavesNoHalf() {
        val session = sessionWith(""""location": { "name": "${"x".repeat(298)}\uD83D\uDE80 and more" }""")

        assertEquals("x".repeat(298) + "…", session.locationText)
    }

    @Test
    fun mapper_invisibleCharacters_areRemoved() {
        val session = sessionWith(
            """"participants": [{ "name": "A\u202Eda\u200B" }, { "name": "\u2066\u2069" }]""",
            """"location": { "name": "Foyer\u2028at\u0000 the\u00AD stairs\uFEFF" }""",
            """"abstract": "One\u2028Two\n\tThree\u200E \uDB40\uDC41"""",
        )

        assertEquals(listOf("Ada"), session.speakers)
        assertEquals("Foyer at the stairs", session.locationText)
        assertEquals("One\nTwo\n\tThree ", session.abstract.en)
    }

    @Test
    fun mapper_joiners_stay() {
        // They hold together the parts of an emoji and of Persian words.
        val name = "\uD83D\uDC69\u200D\uD83D\uDCBB \u0645\u06CC\u200C\u0631\u0648\u0645 \u2764\uFE0F"

        assertEquals(name, sessionWith(""""location": { "name": "$name" }""").locationText)
    }

    @Test
    fun mapper_roomName_isCleanedToo() {
        val feed = feedWith(
            event("a", """"room": { "guid": "named", "name": "${"y".repeat(400)}" }"""),
            rooms = """[{ "guid": "listed", "name": "Sa\u202Eal" }]""",
        )

        val names = map(feed).rooms.values.map { it.name }
        assertEquals(setOf("Saal", "y".repeat(299) + "…"), names.toSet())
    }

    @Test
    fun parse_unknownTrackAndMissingRoom_keepsSession() {
        val session = sessionWith(
            """"track": { "slug": "underwater-basket-weaving" }""",
            """"room": { "guid": "room-new", "name": "Saal neu" }""",
        )

        assertNull(session.track)
        assertEquals(RoomId("room-new"), session.roomId)
        assertFalse(session.recordingPlanned)
    }

    @Test
    fun parse_roomOnlyNamedByAnEvent_isUnlisted() {
        val feed = feedWith(
            event("a", """"room": { "guid": "room-new", "name": "Saal neu" }"""),
            event("b", """"room": { "guid": "listed", "name": "Listed" }"""),
            rooms = """[{ "guid": "listed", "name": "Listed" }]""",
        )

        assertEquals(setOf(RoomId("room-new")), map(feed).unlistedRooms)
        assertEquals(emptySet(), map(laterFeed).unlistedRooms)
    }

    @Test
    fun parse_roomOfFeedWithoutPlace_hasUnknownHallAndNoWalkingMinutes() {
        val room = RoomId("room-new")
        val feed = feedWith(
            event("a", """"room": { "guid": "room-new", "name": "Saal neu" }"""),
            rooms = """[{ "guid": "room-new", "name": "Saal neu" }]""",
        )

        val programme = map(feed)

        assertEquals(Room(room, "Saal neu", Hall.Unknown, point = null), programme.rooms[room])
        val walking = RoomPlaces.bundled.measuredWalks.among(programme.rooms.values)
        congressRooms().keys.forEach { other ->
            assertNull(walking.minutes(room, other))
            assertNull(walking.minutes(other, room))
        }
    }

    @Test
    fun parse_roomOnlyNamedByEvent_isListed() {
        val rooms = map(feedWith(event("a", """"room": { "guid": "room-new", "name": "Saal neu" }"""))).rooms

        assertEquals(Room(RoomId("room-new"), "Saal neu", Hall.Unknown, point = null), rooms[RoomId("room-new")])
        assertEquals("Saal 1", rooms[RoomId("room-1")]?.name)
    }

    @Test
    fun parse_minimalEvent_hasEmptyDefaults() {
        val expected = Session(
            id = SessionId("a"),
            title = "Title of a",
            speakers = emptyList(),
            start = Instant.parse("2026-12-27T10:00:00Z"),
            end = Instant.parse("2026-12-27T10:30:00Z"),
            roomId = null,
            locationText = null,
            kind = SessionKind.Community,
            track = null,
            languages = emptyList(),
            interpretation = emptyList(),
            abstract = LocalizedText(de = null, en = null),
            description = LocalizedText(de = null, en = null),
            recordingPlanned = false,
            hubUrl = "https://example.org/a",
            repeatKey = "title of a",
            cancelled = false,
        )

        assertEquals(expected, sessionWith())
        assertEquals(
            expected,
            sessionWith(
                """"participants": null, "room": null, "location": null, "languages": null, "links": null""",
                """"interpretations": null, "abstract": null, "description": null, "flags": null, "meta": null""",
            ),
        )
    }

    @Test
    fun parse_malformedEvent_keepsOthers() {
        val withoutTitle = """{ "guid": "b", "start": "2026-12-27T11:00:00+01:00" }"""
        val withoutValidStart = event("c").replace("2026-12-27T11:00:00+01:00", "tomorrow")
        val feed = feedWith(event("a"), withoutTitle, withoutValidStart, "42", "null", event("d"))

        assertEquals(listOf("a", "d"), map(feed).sessions.map { it.id.value })
    }

    @Test
    fun parse_malformedRoom_keepsOthers() {
        val feed = feedWith(event("a")).replace(""""rooms": [""", """"rooms": [{ "name": "No GUID" }, """)

        assertEquals(setOf(RoomId("room-1")), map(feed).rooms.keys)
    }

    @Test
    fun parse_noConferenceOrRooms_keepsEvents() {
        val events = """"events": [${event("a", """"room": { "guid": "room-new", "name": "Saal neu" }""")}]"""

        for (schedule in listOf("{ $events }", """{ "conference": null, $events }""", """{ "conference": {}, $events }""")) {
            val programme = map("""{ "schedule": $schedule }""")

            assertEquals(listOf(RoomId("room-new")), programme.sessions.map { it.roomId }, schedule)
            assertEquals(setOf(RoomId("room-new")), programme.rooms.keys, schedule)
        }
    }

    @Test
    fun parse_incompleteOptionalParts_areIgnored() {
        val session = sessionWith(
            """"participants": [{ "role": "SPEAKER" }, { "name": "Ada" }, { "name": null }]""",
            """"track": { "name": "Science" }""",
            """"room": { "name": "Saal 1" }""",
        )

        assertEquals(listOf("Ada"), session.speakers)
        assertNull(session.track)
        assertNull(session.roomId)
    }

    @Test
    fun parse_roomWithoutName_needsListedRoom() {
        fun roomOf(guid: String) = sessionWith(""""room": { "guid": "$guid" }""").roomId

        assertEquals(RoomId("room-1"), roomOf("room-1"))
        assertNull(roomOf("room-new"))
    }

    @Test
    fun parse_noUsableEvents_isFormatError() {
        assertFailsWith<SerializationException> { parseSchedule(feedWith()) }
        assertFailsWith<SerializationException> { parseSchedule(feedWith("{}")) }
        assertFailsWith<SerializationException> { parseSchedule("{}") }
        assertFailsWith<SerializationException> { parseSchedule("""{ "schedule": { "conference": { "rooms": [] } } }""") }
    }

    @Test
    fun kind_severalRulesMatch_firstWins() {
        fun kindOf(vararg fields: String) = sessionWith(*fields).kind
        val official = """"meta": { "kind": "official", "assembly": "hackertours" }"""
        val workshop = """"type": "WORKSHOP""""

        assertEquals(SessionKind.MainStage, kindOf(official, workshop, """"track": { "slug": "science" }"""))
        assertEquals(SessionKind.MainStage, kindOf(official, """"room": { "guid": "x", "name": "fork" }"""))
        assertEquals(SessionKind.Tour, kindOf(official, workshop))
        assertEquals(SessionKind.SelfOrganized, kindOf(""""meta": { "kind": "sos", "assembly": "sos" }""", workshop))
        assertEquals(SessionKind.Workshop, kindOf(""""meta": { "kind": "assembly" }""", workshop))
        assertEquals(SessionKind.Community, kindOf(""""type": "TALK", "track": { "slug": "science" }"""))
    }

    @Test
    fun kind_officialWithUnknownTrack_isMainStageOnlyInMainStageRoom() {
        fun kindOf(vararg fields: String) =
            sessionWith(""""meta": { "kind": "official" }, "track": { "slug": "dj-set" }""", *fields).kind

        assertEquals(SessionKind.MainStage, kindOf(""""room": { "guid": "x", "name": "fork" }"""))
        assertEquals(SessionKind.Community, kindOf(""""room": { "guid": "x", "name": "Lounge" }"""))
        assertEquals(SessionKind.Workshop, kindOf(""""type": "WORKSHOP""""))
    }

    @Test
    fun parse_repeatedGuid_keepsFirst() {
        val again = event("a").replace("Title of a", "Again")

        assertEquals(listOf("Title of a", "Title of b"), map(feedWith(event("a"), event("b"), again)).sessions.map { it.title })
    }

    @Test
    fun parse_malformedEventWithGuid_isReportedAsSkipped() {
        val withoutTitle = """{ "guid": "b", "start": "2026-12-27T11:00:00+01:00" }"""
        val malformedCopy = """{ "guid": "a" }"""
        val feed = feedWith(event("a"), withoutTitle, malformedCopy, """{ "title": "No GUID" }""", """{ "guid": 7 }""", "42")

        assertEquals(setOf(SessionId("b")), map(feed).skipped)
        assertEquals(emptySet(), map(realFeed).skipped)
    }

    @Test
    fun track_officialSlugs_areAllKnown() {
        fun trackOf(slug: String) = sessionWith(""""track": { "slug": "$slug" }""").track

        assertEquals(Track.Security, trackOf("security-hacking"))
        assertEquals(Track.Hardware, trackOf("hardware"))
        assertEquals(Track.Science, trackOf("science"))
        assertEquals(Track.Society, trackOf("ethics-society-politics"))
        assertEquals(Track.Community, trackOf("chaos-community-creations"))
        assertEquals(Track.Art, trackOf("art-culture-beauty"))
        assertEquals(Track.Entertainment, trackOf("entertainment"))
    }

    @Test
    fun recording_recordedRoom_dependsOnFlag() {
        val room = """"room": { "guid": "room-1", "name": "Saal 1" }"""

        assertTrue(sessionWith(room).recordingPlanned)
        assertFalse(sessionWith(room, """"flags": ["DO_NOT_RECORD"]""").recordingPlanned)
    }

    @Test
    fun location_placeholder_isMissing() {
        fun locationOf(name: String) = sessionWith(""""location": { "name": "$name" }""").locationText

        listOf("TBA", "tbd", "Tbd", "t.b.d.", "T.B.A", " tbc ", "", " ").forEach { assertNull(locationOf(it), it) }
        assertEquals("Bällebad", locationOf("Bällebad"))
        assertEquals("tbd-Tisch", locationOf("tbd-Tisch"))
    }

    @Test
    fun abstract_firstLanguage_decidesSide() {
        fun abstractIn(languages: String) =
            sessionWith(""""abstract": "*Text*", "languages": [$languages]""").abstract

        assertEquals(LocalizedText(de = "*Text*", en = null), abstractIn(""""de", "en""""))
        assertEquals(LocalizedText(de = "*Text*", en = null), abstractIn(""""de-DE""""))
        assertEquals(LocalizedText(de = null, en = "*Text*"), abstractIn(""""en", "de""""))
        assertEquals(LocalizedText(de = null, en = "*Text*"), abstractIn(""""gsg", "de""""))
        assertEquals(LocalizedText(de = null, en = "*Text*"), abstractIn(""))
    }

    @Test
    fun languages_regionAndCase_areLeftOut() {
        val session = sessionWith(
            """"languages": ["de-DE", "EN", "de", "nl-NL"], "interpretations": ["en-GB", "en"]""",
        )

        assertEquals(listOf("de", "en", "nl"), session.languages)
        assertEquals(listOf("en"), session.interpretation)
    }

    @Test
    fun languages_withoutACode_areLeftOut() {
        val session = sessionWith(""""languages": ["", " ", "-DE", " en "], "interpretations": ["", "de"]""")

        assertEquals(listOf("en"), session.languages)
        assertEquals(listOf("de"), session.interpretation)
    }

    @Test
    fun interpretation_linksAndField_areMergedOnce() {
        val session = sessionWith(
            """"interpretations": ["en"]""",
            """
            "links": [
              { "type": "INTERPRETATION", "languages": ["en"] },
              { "type": "INTERPRETATION", "languages": ["fr"] },
              { "type": "WEB", "languages": ["it"] }
            ]
            """,
        )

        assertEquals(listOf("en", "fr"), session.interpretation)
    }
}
