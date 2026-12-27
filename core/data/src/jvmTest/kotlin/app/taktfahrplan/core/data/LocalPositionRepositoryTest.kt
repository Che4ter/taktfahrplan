package app.taktfahrplan.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.NaviPosition
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class LocalPositionRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { folder.root.resolve("position.preferences_pb") }
    private val clock = FakeClock()

    /** What Congress Navi answers. */
    private var navi: suspend () -> NaviPosition? = { null }
    private val rooms = listOf("one" to 200.0, "two" to 230.0).map { (id, x) ->
        Room(RoomId(id), id, Hall.A4, MapPoint(level = 2, x, 300.0))
    }.associateBy { it.id }

    private fun TestScope.repository(store: DataStore<Preferences> = store(), clock: FakeClock = this@LocalPositionRepositoryTest.clock) =
        LocalPositionRepository(store, clock, flowOf(rooms), backgroundScope) { navi() }

    /** Lets Congress Navi say that the visitor was at [x] on the line from one room to the other. */
    private fun naviSays(x: Double, accuracy: Double = 5.0, at: Instant = clock.now(), speed: Double? = null) {
        navi = { NaviPosition(MapPoint(level = 2, x, 300.0), accuracy, at, speed) }
    }

    private fun TestScope.store(job: Job = Job(backgroundScope.coroutineContext[Job])) =
        preferencesStore(CoroutineScope(StandardTestDispatcher(testScheduler) + job)) { file.toOkioPath() }

    @Test
    fun position_changes_areStored() = runTest {
        val firstRun = Job()
        val repository = repository(store(firstRun))
        checkPosition(repository)
        repository.setRoom(RoomId("three"))
        firstRun.cancelAndJoin()

        val restarted = repository(store())
        assertEquals(chosen("three"), restarted.position.first())
        assertEquals(recentRooms, restarted.recentRooms.first())
    }

    @Test
    fun position_afterThreeHours_noLongerCounts() = runTest {
        val repository = repository(store())
        repository.setRoom(RoomId("one"))

        clock.advanceBy(3.hours - 1.minutes)
        assertEquals(chosen("one"), repository.position.first())
        clock.advanceBy(1.minutes)
        assertNull(repository.position.first())
        assertEquals(listOf(RoomId("one")), repository.recentRooms.first())
    }

    @Test
    fun lastSetAt_afterThePositionExpired_isStillKnown() = runTest {
        val repository = repository(store())
        assertNull(repository.lastSetAt.first())
        val then = clock.now()
        repository.setRoom(RoomId("one"))

        clock.advanceBy(24.hours)

        assertNull(repository.position.first())
        assertEquals(then, repository.lastSetAt.first())
    }

    @Test
    fun position_nextCongressDay_noLongerCounts() = runTest {
        val clock = FakeClock(Instant.parse("2026-12-28T05:30:00+01:00"))
        val repository = repository(store(), clock)
        repository.setRoom(RoomId("one"))

        clock.advanceBy(29.minutes)
        assertEquals(chosen("one"), repository.position.first())
        clock.advanceBy(1.minutes)
        assertNull(repository.position.first())
    }

    @Test
    fun position_clockSetFarBack_doesNotCount() = runTest {
        val repository = repository(store())
        repository.setRoom(RoomId("one"))

        clock.advanceBy((-3).hours)
        assertNull(repository.position.first())
    }

    @Test
    fun position_whileCollected_endsByItself() = runTest {
        val repository = repository(store())
        repository.setRoom(RoomId("one"))
        val seen = mutableListOf<Position?>()
        backgroundScope.launch { repository.position.toList(seen) }
        delay(1.minutes)

        clock.advanceBy(3.hours)
        delay(1.minutes)

        assertEquals(listOf(chosen("one"), null), seen)
    }

    @Test
    fun position_visibleAfterSleep_endsAtOnce() = runTest {
        val repository = repository(store())
        repository.setRoom(RoomId("one"))
        val seen = mutableListOf<Position?>()
        backgroundScope.launch { repository.position.toList(seen) }
        delay(2.seconds)

        clock.advanceBy(3.hours)
        clock.onAppVisible()
        delay(1.seconds)

        assertEquals(listOf(chosen("one"), null), seen)
    }

    @Test
    fun position_unusableFile_isUnknownAndSetRoomThrows() = runTest {
        file.resolve("not empty").mkdirs()
        val repository = repository(store())

        assertNull(repository.position.first())
        assertEquals(emptyList(), repository.recentRooms.first())
        assertFailsWith<StorageException> { repository.setRoom(RoomId("one")) }
    }

    @Test
    fun refresh_naviKnowsThePlace_isTheRoomNextToIt() = runTest {
        val repository = repository()
        naviSays(x = 205.0, accuracy = 6.0, speed = 1.2)

        repository.refresh()

        assertEquals(Position(RoomId("one"), PositionSource.Navi, 6.0), repository.position.first())
        assertEquals(1.2, repository.walkingSpeed.first())
        assertEquals(clock.now(), repository.lastMeasuredAt.first())
        assertNull(repository.lastSetAt.first())
        assertEquals(emptyList(), repository.recentRooms.first())
    }

    @Test
    fun refresh_naviIsNotSureAboutTheRoom_isAnEstimate() = runTest {
        val repository = repository()
        naviSays(x = 210.0, accuracy = 21.0)

        repository.refresh()

        assertEquals(Position(RoomId("one"), PositionSource.Navi, 21.0, isEstimate = true), repository.position.first())
    }

    @Test
    fun position_roomChosenLaterThanMeasured_isTheChosenOne() = runTest {
        val repository = repository()
        naviSays(x = 200.0, at = clock.now() - 5.minutes)
        repository.setRoom(RoomId("two"))

        repository.refresh()
        assertEquals(chosen("two"), repository.position.first())

        clock.advanceBy(1.minutes)
        naviSays(x = 200.0)
        repository.refresh()
        assertEquals(RoomId("one"), repository.position.first()?.roomId)

        clock.advanceBy(1.minutes)
        repository.setRoom(RoomId("two"))
        assertEquals(chosen("two"), repository.position.first())
    }

    @Test
    fun position_measuredFifteenMinutesAgo_noLongerCounts() = runTest {
        val repository = repository()
        repository.setRoom(RoomId("two"))
        clock.advanceBy(1.minutes)
        val measured = clock.now()
        naviSays(x = 200.0, speed = 1.2)
        repository.refresh()

        clock.advanceBy(15.minutes - 1.seconds)
        assertEquals(RoomId("one"), repository.position.first()?.roomId)
        clock.advanceBy(1.seconds)

        assertEquals(chosen("two"), repository.position.first())
        assertNull(repository.walkingSpeed.first())
        assertEquals(measured, repository.lastMeasuredAt.first())
    }

    @Test
    fun refresh_oldOrFromTheFutureOrFarFromEveryRoom_changesNothing() = runTest {
        val repository = repository()
        repository.setRoom(RoomId("two"))

        clock.advanceBy(30.minutes)
        naviSays(x = 200.0, at = clock.now() - 15.minutes - 1.seconds, speed = 1.2)
        repository.refresh()
        assertEquals(chosen("two"), repository.position.first())
        naviSays(x = 200.0, at = clock.now() + 1.seconds, speed = 1.2)
        repository.refresh()
        assertEquals(chosen("two"), repository.position.first())
        assertNull(repository.walkingSpeed.first())
        naviSays(x = 300.0)
        repository.refresh()

        assertEquals(chosen("two"), repository.position.first())
        assertNull(repository.lastMeasuredAt.first())
    }

    /** The visitor can take the place back in the other app. */
    @Test
    fun refresh_naviKnowsNothingAnyMore_forgetsWhatItSaid() = runTest {
        val repository = repository()
        naviSays(x = 200.0, speed = 1.2)
        repository.refresh()
        navi = { null }

        repository.refresh()

        assertNull(repository.position.first())
        assertNull(repository.walkingSpeed.first())
    }

    /** Where the visitor was is in no file, also not for a moment. */
    @Test
    fun position_measured_isGoneAfterARestart() = runTest {
        val firstRun = Job()
        val repository = repository(store(firstRun))
        naviSays(x = 200.0, speed = 1.2)
        repository.refresh()
        val before = repository.lastMeasuredAt.first()
        firstRun.cancelAndJoin()

        val restarted = repository()

        assertNull(restarted.position.first())
        assertNull(restarted.walkingSpeed.first())
        assertEquals(before, restarted.lastMeasuredAt.first())
    }

    @Test
    fun refresh_naviHangs_isAskedOnlyOnce() = runTest {
        var asked = 0
        navi = {
            asked++
            awaitCancellation()
        }
        val repository = repository()

        repeat(3) { assertNull(withTimeoutOrNull(1.seconds) { repository.refresh() }) }

        assertEquals(1, asked)
        assertNull(repository.position.first())
    }
}
