package app.taktfahrplan.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import java.util.Properties

private const val KEYSTORE_PROPERTY = "taktfahrplan.keystore.properties"

/**
 * Signs the release with the keystore described by the file in the Gradle property [KEYSTORE_PROPERTY].
 * Without that file everything still builds, only packaging the release fails.
 */
internal fun Project.configureReleaseSigning(android: ApplicationExtension) {
    val propertiesFile = providers.gradleProperty(KEYSTORE_PROPERTY).orNull?.takeIf(String::isNotBlank)?.let(::file)
    val credentials = propertiesFile
        ?.let { providers.fileContents(layout.projectDirectory.file(it.path)).asText.orNull }
        ?.let { text -> Properties().apply { load(text.reader()) } }

    if (propertiesFile != null && credentials != null) {
        fun credential(name: String): String =
            credentials.getProperty(name) ?: throw GradleException("$name is missing in $propertiesFile")

        val signing = android.signingConfigs.create("release") {
            storeFile = propertiesFile.resolveSibling(credential("storeFile"))
            storePassword = credential("storePassword")
            keyAlias = credential("keyAlias")
            keyPassword = credential("keyPassword")
        }
        android.buildTypes.named("release") { signingConfig = signing }
        return
    }

    val requireReleaseSigning = tasks.register("requireReleaseSigning") {
        doLast {
            throw GradleException(
                "The release cannot be signed. Set the Gradle property $KEYSTORE_PROPERTY in " +
                    "~/.gradle/gradle.properties to the path of an existing keystore.properties, see README.md.",
            )
        }
    }
    tasks.configureEach {
        if (name == "packageRelease") dependsOn(requireReleaseSigning)
    }
}
