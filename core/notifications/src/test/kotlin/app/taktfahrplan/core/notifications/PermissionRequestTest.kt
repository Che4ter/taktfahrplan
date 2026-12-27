package app.taktfahrplan.core.notifications

import android.app.NotificationManager
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.testing.setPick
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PermissionRequestTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val request = app.notifications.permissionRequest
    private val manager = shadowOf(app.getSystemService(NotificationManager::class.java))

    init {
        manager.setNotificationsEnabled(false)
    }

    @Test
    fun due_firstGoing_isTrue() = app.scope.runTest {
        assertFalse(request.due.first())

        app.data.planRepository.setPick(app.talk.id, PickState.Maybe)
        assertFalse(request.due.first())

        app.data.planRepository.setPick(app.talk.id, PickState.Going)
        assertTrue(request.due.first())
    }

    @Test
    fun due_afterAsking_staysFalse() = app.scope.runTest {
        app.data.planRepository.setPick(app.talk.id, PickState.Going)

        request.onAsked()
        assertFalse(request.due.first())

        app.data.planRepository.setPick(app.talk.id, null)
        app.data.planRepository.setPick(app.talk.id, PickState.Going)
        assertFalse(request.due.first())
    }

    @Test
    fun due_nothingToAskFor_isFalse() = app.scope.runTest {
        app.data.planRepository.setPick(app.talk.id, PickState.Going)

        app.data.settingsRepository.update { it.copy(reminders = false) }
        assertFalse(request.due.first())

        app.data.settingsRepository.update { it.copy(reminders = true) }
        app.data.planRepository.unreadable = true
        assertFalse(request.due.first())

        app.data.planRepository.unreadable = false
        manager.setNotificationsEnabled(true)
        assertEquals(false, request.due.first())
    }
}
