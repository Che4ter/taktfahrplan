package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import java.util.Properties

private const val KEYSTORE_PROPERTY = "taktfahrplan.keystore.properties"

private val PACKAGING_TASKS = setOf("packageGithubRelease", "packageStoreRelease")

private val REQUIRED_KEYS = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")

/**
 * Signs the release with the keystore described by the file in the Gradle property [KEYSTORE_PROPERTY].
 * If the file is absent or incomplete everything still builds, only packaging the release fails.
 */
internal fun Project.configureReleaseSigning(android: ApplicationExtension) {
    val propertiesFile = providers.gradleProperty(KEYSTORE_PROPERTY).orNull?.takeIf(String::isNotBlank)?.let(::file)
    val credentials = propertiesFile
        ?.let { providers.fileContents(layout.projectDirectory.file(it.path)).asText.orNull }
        ?.let { text -> Properties().apply { load(text.reader()) } }

    if (propertiesFile == null || credentials == null) {
        failReleasePackaging(
            "Set the Gradle property $KEYSTORE_PROPERTY in ~/.gradle/gradle.properties " +
                "to the path of an existing keystore.properties, see docs/building.md.",
        )
        return
    }
    val missingKeys = REQUIRED_KEYS.filter { credentials.getProperty(it).isNullOrBlank() }
    if (missingKeys.isNotEmpty()) {
        failReleasePackaging("Missing in $propertiesFile: ${missingKeys.joinToString()}. See docs/building.md.")
        return
    }

    val signing = android.signingConfigs.create("release") {
        storeFile = propertiesFile.resolveSibling(credentials.getProperty("storeFile"))
        storePassword = credentials.getProperty("storePassword")
        keyAlias = credentials.getProperty("keyAlias")
        keyPassword = credentials.getProperty("keyPassword")
    }
    android.buildTypes.named("release") { signingConfig = signing }
}

private fun Project.failReleasePackaging(reason: String) {
    val requireReleaseSigning = tasks.register("requireReleaseSigning") {
        doLast { throw GradleException("The release cannot be signed. $reason") }
    }
    tasks.configureEach {
        if (name in PACKAGING_TASKS) dependsOn(requireReleaseSigning)
    }
}
