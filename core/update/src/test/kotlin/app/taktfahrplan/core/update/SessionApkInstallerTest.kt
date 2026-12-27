package app.taktfahrplan.core.update

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.content.pm.PackageManager
import android.os.Looper
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** Checks the session against Robolectric's installer. What Android does with it only shows on a device. */
@OptIn(ExperimentalCoroutinesApi::class) // reason: everything runs at once on the thread of the test
@RunWith(RobolectricTestRunner::class)
class SessionApkInstallerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val application = RuntimeEnvironment.getApplication()
    private val system = application.packageManager.packageInstaller
    private val installer = SessionApkInstaller(application, UnconfinedTestDispatcher())
    private val questions = mutableListOf<Intent>()

    private fun TestScope.installing(): Deferred<UpdateFailure?> {
        val apk = folder.newFile("6.apk").apply { writeBytes(apkBytes) }
        return backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { installer.install(apk, questions::add) }
    }

    private fun report(status: Int, question: Intent? = null) {
        val id = system.mySessions.last().sessionId
        application.sendBroadcast(
            Intent("${application.packageName}.UPDATE_STATUS_$id").setPackage(application.packageName)
                .putExtra(PackageInstaller.EXTRA_STATUS, status)
                .putExtra(Intent.EXTRA_INTENT, question),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun install_session_isForThisApp() = runTest {
        installing()

        assertEquals(application.packageName, system.mySessions.single().appPackageName)
    }

    @Test
    fun sessionParams_updateOfThisApp_needsNoQuestion() {
        val params = sessionParams("app.taktfahrplan", size = 42)

        assertEquals("app.taktfahrplan", ReflectionHelpers.getField(params, "appPackageName"))
        assertEquals(42L, ReflectionHelpers.getField(params, "sizeBytes"))
        assertEquals(SessionParams.USER_ACTION_NOT_REQUIRED, ReflectionHelpers.getField(params, "requireUserAction"))
    }

    @Test
    fun install_androidAsks_handsOnTheQuestionAndWaitsForTheAnswer() = runTest {
        val result = installing()

        val question = Intent("confirm")
        report(PackageInstaller.STATUS_PENDING_USER_ACTION, question)
        assertTrue(result.isActive)
        assertTrue(questions.single().filterEquals(question))

        report(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(UpdateFailure.Declined, result.await())
    }

    @Test
    fun install_success_hasNoFailureAndStopsListening() = runTest {
        val result = installing()

        report(PackageInstaller.STATUS_SUCCESS)

        assertNull(result.await())
        assertFalse(shadowOf(application).registeredReceivers.any { "UPDATE_STATUS" in it.intentFilter.getAction(0) })
    }

    /** Only the system may report how the installation went. */
    @Test
    fun install_receiver_isNotExported() = runTest {
        installing()

        val receiver = shadowOf(application).registeredReceivers.single { "UPDATE_STATUS" in it.intentFilter.getAction(0) }
        assertEquals(Context.RECEIVER_NOT_EXPORTED, receiver.flags and (Context.RECEIVER_NOT_EXPORTED or Context.RECEIVER_EXPORTED))
    }

    @Test
    fun install_androidHasNoSessionForTheApp_fails() = runTest {
        val broken = object : ContextWrapper(application) {
            override fun getPackageManager(): PackageManager = throw IllegalStateException("Too many active sessions")
        }
        val apk = folder.newFile().apply { writeBytes(apkBytes) }

        assertEquals(UpdateFailure.Installation, SessionApkInstaller(broken, UnconfinedTestDispatcher()).install(apk) {})
    }

    @Test
    fun install_cancelled_abandonsTheSession() = runTest {
        val result = installing()
        assertEquals(1, system.mySessions.size)

        result.cancelAndJoin()

        assertEquals(0, system.mySessions.size)
    }

    @Test
    fun abandonIncomplete_sessionOfAnEarlierProcess_isGone() = runTest {
        system.createSession(SessionParams(SessionParams.MODE_FULL_INSTALL))

        installer.abandonIncomplete()

        assertEquals(0, system.mySessions.size)
    }

    @Test
    fun failureOf_everyStatus_hasAMeaning() {
        assertNull(failureOf(PackageInstaller.STATUS_SUCCESS))
        assertEquals(
            mapOf(
                PackageInstaller.STATUS_FAILURE to UpdateFailure.Installation,
                PackageInstaller.STATUS_FAILURE_ABORTED to UpdateFailure.Declined,
                PackageInstaller.STATUS_FAILURE_BLOCKED to UpdateFailure.Blocked,
                PackageInstaller.STATUS_FAILURE_CONFLICT to UpdateFailure.Untrusted,
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE to UpdateFailure.Installation,
                PackageInstaller.STATUS_FAILURE_INVALID to UpdateFailure.Untrusted,
                PackageInstaller.STATUS_FAILURE_STORAGE to UpdateFailure.Storage,
                PackageInstaller.STATUS_FAILURE_TIMEOUT to UpdateFailure.Installation,
            ),
            (1..8).associateWith(::failureOf),
        )
    }
}
