package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.going
import app.taktfahrplan.core.model.PlanFixtures.maybe
import app.taktfahrplan.core.model.PlanFixtures.own
import app.taktfahrplan.core.model.PlanFixtures.session
import app.taktfahrplan.core.model.TimelineEntry.Conflict
import app.taktfahrplan.core.model.TimelineEntry.Gap
import app.taktfahrplan.core.model.TimelineEntry.Single
import app.taktfahrplan.core.model.TimelineEntry.Walk
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class PlanTimelineTest {
    private val walking = MeasuredWalks(
        mapOf(
            RoomId("one") to mapOf(RoomId("two") to 10, RoomId("side") to 5),
            RoomId("two") to mapOf(RoomId("one") to 12),
            RoomId("side") to mapOf(RoomId("two") to 8),
        ),
    ).among(emptyList())

    @Test
    fun timeline_emptyPlan_isEmpty() {
        assertEquals(emptyList(), timeline(emptyList(), candidates = listOf(session("x", "15:00", "16:00"))))
    }

    @Test
    fun timeline_unorderedItems_areSortedByStart() {
        val first = going(session("a", "15:00", "16:00"))
        val second = own(1, "16:00", "17:00")
        val third = maybe(session("b", "17:00", "18:00"))

        assertEquals(listOf(Single(first), Single(second), Single(third)), timeline(listOf(third, first, second)))
    }

    @Test
    fun timeline_chainOfOverlaps_isOneConflict() {
        val a = going(session("a", "15:40", "16:20"))
        val b = own(1, "16:10", "16:50")
        val c = maybe(session("c", "16:30", "17:50"))
        val d = going(session("d", "17:50", "18:00"))

        assertEquals(listOf(Conflict(listOf(a, b, c)), Single(d)), timeline(listOf(d, c, b, a)))
    }

    @Test
    fun timeline_shortItemInsideLongOne_doesNotCutTheConflict() {
        val long = going(session("long", "15:00", "18:00"))
        val short = going(session("short", "15:10", "15:20"))
        val late = going(session("late", "17:00", "19:00"))

        assertEquals(listOf(Conflict(listOf(long, short, late))), timeline(listOf(long, short, late)))
    }

    @Test
    fun timeline_overlappingOwnEntries_areAConflict() {
        val one = own(1, "15:00", "16:00")
        val other = own(2, "15:30", "16:30")

        assertEquals(listOf(Conflict(listOf(one, other))), timeline(listOf(one, other)))
    }

    @Test
    fun timeline_watchLater_isLeftOut() {
        val later = PlanItem.Picked(session("later", "15:00", "16:00"), PickState.WatchLater)
        val going = going(session("a", "15:00", "16:00"))

        assertEquals(listOf(Single(going)), timeline(listOf(later, going)))
    }

    @Test
    fun timeline_cancelledSession_blocksNothing() {
        val before = going(session("a", "15:00", "16:00", room = "one"))
        val cancelled = going(session("x", "15:30", "17:00", room = "side", cancelled = true))
        val inGap = going(session("y", "16:10", "16:40", room = "side", cancelled = true))
        val after = going(session("b", "17:00", "18:00", room = "two"))

        assertEquals(
            listOf(
                Single(before),
                Single(cancelled),
                Gap(at("16:00"), at("17:00"), emptyList()),
                Single(inGap),
                Walk(minutes = 10, tooShort = false),
                Single(after),
            ),
            timeline(listOf(before, cancelled, inGap, after)),
        )
    }

    @Test
    fun timeline_gapShorterThanWalk_isMarked() {
        val from = going(session("a", "15:00", "16:00", room = "one"))

        assertEquals(Walk(10, tooShort = true), walkTo(from, start = "16:09"))
        assertEquals(Walk(10, tooShort = false), walkTo(from, start = "16:10"))
        assertEquals(Walk(10, tooShort = true), walkTo(from, start = "16:00"))
    }

    @Test
    fun timeline_sameOrUnknownRoom_hasNoWalk() {
        val from = going(session("a", "15:00", "16:00", room = "one"))
        for (room in listOf("one", "unlisted", null)) {
            val to = going(session("b", "16:00", "17:00", room = room))

            assertEquals(listOf(Single(from), Single(to)), timeline(listOf(from, to)), "$room")
        }
    }

    @Test
    fun timeline_ownEntryWithRoom_hasWalks() {
        val items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            own(1, "16:05", "17:00", room = "side"),
            going(session("b", "17:08", "18:00", room = "two")),
        )

        assertEquals(
            listOf(Single(items[0]), Walk(5, tooShort = false), Single(items[1]), Walk(8, tooShort = false), Single(items[2])),
            timeline(items),
        )
    }

    @Test
    fun timeline_aroundConflict_walksFromLastEndToFirstStart() {
        val items = listOf(
            going(session("a", "15:00", "16:55", room = "one")),
            going(session("b", "15:30", "16:00", room = "side")),
            going(session("c", "17:00", "18:00", room = "two")),
            going(session("d", "17:30", "19:00", room = "one")),
        )

        assertEquals(
            listOf(Conflict(items.take(2)), Walk(10, tooShort = true), Conflict(items.drop(2))),
            timeline(items),
        )
    }

    @Test
    fun timeline_gap_startsAtThirtyMinutes() {
        val before = own(1, "15:00", "16:00")
        val short = own(2, "16:29", "17:00")
        val long = own(3, "17:30", "18:00")

        assertEquals(
            listOf(Single(before), Single(short), Gap(at("17:00"), at("17:30"), emptyList()), Single(long)),
            timeline(listOf(before, short, long)),
        )
    }

    @Test
    fun timeline_gapCandidates_respectWalkingBothWays() {
        // 5 minutes from the previous room, 8 minutes to the next one.
        val candidates = listOf(
            session("exact", "16:05", "16:52", room = "side"),
            session("startsTooEarly", "16:04", "16:30", room = "side"),
            session("endsTooLate", "16:20", "16:53", room = "side"),
        )

        assertEquals(listOf(SessionId("exact")), gapBetweenRooms(candidates).fitting)
    }

    @Test
    fun timeline_gapCandidateWithUnknownRoom_needsNoWalk() {
        val candidates = listOf(
            session("unlisted", "16:00", "17:00", room = "unlisted"),
            session("noRoom", "16:00", "17:00"),
            session("overlapsBefore", "15:59", "16:30"),
            session("overlapsAfter", "16:30", "17:01"),
        )

        assertEquals(listOf(SessionId("noRoom"), SessionId("unlisted")), gapBetweenRooms(candidates).fitting)
    }

    @Test
    fun timeline_gapCandidates_areOrderedByStartAndGap() {
        val items = listOf(own(1, "10:00", "11:00"), own(2, "12:00", "13:00"), own(3, "14:00", "15:00"))
        val candidates = listOf(
            session("late", "13:30", "14:00"),
            session("outside", "15:00", "16:00"),
            session("second", "11:30", "12:00"),
            session("during", "12:00", "13:00"),
            session("first", "11:00", "11:40"),
            session("early", "13:00", "13:30"),
        )

        val fitting = timeline(items, candidates).filterIsInstance<Gap>().map { gap -> gap.fitting.map { it.value } }

        assertEquals(listOf(listOf("first", "second"), listOf("early", "late")), fitting)
    }

    @Test
    fun timeline_nowInsideGap_countsOnlyTheRest() {
        val items = listOf(own(1, "15:00", "16:00"), own(2, "18:00", "19:00"))
        val candidates = listOf(session("missed", "16:30", "17:00"), session("open", "17:00", "17:30"))

        val gaps = timeline(items, candidates, now = "16:40").filterIsInstance<Gap>()

        assertEquals(listOf(Gap(at("16:40"), at("18:00"), listOf(SessionId("open")))), gaps)
    }

    @Test
    fun timeline_nowInsideGap_stillNeedsTheWalk() {
        val items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "18:00", "19:00", room = "two")),
        )
        val candidates = listOf(
            session("unreachable", "16:44", "17:00", room = "side"),
            session("reachable", "16:45", "17:00", room = "side"),
        )

        val gap = timeline(items, candidates, now = "16:40").filterIsInstance<Gap>().single()

        assertEquals(listOf(SessionId("reachable")), gap.fitting)
    }

    @Test
    fun timeline_gapMostlyOrFullyPast_isDropped() {
        val items = listOf(own(1, "15:00", "16:00"), own(2, "18:00", "19:00"))

        assertEquals(items.map(::Single), timeline(items, now = "17:31"))
        assertEquals(items.map(::Single), timeline(items, now = "20:00"))
    }

    @Test
    fun timeline_nowBeforeGap_changesNothing() {
        val items = listOf(own(1, "15:00", "16:00"), own(2, "18:00", "19:00"))

        assertEquals(timeline(items), timeline(items, now = "15:30"))
    }

    @Test
    fun timeline_equalTimes_doesNotDependOnInputOrder() {
        val items = listOf(
            // Equal ends in different rooms, so the walk depends on which one counts as last.
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "15:00", "16:00", room = "side")),
            own(1, "15:00", "16:00"),
            own(2, "15:00", "16:00"),
            going(session("x", "16:10", "16:20", cancelled = true)),
            going(session("y", "16:10", "16:20", cancelled = true)),
            // Equal starts, so the walk depends on which one counts as first.
            going(session("c", "17:00", "18:00", room = "two")),
            going(session("d", "17:00", "18:00", room = "one")),
        )
        val expected = listOf(
            Conflict(items.subList(0, 4)),
            Gap(at("16:00"), at("17:00"), emptyList()),
            Single(items[4]),
            Single(items[5]),
            Walk(10, tooShort = false),
            Conflict(items.subList(6, 8)),
        )
        val random = Random(10)

        repeat(50) { assertEquals(expected, timeline(items.shuffled(random))) }
    }

    @Test
    fun timeline_gapAroundConflicts_runsFromLastEndToFirstStart() {
        val items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "15:30", "15:50", room = "two")),
            going(session("c", "17:00", "18:00", room = "two")),
            going(session("d", "17:10", "17:20", room = "one")),
        )
        // 5 minutes from the room of a, 8 minutes to the room of c.
        val candidates = listOf(
            session("beforeLastEnd", "15:55", "16:30"),
            session("startsTooEarly", "16:04", "16:30", room = "side"),
            session("exact", "16:05", "16:52", room = "side"),
            session("endsTooLate", "16:20", "16:53", room = "side"),
            session("afterFirstStart", "16:40", "17:05"),
        )

        assertEquals(
            listOf(
                Conflict(items.take(2)),
                Gap(at("16:00"), at("17:00"), listOf(SessionId("exact"))),
                Walk(10, tooShort = false),
                Conflict(items.drop(2)),
            ),
            timeline(items, candidates),
        )
    }

    @Test
    fun timeline_newRoomInKnownHall_hasEstimatedWalk() {
        val times = MeasuredWalks(
            minutes = mapOf(RoomId("one") to mapOf(RoomId("two") to 10, RoomId("side") to 5)),
            halls = mapOf(RoomId("one") to Hall.A1, RoomId("two") to Hall.B1, RoomId("side") to Hall.B1),
        ).among(listOf(Room(RoomId("new"), "New", Hall.B1, point = null)))
        val items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "16:11", "17:00", room = "new")),
        )

        val walk = buildTimeline(items, emptyList(), times, now = null).filterIsInstance<Walk>().single()

        assertEquals(Walk(12, tooShort = true, isEstimate = true), walk)
    }

    @Test
    fun timeline_gapCandidateInTheSameRoom_needsNoWalk() {
        val sameRoomListed = MeasuredWalks(mapOf(RoomId("one") to mapOf(RoomId("one") to 3))).among(emptyList())
        val items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "17:00", "18:00", room = "one")),
        )
        val candidates = listOf(session("x", "16:00", "17:00", room = "one"))

        val gap = buildTimeline(items, candidates, sameRoomListed, now = null).filterIsInstance<Gap>().single()

        assertEquals(listOf(SessionId("x")), gap.fitting)
    }

    @Test
    fun timeline_thirtyMinutesLeftAfterNow_isStillAGap() {
        val items = listOf(own(1, "15:00", "16:00"), own(2, "18:00", "19:00"))
        val candidates = listOf(session("x", "17:30", "18:00"))

        val gaps = timeline(items, candidates, now = "17:30").filterIsInstance<Gap>()

        assertEquals(listOf(Gap(at("17:30"), at("18:00"), listOf(SessionId("x")))), gaps)
    }

    @Test
    fun timeline_nowInLaterGap_dropsOnlyTheEarlierOne() {
        val items = listOf(own(1, "10:00", "11:00"), own(2, "12:00", "13:00"), own(3, "15:00", "16:00"))
        val candidates = listOf(
            session("past", "11:10", "11:40"),
            session("missed", "13:10", "13:40"),
            session("open", "14:00", "14:30"),
        )

        val gaps = timeline(items, candidates, now = "13:30").filterIsInstance<Gap>()

        assertEquals(listOf(Gap(at("13:30"), at("15:00"), listOf(SessionId("open")))), gaps)
    }

    private fun timeline(items: List<PlanItem>, candidates: List<Session> = emptyList(), now: String? = null) =
        buildTimeline(items, candidates, walking, now?.let(::at))

    private fun walkTo(from: PlanItem, start: String): TimelineEntry {
        val entries = timeline(listOf(from, going(session("b", start, "17:00", room = "two"))))
        assertEquals(3, entries.size)
        return entries[1]
    }

    private fun gapBetweenRooms(candidates: List<Session>): Gap = timeline(
        items = listOf(
            going(session("a", "15:00", "16:00", room = "one")),
            going(session("b", "17:00", "18:00", room = "two")),
        ),
        candidates = candidates,
    ).filterIsInstance<Gap>().single()
}
