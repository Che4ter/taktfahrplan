package app.taktfahrplan.core.update

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import app.taktfahrplan.core.testing.FakeClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The updater as the app puts it together, so that none of its checks can be left out there. Only the server is not real. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowMemoryMappedFileDataSource::class, RealSigningInfo::class])
class UpdateContainerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val process = Job()
    private val application = RuntimeEnvironment.getApplication()

    /** The app that the small APKs belong to. */
    private val app = object : ContextWrapper(application) {
        override fun getPackageName() = "app.taktfahrplan"

        override fun getApplicationContext(): Context = this
    }
    private val updates by lazy {
        githubAppUpdates(app, CoroutineScope(Dispatchers.Default + process), FakeClock(), server.url("/releases"), server.url("/api")) { version ->
            releaseClient(version) { it.port == server.port }
        }
    }

    @Before
    fun installApp() {
        server.start()
        val file = folder.newFile().apply { writeBytes(apk("installed")) }
        val flags = PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        shadowOf(application.packageManager).installPackage(checkNotNull(app.packageManager.getPackageArchiveInfo(file.path, flags)))
        shadowOf(application.packageManager).setCanRequestPackageInstalls(true)
    }

    @After
    fun stop() {
        runBlocking { process.cancelAndJoin() }
        server.close()
    }

    @Test
    fun update_signedWithTheSameKey_isReady() = assertEquals(UpdateStep.Ready, stepAfterLoading("update"))

    // One file for each test, because Robolectric remembers a parsed APK by its path. Android does not.

    @Test
    fun update_otherKey_isRefused() = assertRefused("other-key")

    @Test
    fun update_otherPackage_isRefused() = assertRefused("other-package")

    @Test
    fun update_changedAfterSigning_isRefused() = assertRefused("tampered")

    private fun assertRefused(name: String) =
        assertEquals(UpdateStep.Failed(UpdateFailure.Untrusted), stepAfterLoading(name))

    /** The server describes the file as it is, so size and hash are always right. */
    private fun stepAfterLoading(name: String): UpdateStep = runBlocking {
        val bytes = apk(name)
        server.enqueue(MockResponse(body = manifest(size = "${bytes.size}", sha256 = sha256(bytes))))
        updates.checkIfDue()
        updates.awaitIdle()
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())
        updates.update(allowMetered = true)
        updates.awaitIdle()
        withTimeout(10_000) { updates.state.first() }.step
    }

    private fun apk(name: String): ByteArray =
        checkNotNull(UpdateContainerTest::class.java.getResource("/apks/$name.bin")).readBytes()
}
