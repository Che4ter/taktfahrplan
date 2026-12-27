package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** `taktfahrplan.android.library`: an Android library. Add the Compose compiler plugin to get Compose. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure<LibraryExtension> {
            namespace = moduleNamespace()
            configureAndroid(this)
            lint.targetSdk = libs.intVersion("targetSdk")
            testOptions.targetSdk = libs.intVersion("targetSdk")
            configureComposeWhenApplied(this, testedVariant = "Debug")
        }
        configureKotlin()
    }
}
