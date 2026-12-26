package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.CompileSdkSpec
import com.android.build.api.dsl.Lint
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.assign
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.version(alias: String): String = findVersion(alias).get().requiredVersion

internal fun VersionCatalog.intVersion(alias: String): Int = version(alias).toInt()

/** `:core:data` becomes `app.taktfahrplan.core.data`. */
internal fun Project.moduleNamespace(): String = "app.taktfahrplan" + path.replace(':', '.')

/** JDK, warnings as errors and, for `:core:*`, explicit API mode. */
internal fun Project.configureKotlin() {
    extensions.configure<KotlinBaseExtension> {
        jvmToolchain(libs.intVersion("jdk"))
        if (path.startsWith(":core:")) explicitApi()
    }
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors = true
    }
}

/** SDK levels, lint and local unit tests, shared by the app and all Android libraries. */
internal fun Project.configureAndroid(android: CommonExtension) {
    android.compileSdk { useCatalogRelease(libs) }
    android.defaultConfig.minSdk = libs.intVersion("minSdk")
    android.testOptions.unitTests.isIncludeAndroidResources = true
    configureLint(android.lint)
    tasks.withType<Test>().configureEach {
        maxHeapSize = "2g"
    }
    dependencies.add("testImplementation", libs.findLibrary("junit").get())
}

internal fun CompileSdkSpec.useCatalogRelease(libs: VersionCatalog) {
    version = release(libs.intVersion("compileSdk")) {
        minorApiLevel = libs.intVersion("compileSdkMinor")
    }
}

/** Every lint warning breaks the build, except reminders that a newer version exists. */
internal fun Project.configureLint(lint: Lint) {
    lint.lintConfig = isolated.rootProject.projectDirectory.file("lint.xml").asFile
    lint.warningsAsErrors = true
    lint.abortOnError = true
    lint.informational += setOf(
        "AndroidGradlePluginVersion",
        "GradleDependency",
        "NewerVersionAvailable",
        "OldTargetApi",
    )
}
