package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.CommonExtension
import io.github.takahirom.roborazzi.RoborazziExtension
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.assign
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

private const val COMPOSE_PLUGIN = "org.jetbrains.kotlin.plugin.compose"

/**
 * Compose with Material 3, plus Robolectric and Roborazzi, for modules that apply the Compose compiler plugin.
 * `check` compares the screenshots of the [testedVariant].
 */
internal fun Project.configureComposeWhenApplied(android: CommonExtension, testedVariant: String) {
    pluginManager.withPlugin(COMPOSE_PLUGIN) {
        android.buildFeatures.compose = true
        dependencies {
            val bom = platform(libs.findLibrary("androidx-compose-bom").get())
            "implementation"(bom)
            "implementation"(libs.findLibrary("androidx-compose-material3").get())
            "implementation"(libs.findLibrary("androidx-compose-ui-tooling-preview").get())
            "debugImplementation"(libs.findLibrary("androidx-compose-ui-tooling").get())
        }
        configureScreenshotTests(testedVariant)
    }
}

/** Reference images live in `src/test/screenshots` and are verified by `check`. */
private fun Project.configureScreenshotTests(testedVariant: String) {
    pluginManager.apply("io.github.takahirom.roborazzi")
    extensions.configure<RoborazziExtension> {
        outputDir = layout.projectDirectory.dir("src/test/screenshots")
    }
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.graphicsMode", "NATIVE")
        systemProperty("robolectric.pixelCopyRenderMode", "hardware")
    }
    tasks.named("check") { dependsOn("verifyRoborazzi$testedVariant") }
    dependencies {
        "testImplementation"(libs.findLibrary("androidx-compose-ui-test-junit4").get())
        "debugImplementation"(libs.findLibrary("androidx-compose-ui-test-manifest").get())
        "testImplementation"(libs.findLibrary("robolectric").get())
        "testImplementation"(libs.findLibrary("roborazzi").get())
        "testImplementation"(libs.findLibrary("roborazzi-compose").get())
        "testImplementation"(libs.findLibrary("roborazzi-accessibility-check").get())
    }
}
