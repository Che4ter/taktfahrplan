package app.taktfahrplan.core.update

import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the parser and the signature check of Android itself on real, tiny APKs. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowMemoryMappedFileDataSource::class, RealSigningInfo::class])
class ApkVerifierTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val packageManager = RuntimeEnvironment.getApplication().packageManager

    @Before
    fun installApp() = install("installed")

    private fun install(name: String) {
        val flags = PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val installed = checkNotNull(packageManager.getPackageArchiveInfo(apk(name).path, flags))
        assertNotNull(installed.signingInfo)
        shadowOf(packageManager).installPackage(installed)
    }

    @Test
    fun verify_nextVersionWithTheSameKey_isTrusted() = assertVerifies(null, "update")

    @Test
    fun verify_changedKeyWithTheConsentOfTheOldOne_isTrusted() = assertVerifies(null, "changed-key-6")

    @Test
    fun verify_afterAChangeOfTheKey_onlyTheNewOneIsTrusted() {
        install("changed-key-5")

        assertVerifies(null, "changed-key-6")
        assertVerifies(UpdateFailure.Untrusted, "update")
    }

    @Test
    fun verify_otherKey_isUntrusted() = assertVerifies(UpdateFailure.Untrusted, "other-key")

    @Test
    fun verify_noSignature_isUntrusted() = assertVerifies(UpdateFailure.Untrusted, "unsigned")

    @Test
    fun verify_changedAfterSigning_isUntrusted() = assertVerifies(UpdateFailure.Untrusted, "tampered")

    @Test
    fun verify_otherPackage_isUntrusted() = assertVerifies(UpdateFailure.Untrusted, "other-package")

    @Test
    fun verify_noApk_isUntrusted() {
        val file = folder.newFile().apply { writeText("<html>Please log in</html>") }

        assertEquals(UpdateFailure.Untrusted, verify(file, release()))
    }

    @Test
    fun verify_versionThatIsNotNewer_isUntrusted() {
        assertEquals(UpdateFailure.Untrusted, verify(apk("installed"), release(versionCode = "5")))
        assertEquals(UpdateFailure.Untrusted, verify(apk("installed"), release(versionCode = "6")))
    }

    @Test
    fun verify_otherVersionThanAnnounced_isUntrusted() {
        assertEquals(UpdateFailure.Untrusted, verify(apk("update"), release(versionCode = "7")))
    }

    @Test
    fun verify_newerAndroidThanAnnounced_isUntrusted() =
        assertVerifies(UpdateFailure.Untrusted, "needs-newer-android")

    @Test
    fun verify_deviceOlderThanTheMinSdkOfTheApk_isUntrusted() =
        assertEquals(UpdateFailure.Untrusted, verify(apk("update"), release(), sdk = 33))

    private fun assertVerifies(expected: UpdateFailure?, name: String) =
        assertEquals(expected, verify(apk(name), release()))

    private fun verify(file: File, release: Release, sdk: Int = 37) =
        runBlocking { ApkVerifier(packageManager, "app.taktfahrplan", sdk, Dispatchers.IO).verify(file, release) }

    private fun apk(name: String): File = folder.root.resolve("$name.apk").apply {
        writeBytes(checkNotNull(ApkVerifierTest::class.java.getResource("/apks/$name.bin")).readBytes())
    }
}
