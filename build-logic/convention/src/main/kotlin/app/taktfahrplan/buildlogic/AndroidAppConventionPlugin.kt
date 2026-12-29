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
