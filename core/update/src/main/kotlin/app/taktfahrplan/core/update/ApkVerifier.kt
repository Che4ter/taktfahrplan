package app.taktfahrplan.core.update

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import android.content.pm.Signature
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
            update.signers.isNotEmpty() &&
            update.signers == installed.signers &&
            update.longVersionCode == release.versionCode.toLong() &&
            update.longVersionCode > installed.longVersionCode &&
            update.minSdk <= sdk
        if (isTrusted) null else UpdateFailure.Untrusted
    }

    /** The certificates in use now. Earlier ones of a changed key do not count. */
    private val PackageInfo.signers: Set<Signature>
        get() {
            val info = signingInfo ?: return emptySet()
            val signers = if (info.hasMultipleSigners()) {
                info.apkContentsSigners.orEmpty().toList()
            } else {
                info.signingCertificateHistory.orEmpty().takeLast(1)
            }
            return signers.toSet()
        }

    private val PackageInfo.minSdk: Int
        get() = applicationInfo?.minSdkVersion ?: Int.MAX_VALUE
}
