package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** `taktfahrplan.android.app`: the one app module, with its version, R8 and release signing. */
class AndroidAppConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")
        extensions.configure<ApplicationExtension> {
            configureAndroid(this)
            defaultConfig {
                targetSdk = libs.intVersion("targetSdk")
                val appVersion = libs.version("taktfahrplan")
                versionName = appVersion
                versionCode = versionCodeOf(appVersion)
            }
            buildTypes.named("release") {
                optimization.enable = true
            }
            lint.checkDependencies = true
            configureDistributions(this)
            configureReleaseSigning(this)
            configureComposeWhenApplied(this, testedVariant = "GithubDebug")
        }
        extensions.configure<ApplicationAndroidComponentsExtension> {
            checkStoreDistribution(this)
            keepOnlyPhones(this)
            generateLicenses(this)
        }
        registerDebugAliases()
        configureKotlin()
    }
}

/** `1.2.3` becomes `10203`, so a higher version always has a higher code. */
internal fun versionCodeOf(versionName: String): Int {
    val parts = versionName.split('.').map(String::toInt)
    require(parts.size == 3 && parts.all { it in 0..99 }) {
        "taktfahrplan in libs.versions.toml must be major.minor.patch with parts up to 99, but is $versionName"
    }
    val (major, minor, patch) = parts
    return major * 10_000 + minor * 100 + patch
}
