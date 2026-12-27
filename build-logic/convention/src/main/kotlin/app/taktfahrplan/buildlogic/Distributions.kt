package app.taktfahrplan.buildlogic

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register

private const val DIMENSION = "distribution"
private const val GITHUB = "github"
private const val STORE = "store"

/**
 * The names without the distribution, as every other module has them. Without these, a run such as
 * `./gradlew testDebugUnitTest` would leave out the app and still succeed.
 */
private val DEBUG_ALIASES = mapOf(
    "testDebugUnitTest" to "testGithubDebugUnitTest",
    "recordRoborazziDebug" to "recordRoborazziGithubDebug",
    "verifyRoborazziDebug" to "verifyRoborazziGithubDebug",
    "lintDebug" to "lintGithubDebug",
)

/** What the native libraries come for besides `arm64-v8a`, which phones have. `tools/release.sh` checks that none is left. */
private val OTHER_PROCESSORS = listOf("armeabi-v7a", "x86", "x86_64", "riscv64")

/** Modules and permissions that only an app may have that updates itself. */
private val UPDATE_MODULES = setOf(":core:update", ":feature:update")
private val UPDATE_PERMISSIONS = listOf(
    "android.permission.REQUEST_INSTALL_PACKAGES",
    "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
)

/** `github` updates itself from the releases on GitHub, `store` leaves that to F-Droid or Google Play. */
internal fun configureDistributions(android: ApplicationExtension) {
    android.flavorDimensions += DIMENSION
    android.productFlavors {
        create(GITHUB) {
            dimension = DIMENSION
            isDefault = true
        }
        create(STORE) { dimension = DIMENSION }
    }
}

internal fun Project.registerDebugAliases() = DEBUG_ALIASES.forEach { (alias, task) ->
    tasks.register(alias) {
        description = "Runs $task."
        dependsOn(task)
    }
}

/**
 * Leaves the libraries for [OTHER_PROCESSORS] out of the release for GitHub, where every update is the whole APK. Debug
 * builds keep them for emulators, and in a store the APK is for every device.
 */
internal fun keepOnlyPhones(android: ApplicationAndroidComponentsExtension) {
    val github = android.selector().withFlavor(DIMENSION to GITHUB).withBuildType("release")
    android.onVariants(github) { variant ->
        variant.packaging.jniLibs.excludes.addAll(OTHER_PROCESSORS.map { "lib/$it/**" })
    }
}

/** Builds the store variant only as a release and lets `check` prove that nothing of the updater is in it. */
internal fun Project.checkStoreDistribution(android: ApplicationAndroidComponentsExtension) {
    val store = android.selector().withFlavor(DIMENSION to STORE)
    android.beforeVariants(store.withBuildType("debug")) { it.enable = false }
    android.onVariants(store.withBuildType("release")) { variant ->
        val verify = tasks.register<VerifyStoreDistribution>("verifyStoreDistribution") {
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            modules.set(
                variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map { root ->
                    root.withDependencies().mapNotNull { (it.id as? ProjectComponentIdentifier)?.projectPath }.sorted()
                },
            )
            result.set(layout.buildDirectory.file("reports/verifyStoreDistribution.txt"))
        }
        tasks.named("check") { dependsOn(verify, "compileStoreReleaseKotlin") }
    }
}

@CacheableTask
internal abstract class VerifyStoreDistribution : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val modules: ListProperty<String>

    @get:OutputFile
    abstract val result: RegularFileProperty

    @TaskAction
    fun verify() {
        val manifest = mergedManifest.get().asFile.readText()
        val found = UPDATE_PERMISSIONS.filter { it in manifest } +
            modules.get().filter { it in UPDATE_MODULES }
        if (found.isNotEmpty()) {
            throw GradleException("The store distribution must not update itself, but contains ${found.joinToString()}.")
        }
        result.get().asFile.writeText("ok\n")
    }
}
