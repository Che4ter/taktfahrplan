package app.taktfahrplan.core.model

import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ScheduleFilterTest {
    private val saal = Room(RoomId("saal"), "Saal Zuse", Hall.A1, null)
    private val access = Room(RoomId("access"), "access", Hall.A4, null)
    private val workshop = Room(RoomId("workshop"), "Workshop", Hall.A4, null)
    private val rooms = listOf(saal, access, workshop).associateBy { it.id }
    private val noPlan = Plan(picks = emptyMap(), own = emptyList(), dismissed = emptySet())

    @Test
    fun searchForPlace_knownPlace_findsItsEvents() {
        val stage = Room(RoomId("stage"), "fork", Hall.B7, point = null, slug = "hall-fork")
        val lounge = Room(RoomId("lounge"), "Lounge 1", Hall.A2, point = null, slug = "lounge-one")
        val stand = PlanFixtures.session("stand", Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(60))
            .copy(locationText = "Tea House", mapSlug = "teahouse")
        fun searchFor(place: String) = searchForPlace(place, listOf(stage, lounge), listOf(stand))

        assertEquals("Saal fork", searchFor("hall-fork"))
        assertEquals("Saal fork", searchFor("FORK"))
        assertEquals("Lounge 1", searchFor("lounge-one"))
        assertEquals("Lounge 1", searchFor("lounge 1"))
        assertEquals("Tea House", searchFor("teahouse"))
        assertEquals("nowhere", searchFor("nowhere"))
    }

    @Test
    fun filter_defaults_onlyHideDismissed() {
        val sessions = listOf(
            session("b", start = "14:00", cancelled = true),
            session("turned-down"),
            session("a", start = "12:00", roomId = null, languages = emptyList()),
        )

        assertIds(listOf("b", "a"), sessions, ScheduleFilter(), noPlan.copy(dismissed = setOf("turned-down")))
    }

    @Test
    fun filter_showDismissed_keepsDismissed() {
        val sessions = listOf(session("turned-down"))

        assertIds(
            listOf("turned-down"),
            sessions,
            ScheduleFilter(showDismissed = true),
            noPlan.copy(dismissed = setOf("turned-down")),
        )
    }

    @Test
    fun filter_pickedSession_staysThoughDismissed() {
        val sessions = listOf(session("turned-down"))
        val plan = plan(pick("turned-down", PickState.Maybe), dismissed = setOf("turned-down"))

        assertIds(listOf("turned-down"), sessions, ScheduleFilter(), plan)
    }

    @Test
    fun filter_query_ignoresDismissed() {
        val sessions = listOf(session("turned-down", title = "Lockpicking"))
        val plan = noPlan.copy(dismissed = setOf("turned-down"))

        assertIds(listOf("turned-down"), sessions, ScheduleFilter(query = "lock"), plan)
        assertIds(emptyList(), sessions, ScheduleFilter(query = "   "), plan)
    }

    private val topics = listOf(
        session("security-talk", kind = SessionKind.MainStage, track = Track.Security),
        session("art-talk", kind = SessionKind.MainStage, track = Track.Art),
        session("workshop", kind = SessionKind.Workshop),
        session("security-meetup", kind = SessionKind.Community, track = Track.Security),
        session("tour", kind = SessionKind.Tour),
    )

    @Test
    fun filter_trackAndKind_combineAsUnion() {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), tracks = setOf(Track.Security))

        assertIds(listOf("security-talk", "workshop", "security-meetup"), topics, filter)
    }

    @Test
    fun filter_trackWithMainStage_narrowsToTrack() {
        val filter = ScheduleFilter(kinds = setOf(SessionKind.MainStage), tracks = setOf(Track.Security))

        assertIds(listOf("security-talk", "security-meetup"), topics, filter)
    }

    @Test
    fun filter_kindOnly_keepsThatKind() {
        assertIds(listOf("security-talk", "art-talk"), topics, ScheduleFilter(kinds = setOf(SessionKind.MainStage)))
    }

    @Test
    fun filter_groups_narrowEachOther() {
        val sessions = listOf(
            session("both", kind = SessionKind.Workshop, languages = listOf("de")),
            session("kind-only", kind = SessionKind.Workshop, languages = listOf("en")),
            session("language-only", kind = SessionKind.Tour, languages = listOf("de")),
        )
        val filter = ScheduleFilter(kinds = setOf(SessionKind.Workshop), languages = setOf("de"))

        assertIds(listOf("both"), sessions, filter)
    }

    @Test
    fun filter_language_keepsSessionsWithoutLanguage() {
        val sessions = listOf(
            session("german", languages = listOf("de")),
            session("english", languages = listOf("en")),
            session("both", languages = listOf("en", "de")),
            session("unknown", languages = emptyList()),
        )

        assertIds(listOf("german", "both", "unknown"), sessions, ScheduleFilter(languages = setOf("de")))
    }

    @Test
    fun filter_hall_usesHallOfRoom() {
        val sessions = listOf(session("in-a1"), session("nowhere", roomId = null))

        assertIds(listOf("in-a1"), sessions, ScheduleFilter(halls = setOf(Hall.A1)))
    }

    @Test
    fun filter_noRoom_countsAsUnknownHall() {
        val sessions = listOf(
            session("in-a1"),
            session("nowhere", roomId = null),
            session("unlisted-room", roomId = RoomId("gone")),
        )

        assertIds(listOf("nowhere", "unlisted-room"), sessions, ScheduleFilter(halls = setOf(Hall.Unknown)))
    }

    @Test
    fun filter_stage_passesItsSessionsOnly() {
        val sessions = listOf(session("on-stage", roomId = access.id), session("in-a1"), session("nowhere", roomId = null))

        assertIds(listOf("on-stage"), sessions, ScheduleFilter(stages = setOf("access")))
        assertIds(emptyList(), sessions, ScheduleFilter(stages = setOf("fork")))
        assertIds(listOf("on-stage", "in-a1"), sessions, ScheduleFilter(stages = setOf("access"), halls = setOf(Hall.A1)))
    }

    @Test
    fun filter_otherRoom_passesItsSessionsOnly() {
        val sessions = listOf(
            session("on-stage", roomId = access.id),
            session("workshop", roomId = workshop.id),
            session("in-a1"),
            session("nowhere", roomId = null),
        )

        assertIds(listOf("workshop"), sessions, ScheduleFilter(otherRooms = setOf(workshop.name)))
        assertIds(listOf("workshop", "in-a1"), sessions, ScheduleFilter(otherRooms = setOf(workshop.name), halls = setOf(Hall.A1)))
        assertEquals(1, ScheduleFilter(otherRooms = setOf(workshop.name)).activeCount)
    }

    @Test
    fun filter_hall_meansItsOtherRooms() {
        val sessions = listOf(session("on-stage", roomId = access.id), session("workshop", roomId = workshop.id))

        assertIds(listOf("workshop"), sessions, ScheduleFilter(halls = setOf(Hall.A4)))
    }

    private val clock = listOf("06:00", "01:30", "02:00", "12:00", "21:59", "22:00", "23:30")
        .map { session(it, start = it) }

    @Test
    fun filter_window_includesFromAndExcludesUntil() {
        assertIds(listOf("12:00", "21:59"), clock, window("12:00", "22:00"))
    }

    @Test
    fun filter_windowAcrossMidnight_keepsNightSessions() {
        assertIds(listOf("01:30", "22:00", "23:30"), clock, window("22:00", "02:00"))
    }

    @Test
    fun filter_windowWithEqualSides_isOff() {
        assertIds(clock.map { it.id.value }, clock, window("12:00", "12:00"))
    }

    @Test
    fun filter_openWindowFromEvening_includesNight() {
        assertIds(listOf("01:30", "02:00", "22:00", "23:30"), clock, window("22:00", null))
    }

    @Test
    fun filter_openWindowFromAfterMidnight_endsAtSixInTheMorning() {
        assertIds(listOf("01:30", "02:00"), clock, window("01:00", null))
    }

    @Test
    fun filter_openWindowUntil_startsAtSixInTheMorning() {
        assertIds(listOf("06:00", "12:00", "21:59"), clock, window(null, "22:00"))
        assertIds(listOf("06:00", "01:30", "12:00", "21:59", "22:00", "23:30"), clock, window(null, "02:00"))
    }

    @Test
    fun filter_openWindowAtDayStart_keepsWholeDay() {
        val all = clock.map { it.id.value }

        assertIds(all, clock, window("06:00", null))
        assertIds(all, clock, window(null, "06:00"))
    }

    @Test
    fun filter_withoutRecording_keepsOnlyUnrecordedMainStage() {
        val sessions = listOf(
            session("recorded", kind = SessionKind.MainStage, recordingPlanned = true),
            session("unrecorded", kind = SessionKind.MainStage, recordingPlanned = false),
            session("workshop", kind = SessionKind.Workshop, recordingPlanned = false),
        )

        assertIds(listOf("unrecorded"), sessions, ScheduleFilter(onlyWithoutRecording = true))
    }

    @Test
    fun filter_onlyNew_worksWithTheOtherFilters() {
        val sessions = listOf(
            session("new"),
            session("new-workshop", kind = SessionKind.Workshop),
            session("old-workshop", kind = SessionKind.Workshop),
        )
        val new = setOf(SessionId("new"), SessionId("new-workshop"))
        fun ids(filter: ScheduleFilter) = sessions.filteredBy(filter, plan(), rooms, new).map { it.id.value }

        assertEquals(listOf("new", "new-workshop"), ids(ScheduleFilter(onlyNew = true)))
        assertEquals(listOf("new-workshop"), ids(ScheduleFilter(onlyNew = true, kinds = setOf(SessionKind.Workshop))))
        assertEquals(3, ids(ScheduleFilter()).size)
    }

    @Test
    fun filter_fittingPlan_hidesOnlyOverlapsWithGoing() {
        val sessions = listOf(
            session("going", start = "12:00"),
            session("clashes-going", start = "12:30"),
            session("touches-before", start = "11:00"),
            session("touches-after", start = "13:00"),
            session("maybe", start = "15:00"),
            session("clashes-maybe", start = "15:30"),
            session("watch-later", start = "17:00"),
            session("clashes-watch-later", start = "17:30"),
            session("clashes-own", start = "19:30"),
        )
        val own = PlanItem.Own(1, "Dinner", instant("19:00"), instant("20:00"))
        val plan = plan(
            pick("going", PickState.Going, "12:00"),
            pick("maybe", PickState.Maybe, "15:00"),
            pick("watch-later", PickState.WatchLater, "17:00"),
        ).copy(own = listOf(own))

        assertIds(
            listOf("going", "touches-before", "touches-after", "maybe", "clashes-maybe", "watch-later", "clashes-watch-later"),
            sessions,
            ScheduleFilter(onlyFittingPlan = true),
            plan,
        )
    }

    @Test
    fun filter_fittingPlanTouchingOwnEntry_keepsSession() {
        val sessions = listOf(session("before", start = "12:00"), session("after", start = "14:00"))
        val own = PlanItem.Own(1, "Dinner", instant("13:00"), instant("14:00"))

        assertIds(listOf("before", "after"), sessions, ScheduleFilter(onlyFittingPlan = true), noPlan.copy(own = listOf(own)))
    }

    @Test
    fun filter_fittingPlan_keepsPicksThatOverlapGoing() {
        val sessions = listOf(session("going"), session("also-going"), session("maybe"))
        val plan = plan(
            pick("going", PickState.Going),
            pick("also-going", PickState.Going),
            pick("maybe", PickState.Maybe),
        )

        assertIds(listOf("going", "also-going", "maybe"), sessions, ScheduleFilter(onlyFittingPlan = true), plan)
    }

    @Test
    fun filter_fittingPlanMovedPick_usesCurrentTime() {
        val sessions = listOf(
            session("moved", start = "16:00"),
            session("at-old-time", start = "12:00"),
            session("at-new-time", start = "16:30"),
        )
        val plan = plan(pick("moved", PickState.Going, "12:00"))

        assertIds(listOf("moved", "at-old-time"), sessions, ScheduleFilter(onlyFittingPlan = true), plan)
    }

    @Test
    fun filter_fittingPlanCancelledPick_hidesNothing() {
        val sessions = listOf(session("dropped", cancelled = true), session("same-time"))
        val plan = plan(pick("dropped", PickState.Going))

        assertIds(listOf("dropped", "same-time"), sessions, ScheduleFilter(onlyFittingPlan = true), plan)
    }

    @Test
    fun filter_fittingPlanPickOutsideList_doesNotBlock() {
        val sessions = listOf(session("same-time"), session("later", start = "13:00"))
        val plan = plan(pick("gone", PickState.Going, "12:00"))

        assertIds(listOf("same-time", "later"), sessions, ScheduleFilter(onlyFittingPlan = true), plan)
    }

    private val searchable = listOf(
        session("title", title = "Löten für Anfänger"),
        session("speaker", speakers = listOf("Ada", "Zoë Faßbender")),
        session("abstract-de", abstract = LocalizedText("Funkwellen", null)),
        session("abstract-en", abstract = LocalizedText(null, "radio waves")),
        session("description-de", description = LocalizedText("Schlösser öffnen", null)),
        session("description-en", description = LocalizedText(null, "picking locks")),
        session("room", title = "Plain"),
        session("location", roomId = null, locationText = "Assembly Chaos West"),
    )

    @Test
    fun filter_query_searchesEveryText() {
        assertIds(listOf("speaker"), searchable, ScheduleFilter(query = "faßbender"))
        assertIds(listOf("abstract-de"), searchable, ScheduleFilter(query = "funkwellen"))
        assertIds(listOf("abstract-en"), searchable, ScheduleFilter(query = "radio"))
        assertIds(listOf("description-de"), searchable, ScheduleFilter(query = "schlösser"))
        assertIds(listOf("description-en"), searchable, ScheduleFilter(query = "picking"))
        assertIds(listOf("location"), searchable, ScheduleFilter(query = "chaos west"))
        assertIds(searchable.map { it.id.value } - "location", searchable, ScheduleFilter(query = "zuse"))
    }

    @Test
    fun prepareSearch_beforeTheFirstQuery_leavesNoTextToRead() {
        val sessions = listOf(session("prepared", title = "Löten"), session("without a room", roomId = null))

        sessions.prepareSearch(rooms)

        val prepared = sessions.map { checkNotNull(searchTexts[it.id]) }
        assertEquals(listOf(saal.name, null), prepared.map { it.roomName })
        assertIds(listOf("prepared"), sessions, ScheduleFilter(query = "loten"))
        assertEquals(prepared, sessions.map { searchTexts[it.id] })
    }

    @Test
    fun filter_query_findsStageByWhatPeopleCallIt() {
        val sessions = listOf(
            session("on-stage", roomId = access.id),
            session("about-access", title = "Access control", roomId = workshop.id),
        )

        assertIds(listOf("on-stage", "about-access"), sessions, ScheduleFilter(query = "access"))
        assertIds(listOf("on-stage"), sessions, ScheduleFilter(query = "saal access"))
        assertIds(listOf("on-stage"), sessions, ScheduleFilter(query = "Hall access"))
    }

    @Test
    fun filter_query_requiresEveryWord() {
        assertIds(listOf("title"), searchable, ScheduleFilter(query = "  anfänger \t LÖT "))
        assertIds(emptyList(), searchable, ScheduleFilter(query = "löten funkwellen"))
    }

    @Test
    fun filter_query_ignoresDiacritics() {
        assertIds(listOf("title"), searchable, ScheduleFilter(query = "loten"))
        assertIds(listOf("speaker"), searchable, ScheduleFilter(query = "ZOE"))
        // Decomposed input: an o followed by a combining diaeresis.
        assertIds(listOf("title"), searchable, ScheduleFilter(query = "lo\u0308ten"))
    }

    @Test
    fun filter_query_seesChangedTextsOfKnownSession() {
        val query = ScheduleFilter(query = "lockpicking")
        assertIds(listOf("changed"), listOf(session("changed", title = "Lockpicking")), query)

        assertIds(emptyList(), listOf(session("changed", title = "Soldering")), query)
    }

    @Test
    fun filter_query_seesRenamedRoom() {
        val sessions = listOf(session("talk"))
        assertIds(listOf("talk"), sessions, ScheduleFilter(query = "zuse"))

        val renamed = mapOf(saal.id to saal.copy(name = "Saal Ada"))
        assertEquals(emptyList(), sessions.filteredBy(ScheduleFilter(query = "zuse"), noPlan, renamed))
        assertEquals(sessions, sessions.filteredBy(ScheduleFilter(query = "ada"), noPlan, renamed))
    }

    @Test
    fun filter_query_spellsOutLigatures() {
        val sessions = listOf(
            session("street", title = "Straße"),
            session("capital", title = "STRAẞE"),
            session("ligatures", title = "Æther Œuvre"),
        )

        assertIds(listOf("street", "capital"), sessions, ScheduleFilter(query = "strasse"))
        assertIds(listOf("street", "capital"), sessions, ScheduleFilter(query = "straße"))
        assertIds(listOf("ligatures"), sessions, ScheduleFilter(query = "aether oeuvre"))
    }

    @Test
    fun activeCount_defaults_isZero() {
        assertEquals(0, ScheduleFilter().activeCount)
    }

    @Test
    fun activeCount_queryOnly_isZero() {
        assertEquals(0, ScheduleFilter(query = "loten").activeCount)
    }

    @Test
    fun activeCount_everyGroup_countsOnce() {
        val filter = ScheduleFilter(
            kinds = setOf(SessionKind.Workshop, SessionKind.Tour),
            tracks = setOf(Track.Art),
            languages = setOf("de", "en"),
            halls = setOf(Hall.A1, Hall.B1),
            stages = setOf("access"),
            startFrom = LocalTime(12, 0),
            startUntil = LocalTime(14, 0),
            onlyWithoutRecording = true,
            onlyFittingPlan = true,
            showDismissed = true,
            onlyNew = true,
        )

        assertEquals(8, filter.activeCount)
    }

    @Test
    fun activeCount_windowWithEqualSides_isZero() {
        assertEquals(0, window("12:00", "12:00").activeCount)
        assertEquals(1, window(null, "12:00").activeCount)
    }

    private fun assertIds(
        expected: List<String>,
        sessions: List<Session>,
        filter: ScheduleFilter,
        plan: Plan = noPlan,
    ) {
        assertEquals(expected, sessions.filteredBy(filter, plan, rooms).map { it.id.value })
    }

    private fun window(from: String?, until: String?) =
        ScheduleFilter(startFrom = from?.let(LocalTime::parse), startUntil = until?.let(LocalTime::parse))

    /** A time on the first congress day; times before 06:00 are in the following night. */
    private fun instant(time: String): Instant {
        val date = if (time < "06:00") "2026-12-28" else "2026-12-27"
        return Instant.parse("${date}T$time:00+01:00")
    }

    private fun plan(vararg picks: PlannedSession, dismissed: Set<String> = emptySet()) =
        Plan(picks = picks.associateBy { it.id }, own = emptyList(), dismissed = dismissed)

    /** One hour long, as [session] makes them. */
    private fun pick(id: String, state: PickState, start: String = "12:00") =
        PlannedSession(SessionId(id), state, id, instant(start), instant(start) + 60.minutes, null)

    private fun session(
        id: String,
        title: String = id,
        start: String = "12:00",
        speakers: List<String> = emptyList(),
        roomId: RoomId? = saal.id,
        locationText: String? = null,
        kind: SessionKind = SessionKind.Community,
        track: Track? = null,
        languages: List<String> = listOf("en"),
        abstract: LocalizedText = LocalizedText(null, null),
        description: LocalizedText = LocalizedText(null, null),
        recordingPlanned: Boolean = false,
        cancelled: Boolean = false,
    ) = Session(
        id = SessionId(id),
        title = title,
        speakers = speakers,
        start = instant(start),
        end = instant(start) + 60.minutes,
        roomId = roomId,
        locationText = locationText,
        kind = kind,
        track = track,
        languages = languages,
        interpretation = emptyList(),
        abstract = abstract,
        description = description,
        recordingPlanned = recordingPlanned,
        hubUrl = "",
        repeatKey = id,
        cancelled = cancelled,
    )
}
