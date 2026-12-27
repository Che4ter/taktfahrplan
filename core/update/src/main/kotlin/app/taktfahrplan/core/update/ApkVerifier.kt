package app.taktfahrplan.core.update

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Compares a downloaded APK with the installed app [packageName], before Android gets to see it.
 *
 * The hash in `latest.json` only proves that the file arrived whole, because both come from the same place. That it is
 * from the same authors is proven by the signature alone. Android checks that once more during the installation.
 */
internal class ApkVerifier(
    private val packageManager: PackageManager,
    private val packageName: String,
    private val sdk: Int,
    private val io: CoroutineDispatcher,
) {
    /** Returns [UpdateFailure.Untrusted] unless [apk] is the announced [release] of this app, signed with its key. */
    suspend fun verify(apk: File, release: Release): UpdateFailure? = withContext(io) {
        val flags = PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        // Verifies the signature over the whole file, and returns null if it is missing or wrong.
        val update = packageManager.getPackageArchiveInfo(apk.path, flags)
        val installed = packageManager.getPackageInfo(packageName, flags)
        val isTrusted = update != null &&
            update.packageName == installed.packageName &&
            update.isFromTheSignersOf(installed) &&
            update.longVersionCode == release.versionCode.toLong() &&
            update.longVersionCode > installed.longVersionCode &&
            update.minSdk <= sdk
        if (isTrusted) null else UpdateFailure.Untrusted
    }

    /**
     * As Android decides it. After a change of the key the new APK proves with its history that the old key agreed, so the
     * key in use now only has to be somewhere in there. The other way round, an earlier key does not count any more.
     */
    private fun PackageInfo.isFromTheSignersOf(installed: PackageInfo): Boolean {
        val new = signingInfo ?: return false
        val old = installed.signingInfo ?: return false
        if (new.hasMultipleSigners() || old.hasMultipleSigners()) {
            val signers = new.apkContentsSigners.orEmpty().toSet()
            return signers.isNotEmpty() && signers == old.apkContentsSigners.orEmpty().toSet()
        }
        val current = old.signingCertificateHistory?.lastOrNull() ?: return false
        return current in new.signingCertificateHistory.orEmpty()
    }

    private val PackageInfo.minSdk: Int
        get() = applicationInfo?.minSdkVersion ?: Int.MAX_VALUE
}
