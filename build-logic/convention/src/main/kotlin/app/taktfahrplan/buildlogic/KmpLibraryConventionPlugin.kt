package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import com.android.build.api.dsl.Lint
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** `taktfahrplan.kmp.library`: a Kotlin Multiplatform library for Android and the JVM, tested on the JVM. */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        // Without this plugin the Android KMP plugin registers no lint task.
        pluginManager.apply("com.android.lint")
        extensions.configure<KotlinMultiplatformExtension> {
            jvm()
            targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                namespace = moduleNamespace()
                compileSdk { useCatalogRelease(libs) }
                minSdk = libs.intVersion("minSdk")
                configureLint(lint)
            }
            sourceSets.commonTest.dependencies {
                implementation(libs.findLibrary("kotlin-test").get())
                implementation(libs.findLibrary("kotlinx-coroutines-test").get())
            }
        }
        extensions.configure<Lint> { configureLint(this) }
        configureKotlin()
    }
}
