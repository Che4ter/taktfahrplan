package app.taktfahrplan.core.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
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

    private fun TestScope.store(job: Job = Job(backgroundScope.coroutineContext[Job])) =
        preferencesStore(CoroutineScope(StandardTestDispatcher(testScheduler) + job)) { file.toOkioPath() }

    @Test
    fun position_changes_areStored() = runTest {
        val firstRun = Job()
        val repository = LocalPositionRepository(store(firstRun), clock)
        checkPosition(repository)
        repository.setRoom(RoomId("three"))
        firstRun.cancelAndJoin()

        val restarted = LocalPositionRepository(store(), clock)
        assertEquals(chosen("three"), restarted.position.first())
        assertEquals(recentRooms, restarted.recentRooms.first())
    }

    @Test
    fun position_afterThreeHours_noLongerCounts() = runTest {
        val repository = LocalPositionRepository(store(), clock)
        repository.setRoom(RoomId("one"))

        clock.advanceBy(3.hours - 1.minutes)
        assertEquals(chosen("one"), repository.position.first())
        clock.advanceBy(1.minutes)
        assertNull(repository.position.first())
        assertEquals(listOf(RoomId("one")), repository.recentRooms.first())
    }

    @Test
    fun lastSetAt_afterThePositionExpired_isStillKnown() = runTest {
        val repository = LocalPositionRepository(store(), clock)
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
        val repository = LocalPositionRepository(store(), clock)
        repository.setRoom(RoomId("one"))

        clock.advanceBy(29.minutes)
        assertEquals(chosen("one"), repository.position.first())
        clock.advanceBy(1.minutes)
        assertNull(repository.position.first())
    }

    @Test
    fun position_clockSetFarBack_doesNotCount() = runTest {
        val repository = LocalPositionRepository(store(), clock)
        repository.setRoom(RoomId("one"))

        clock.advanceBy((-3).hours)
        assertNull(repository.position.first())
    }

    @Test
    fun position_whileCollected_endsByItself() = runTest {
        val repository = LocalPositionRepository(store(), clock)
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
        val repository = LocalPositionRepository(store(), clock)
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
        val repository = LocalPositionRepository(store(), clock)

        assertNull(repository.position.first())
        assertEquals(emptyList(), repository.recentRooms.first())
        assertFailsWith<StorageException> { repository.setRoom(RoomId("one")) }
    }

    @Test
    fun position_unknownSource_isUnknown() = runTest {
        val store = store()
        val repository = LocalPositionRepository(store, clock)
        repository.setRoom(RoomId("one"))
        store.edit { it[stringPreferencesKey("source")] = "Smell" }

        assertNull(repository.position.first())
    }
}
