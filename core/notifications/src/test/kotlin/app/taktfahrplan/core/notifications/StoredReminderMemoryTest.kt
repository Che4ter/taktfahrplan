package app.taktfahrplan.core.notifications

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class StoredReminderMemoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val talk = Reminder(SessionId("talk"), "Talk", "Large hall", at("14:20"), leaveAt = null)
    private val late = talk.copy(sessionId = SessionId("late"), start = at("18:00"))
    private val ways = mapOf(
        talk.appointment to KnownWay(at("14:10"), isEstimate = false),
        late.appointment to KnownWay(at("17:48"), isEstimate = true),
    )

    @Test
    fun dismiss_newProcess_isRemembered() = runTest {
        val file = folder.root.resolve("reminders.preferences_pb")
        inProcess(file) { it.dismiss(talk, at("14:00")) }

        inProcess(file) { assertEquals(setOf(talk.appointment), it.dismissed()) }
    }

    @Test
    fun dismiss_later_forgetsWhatIsOver() = runTest {
        inProcess(folder.root.resolve("reminders.preferences_pb")) {
            it.dismiss(talk, at("14:00"))
            it.dismiss(late, at("17:50"))
            assertEquals(setOf(late.appointment), it.dismissed())

            // What the system reports when it takes a reminder back at the start.
            it.dismiss(late, at("18:00"))
            assertEquals(emptySet<String>(), it.dismissed())
        }
    }

    @Test
    fun knownWays_newProcess_areRemembered() = runTest {
        val file = folder.root.resolve("reminders.preferences_pb")
        inProcess(file) {
            assertEquals(emptyMap<String, KnownWay>(), it.knownWays())
            it.rememberWays(ways)
            assertEquals(ways, it.knownWays())
        }

        inProcess(file) {
            assertEquals(ways, it.knownWays())
            it.rememberWays(emptyMap())
        }

        inProcess(file) { assertEquals(emptyMap<String, KnownWay>(), it.knownWays()) }
    }

    @Test
    fun refreshOffset_isRandomPerDeviceAndStays() = runTest {
        val offsets = List(20) { device ->
            val file = folder.root.resolve("$device.preferences_pb")
            var first: Duration? = null
            inProcess(file) {
                first = it.refreshOffset()
                assertEquals(first, it.refreshOffset())
            }
            inProcess(file) { assertEquals(first, it.refreshOffset()) }
            checkNotNull(first)
        }

        assertTrue("$offsets", offsets.all { it in Duration.ZERO..4.minutes })
        assertTrue("$offsets", offsets.distinct().size > 10)
    }

    @Test
    fun permissionAsked_newProcess_isRemembered() = runTest {
        val file = folder.root.resolve("reminders.preferences_pb")
        inProcess(file) {
            assertFalse(it.permissionAsked.first())
            it.rememberPermissionAsked()
            assertTrue(it.permissionAsked.first())
        }

        inProcess(file) { assertTrue(it.permissionAsked.first()) }
    }

    @Test
    fun memory_fileCannotBeUsed_remembersUntilTheProcessEnds() = runTest {
        // A folder is no file, so neither reading nor writing works.
        inProcess(folder.newFolder("reminders.preferences_pb")) {
            it.dismiss(talk, at("14:00"))
            it.rememberPermissionAsked()
            it.rememberWays(ways)

            assertEquals(ways, it.knownWays())
            assertEquals(it.refreshOffset(), it.refreshOffset())
            assertEquals(setOf(talk.appointment), it.dismissed())
            assertTrue(it.permissionAsked.first())
        }
    }

    /** Opens the [file], and closes it again as the end of a process does. */
    private suspend fun TestScope.inProcess(file: File, use: suspend (StoredReminderMemory) -> Unit) {
        val process: CoroutineScope = this + Job(backgroundScope.coroutineContext.job)
        use(StoredReminderMemory(PreferenceDataStoreFactory.create(scope = process) { file }))
        process.coroutineContext.job.cancelAndJoin()
    }
}
