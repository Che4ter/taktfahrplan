package app.taktfahrplan

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.testing.FakeClock
import app.taktfahrplan.core.testing.FakeScheduleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class WayActivityTest {
    private val application = ApplicationProvider.getApplicationContext<TestApplication>()
    private val way = Way("one", Instant.fromEpochSeconds(1_798_381_200))
    private val fork = Room(RoomId("room-fork"), "fork", Hall.B7, point = null, slug = "fork")
    private val data = FakeDataContainer(FakeScheduleRepository(emptyList(), mapOf(fork.id to fork)))

    @Before
    fun setUp() {
        application.container = AppContainer(data, FakeClock())
        shadowOf(application).checkActivities(true)
    }

    private fun installNavi() {
        val activity = ComponentName("app.congressnavi", "app.congressnavi.MainActivity")
        shadowOf(application.packageManager).run {
            addActivityIfNotPresent(activity)
            addIntentFilterForActivity(
                activity,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme("congressnavi")
                },
            )
        }
    }

    /** Returns the link that it opened. */
    private fun open(intent: Intent = wayIntent(application, way)): String? {
        val activity = Robolectric.buildActivity(WayActivity::class.java, intent).create().get()
        shadowOf(application.mainLooper).idle()
        assertTrue(activity.isFinishing)
        return shadowOf(application).nextStartedActivity?.dataString
    }

    @Test
    fun way_roomChosenByHand_startsThere() {
        installNavi()
        runBlocking { data.positionRepository.setRoom(fork.id) }

        assertEquals("congressnavi://to/one?from=fork&start=1798381200", open())
    }

    /** Whoever asks for the way to the room they chose is no longer there. */
    @Test
    fun way_toTheRoomChosenByHand_leavesTheStartToNavi() {
        installNavi()
        runBlocking { data.positionRepository.setRoom(fork.id) }

        assertEquals("congressnavi://to/fork?start=1798381200", open(wayIntent(application, way.copy(target = "fork"))))
    }

    @Test
    fun way_roomFromNaviOrNone_leavesTheStartToNavi() {
        installNavi()
        assertEquals("congressnavi://to/one?start=1798381200", open())

        data.positionRepository.navi = Position(fork.id, PositionSource.Navi, precisionMeters = 5.0)
        runBlocking { data.positionRepository.refresh() }
        assertEquals("congressnavi://to/one?start=1798381200", open())
    }

    @Test
    fun way_noAppAtAll_saysSo() {
        assertNull(open())

        assertEquals("No app can open this link", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun way_withoutWay_endsQuietly() {
        assertNull(open(Intent(application, WayActivity::class.java)))

        assertNull(ShadowToast.getLatestToast())
    }
}
