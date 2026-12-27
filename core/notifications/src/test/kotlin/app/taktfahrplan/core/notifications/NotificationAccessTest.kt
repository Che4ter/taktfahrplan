package app.taktfahrplan.core.notifications

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class NotificationAccessTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val access = app.notifications.access
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Test
    fun current_appOrChannelOff_isNotAllowed() {
        assertTrue(access.current().allowed)

        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(false, access.current().allowed)
        assertEquals(false, access.current().onlyRemindersOff)

        shadowOf(manager).setNotificationsEnabled(true)
        assertEquals(false, access.current().onlyRemindersOff)
        manager.getNotificationChannel(REMINDER_CHANNEL).importance = NotificationManager.IMPORTANCE_NONE
        assertEquals(false, access.current().allowed)
        assertTrue(access.current().onlyRemindersOff)
    }

    @Test
    @Config(sdk = [34])
    fun current_api34_hasNoLiveUpdates() {
        assertNull(access.current().liveUpdates)
    }

    /** The first Android 16 knows the setting, but shows no Live Update of this app. */
    @Test
    @Config(sdk = [36])
    fun current_firstAndroid16_hasNoLiveUpdates() {
        assertNull(access.current().liveUpdates)
    }

    @Test
    @Config(sdk = [37])
    fun current_api37_knowsWhetherLiveUpdatesAreAllowed() {
        assertNotNull(access.current().liveUpdates)
    }

    @Test
    @Config(sdk = [37])
    fun open_eachPage_leadsToThisApp() {
        val expected = mapOf(
            NotificationPage.App to Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            NotificationPage.Reminders to Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS,
            NotificationPage.LiveUpdates to Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS,
        )
        for ((page, action) in expected) {
            access.open(page)

            val opened = shadowOf(app).nextStartedActivity
            assertEquals(action, opened.action)
            assertEquals(app.packageName, opened.getStringExtra(Settings.EXTRA_APP_PACKAGE))
            assertNull(shadowOf(app).nextStartedActivity)
        }
    }

    @Test
    fun open_pageMissing_opensTheNextBest() {
        shadowOf(app).checkActivities(true)
        val known = IntentFilter(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .apply { addCategory(Intent.CATEGORY_DEFAULT) }
        val settings = ComponentName("com.android.settings", "Notifications")
        shadowOf(app.packageManager).addActivityIfNotPresent(settings)
        shadowOf(app.packageManager).addIntentFilterForActivity(settings, known)

        access.open(NotificationPage.LiveUpdates)

        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }
}
