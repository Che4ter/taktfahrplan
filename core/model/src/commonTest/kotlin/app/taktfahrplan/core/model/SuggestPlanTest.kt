package app.taktfahrplan.core.model

import app.taktfahrplan.core.model.PlanFixtures.at
import app.taktfahrplan.core.model.PlanFixtures.going
import app.taktfahrplan.core.model.PlanFixtures.ids
import app.taktfahrplan.core.model.PlanFixtures.maybe
import app.taktfahrplan.core.model.PlanFixtures.own
import app.taktfahrplan.core.model.PlanFixtures.session
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SuggestPlanTest {
    @Test
    fun suggest_chainOfThree_keepsBothEnds() {
        val suggestion = suggest(
            going(session("a", "15:40", "16:20")),
            going(session("b", "16:10", "16:50")),
            going(session("c", "16:30", "17:50")),
        )

        assertEquals(PlanSuggestion(keep = ids("a", "c"), watchLater = ids("b"), drop = ids()), suggestion)
    }

    @Test
    fun suggest_recordedAgainstUnrecorded_keepsUnrecorded() {
        val suggestion = suggest(
            going(session("b", "15:00", "16:00", recorded = true)),
            going(session("a", "15:30", "16:30", recorded = false)),
        )

        assertEquals(PlanSuggestion(keep = ids("a"), watchLater = ids("b"), drop = ids()), suggestion)
    }

    @Test
    fun suggest_unrecordedSessionNotKept_isDropped() {
        val suggestion = suggest(
            going(session("a", "15:00", "16:00")),
            maybe(session("b", "15:30", "16:30", recorded = false)),
        )

        assertEquals(PlanSuggestion(keep = ids("a"), watchLater = ids(), drop = ids("b")), suggestion)
    }

    @Test
    fun suggest_laterRepeat_yieldsToSessionWithout() {
        val suggestion = suggest(
            conflict = listOf(going(session("a", "15:00", "16:00")), going(session("b", "15:30", "16:30"))),
            hasLaterRepeat = { it.id == SessionId("a") },
        )

        assertEquals(ids("b"), suggestion.keep)
    }

    @Test
    fun suggest_ownEntry_isNeverDropped() {
        val suggestion = suggest(
            own(1, "15:00", "16:00"),
            going(session("during", "15:10", "15:50", recorded = false)),
            going(session("after", "16:00", "17:00")),
        )

        assertEquals(PlanSuggestion(keep = ids("after"), watchLater = ids(), drop = ids("during")), suggestion)
    }

    @Test
    fun suggest_ownEntryAgainstHeavierSessions_isNeverDropped() {
        // 70 sessions of weight 15 outweigh the 1000 of an own entry.
        val start = at("10:00")
        val sessions = List(70) {
            going(session("s$it", start + it.minutes, start + (it + 1).minutes, recorded = false))
        }

        val suggestion = suggest(sessions + own(1, "10:00", "11:10"), hasLaterRepeat = { false })

        assertEquals(ids(), suggestion.keep)
    }

    @Test
    fun suggest_overlappingOwnEntries_bothPushSessionsOut() {
        val suggestion = suggest(
            own(1, "15:00", "16:00"),
            own(2, "15:30", "16:30"),
            going(session("first", "14:30", "15:10")),
            going(session("second", "16:10", "17:00")),
            maybe(session("free", "16:30", "17:30")),
        )

        assertEquals(PlanSuggestion(ids("free"), ids("first", "second"), ids()), suggestion)
    }

    @Test
    fun suggest_touchingSessions_areBothKept() {
        val suggestion = suggest(
            going(session("a", "15:00", "16:00")),
            going(session("b", "16:00", "17:00")),
        )

        assertEquals(ids("a", "b"), suggestion.keep)
    }

    @Test
    fun suggest_equalWeight_prefersMoreSessions() {
        // Going with a later repeat and no recording weighs 12, just as three times Maybe.
        val suggestion = suggest(
            conflict = listOf(
                going(session("long", "15:00", "18:00", recorded = false)),
                maybe(session("a", "15:00", "16:00")),
                maybe(session("b", "16:00", "17:00")),
                maybe(session("c", "17:00", "18:00")),
            ),
            hasLaterRepeat = { it.id == SessionId("long") },
        )

        assertEquals(ids("a", "b", "c"), suggestion.keep)
    }

    @Test
    fun suggest_equalWeightAndCount_prefersEarlierStart() {
        val early = going(session("z", "15:00", "16:00"))
        val late = going(session("a", "15:30", "15:50"))

        assertEquals(ids("z"), suggest(early, late).keep)
        assertEquals(ids("z"), suggest(late, early).keep)
    }

    @Test
    fun suggest_equalWeightAndTimes_doesNotDependOnOrder() {
        val one = going(session("a", "15:00", "16:00"))
        val other = going(session("b", "15:00", "16:00"))

        assertEquals(suggest(one, other), suggest(other, one))
    }

    @Test
    fun suggest_cancelledAndWatchLater_takeNoPart() {
        val suggestion = suggest(
            going(session("cancelled", "15:00", "16:00", recorded = false, cancelled = true)),
            PlanItem.Picked(session("later", "15:00", "16:00", recorded = false), PickState.WatchLater),
            maybe(session("a", "15:00", "16:00")),
        )

        assertEquals(PlanSuggestion(keep = ids("a"), watchLater = ids(), drop = ids()), suggestion)
    }

    @Test
    fun suggest_noItems_isEmpty() {
        assertEquals(PlanSuggestion(ids(), ids(), ids()), suggest())
    }

    @Test
    fun suggest_randomGroups_matchBruteForce() {
        val random = Random(40)
        repeat(400) { round ->
            val items = List(random.nextInt(0, 11)) { randomItem(it, random) }
            val repeats = items.sessions().filter { random.nextInt(4) == 0 }.map { it.id }.toSet()

            val suggestion = suggest(items.shuffled(random)) { it.id in repeats }

            val kept = items.filterIsInstance<PlanItem.Picked>().filter { it.session.id in suggestion.keep }
            val message = "round $round: $items, repeats $repeats"
            assertTrue(isAllowed(kept, items), message)
            assertEquals(bruteForce(items, repeats), rank(kept, repeats), message)

            val left = items.sessions().filter { it.id !in suggestion.keep }
            assertEquals(left.filter { it.recordingPlanned }.map { it.id }.toSet(), suggestion.watchLater, message)
            assertEquals(left.filterNot { it.recordingPlanned }.map { it.id }.toSet(), suggestion.drop, message)
        }
    }

    private data class Rank(val weight: Int, val count: Int, val starts: List<Instant>)

    private fun randomItem(index: Int, random: Random): PlanItem {
        val start = at("12:00") + (random.nextInt(0, 24) * 10).minutes
        val end = start + (random.nextInt(1, 10) * 10).minutes
        if (random.nextInt(8) == 0) return PlanItem.Own(index.toLong(), "own", start, end)
        val session = session("s$index", start, end, recorded = random.nextBoolean())
        return if (random.nextBoolean()) going(session) else maybe(session)
    }

    private fun bruteForce(items: List<PlanItem>, repeats: Set<SessionId>): Rank {
        val picks = items.filterIsInstance<PlanItem.Picked>()
        val earlierStarts = Comparator<Rank> { a, b ->
            a.starts.zip(b.starts).map { (one, other) -> other.compareTo(one) }.firstOrNull { it != 0 } ?: 0
        }
        return (0 until (1 shl picks.size))
            .map { mask -> picks.filterIndexed { index, _ -> mask and (1 shl index) != 0 } }
            .filter { isAllowed(it, items) }
            .map { rank(it, repeats) }
            .maxWith(compareBy<Rank> { it.weight }.thenBy { it.count }.then(earlierStarts))
    }

    private fun rank(picks: List<PlanItem.Picked>, repeats: Set<SessionId>) = Rank(
        weight = picks.sumOf {
            (if (it.state == PickState.Going) 10 else 4) +
                (if (it.session.recordingPlanned) 0 else 5) -
                (if (it.session.id in repeats) 3 else 0)
        },
        count = picks.size,
        starts = picks.map { it.session.start }.sorted(),
    )

    private fun isAllowed(picks: List<PlanItem.Picked>, items: List<PlanItem>): Boolean {
        val own = items.filterIsInstance<PlanItem.Own>().map { it.start to it.end }
        val times = picks.map { it.session.start to it.session.end }
        return times.withIndex().all { (index, time) ->
            (own + times.drop(index + 1)).none { it.first < time.second && time.first < it.second }
        }
    }

    private fun List<PlanItem>.sessions() = filterIsInstance<PlanItem.Picked>().map { it.session }

    private fun suggest(vararg conflict: PlanItem) = suggest(conflict.toList()) { false }
}
